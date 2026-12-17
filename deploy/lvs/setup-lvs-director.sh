#!/usr/bin/env bash
# LVS Director 初始化脚本：安装 IPVS/Keepalived，渲染 DR 模式配置并启动 VRRP 高可用。
# 适用：Keepalived 2.3.x（Ubuntu 22.04+/Debian 12+/Rocky/Alma 9+）。
# 用法：sudo ./setup-lvs-director.sh /etc/lvs/lvs.env
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TEMPLATE="${SCRIPT_DIR}/keepalived.conf.template"
ENV_FILE="${1:-}"

if [[ "${EUID}" -ne 0 ]]; then
  echo "请使用 root 或 sudo 执行本脚本" >&2
  exit 1
fi
if [[ -z "${ENV_FILE}" || ! -f "${ENV_FILE}" ]]; then
  echo "用法：sudo $0 /etc/lvs/lvs.env（可从 deploy/lvs/lvs.env.example 复制）" >&2
  exit 1
fi
if [[ ! -f "${TEMPLATE}" ]]; then
  echo "缺少配置模板：${TEMPLATE}" >&2
  exit 1
fi

# shellcheck disable=SC1090
source "${ENV_FILE}"

: "${LVS_ROLE:?缺少 LVS_ROLE（master/backup）}"
: "${LVS_LOCAL_IP:?缺少 LVS_LOCAL_IP}"
: "${LVS_PEER_IP:?缺少 LVS_PEER_IP}"
: "${LVS_INTERFACE:?缺少 LVS_INTERFACE}"
: "${LVS_VIRTUAL_ROUTER_ID:?缺少 LVS_VIRTUAL_ROUTER_ID}"
: "${LVS_VIP:?缺少 LVS_VIP}"
: "${LVS_VIP_CIDR:?缺少 LVS_VIP_CIDR}"
: "${LVS_AUTH_PASS:?缺少 LVS_AUTH_PASS}"
: "${NGINX_REAL_IPS:?缺少 NGINX_REAL_IPS}"

if [[ "${LVS_ROLE}" != "master" && "${LVS_ROLE}" != "backup" ]]; then
  echo "LVS_ROLE 只能是 master 或 backup" >&2
  exit 1
fi
if [[ "${#LVS_AUTH_PASS}" -lt 1 || "${#LVS_AUTH_PASS}" -gt 8 ]]; then
  echo "LVS_AUTH_PASS 长度必须为 1-8 个字符（Keepalived VRRP PASS 认证限制）" >&2
  exit 1
fi
if [[ ! "${LVS_VIP}" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ || ! "${LVS_LOCAL_IP}" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ || ! "${LVS_PEER_IP}" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  echo "LVS_VIP / LVS_LOCAL_IP / LVS_PEER_IP 必须为 IPv4 地址" >&2
  exit 1
fi
if [[ ! "${LVS_INTERFACE}" =~ ^[a-zA-Z0-9_.-]+$ || ! "${LVS_VIRTUAL_ROUTER_ID}" =~ ^[0-9]+$ ]]; then
  echo "LVS_INTERFACE 或 LVS_VIRTUAL_ROUTER_ID 格式不正确" >&2
  exit 1
fi

if [[ "${LVS_ROLE}" == "master" ]]; then
  LVS_STATE="${LVS_STATE:-MASTER}"
  LVS_PRIORITY="${LVS_PRIORITY:-150}"
  LVS_ROUTER_ID="${LVS_ROUTER_ID:-LVS_ECOMMERCE_MASTER}"
else
  LVS_STATE="${LVS_STATE:-BACKUP}"
  LVS_PRIORITY="${LVS_PRIORITY:-100}"
  LVS_ROUTER_ID="${LVS_ROUTER_ID:-LVS_ECOMMERCE_BACKUP}"
fi

render_real_servers() {
  local port="$1"
  local ip
  for ip in ${NGINX_REAL_IPS}; do
    if [[ ! "${ip}" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
      echo "NGINX_REAL_IPS 包含非法 IPv4：${ip}" >&2
      exit 1
    fi
    cat <<EOF
    real_server ${ip} ${port} {
        weight 1
        TCP_CHECK {
            connect_timeout 3
            retry 3
            delay_before_retry 2
            connect_port ${port}
        }
    }
EOF
  done
}

REAL_SERVERS_80="$(render_real_servers 80)"
REAL_SERVERS_443="$(render_real_servers 443)"
UNICAST_BLOCK="$(cat <<EOF
    unicast_src_ip ${LVS_LOCAL_IP}
    unicast_peer {
        ${LVS_PEER_IP}
    }
EOF
)"

# 渲染 Keepalived 配置（可先以 RENDER_ONLY=1 生成到指定文件做审阅/语法检查）
OUTPUT_FILE="${LVS_OUTPUT:-/etc/keepalived/keepalived.conf}"
CONFIG_CONTENT="$(cat "${TEMPLATE}")"
CONFIG_CONTENT="${CONFIG_CONTENT//__LVS_ROUTER_ID__/${LVS_ROUTER_ID}}"
CONFIG_CONTENT="${CONFIG_CONTENT//__LVS_STATE__/${LVS_STATE}}"
CONFIG_CONTENT="${CONFIG_CONTENT//__LVS_INTERFACE__/${LVS_INTERFACE}}"
CONFIG_CONTENT="${CONFIG_CONTENT//__LVS_VIRTUAL_ROUTER_ID__/${LVS_VIRTUAL_ROUTER_ID}}"
CONFIG_CONTENT="${CONFIG_CONTENT//__LVS_PRIORITY__/${LVS_PRIORITY}}"
CONFIG_CONTENT="${CONFIG_CONTENT//__LVS_AUTH_PASS__/${LVS_AUTH_PASS}}"
CONFIG_CONTENT="${CONFIG_CONTENT//__LVS_VIP_CIDR__/${LVS_VIP_CIDR}}"
CONFIG_CONTENT="${CONFIG_CONTENT//__LVS_VIP__/${LVS_VIP}}"
CONFIG_CONTENT="${CONFIG_CONTENT//__LVS_UNICAST_BLOCK__/${UNICAST_BLOCK}}"
CONFIG_CONTENT="${CONFIG_CONTENT//__LVS_REAL_SERVERS_80__/${REAL_SERVERS_80}}"
CONFIG_CONTENT="${CONFIG_CONTENT//__LVS_REAL_SERVERS_443__/${REAL_SERVERS_443}}"

if grep -q '__LVS_\|__NGINX_' <<<"${CONFIG_CONTENT}"; then
  echo "渲染后仍存在未替换的占位符，请检查模板与变量" >&2
  exit 1
fi
mkdir -p "$(dirname "${OUTPUT_FILE}")"
printf '%s\n' "${CONFIG_CONTENT}" > "${OUTPUT_FILE}"
if [[ "${RENDER_ONLY:-0}" == "1" ]]; then
  echo "已生成 Keepalived 配置：${OUTPUT_FILE}（RENDER_ONLY=1，不安装服务、不修改内核参数）"
  exit 0
fi
chmod 600 "${OUTPUT_FILE}"

# 安装依赖（自动识别 apt / dnf / yum）
if command -v apt-get >/dev/null 2>&1; then
  export DEBIAN_FRONTEND=noninteractive
  apt-get update -y
  apt-get install -y keepalived ipvsadm
elif command -v dnf >/dev/null 2>&1; then
  dnf install -y keepalived ipvsadm
elif command -v yum >/dev/null 2>&1; then
  yum install -y keepalived ipvsadm
else
  echo "未识别的包管理器，请手动安装 keepalived 与 ipvsadm" >&2
  exit 1
fi

# Director 内核参数：开启转发、关闭 ICMP 重定向（DR 模式标准要求）
cat > /etc/sysctl.d/99-lvs-director.conf <<EOF
net.ipv4.ip_forward = 1
net.ipv4.conf.all.send_redirects = 0
net.ipv4.conf.default.send_redirects = 0
net.ipv4.conf.${LVS_INTERFACE}.send_redirects = 0
EOF
sysctl --system >/dev/null

# 配置语法校验（不通过则不重启服务）
keepalived -t -f "${OUTPUT_FILE}"

# 放行 VRRP 协议与业务端口（若启用了 firewalld）
if command -v firewall-cmd >/dev/null 2>&1 && firewall-cmd --state >/dev/null 2>&1; then
  firewall-cmd --permanent --add-service=http >/dev/null
  firewall-cmd --permanent --add-service=https >/dev/null
  firewall-cmd --permanent --add-rich-rule='rule protocol value="vrrp" accept' >/dev/null
  firewall-cmd --reload >/dev/null
fi

systemctl enable keepalived >/dev/null 2>&1 || true
systemctl restart keepalived
sleep 2

echo "LVS Director（${LVS_ROLE}）配置完成，VIP=${LVS_VIP}，上游 Nginx=${NGINX_REAL_IPS}"
ip -o addr show dev "${LVS_INTERFACE}" | grep -F "${LVS_VIP}" || echo "提示：当前未在 ${LVS_INTERFACE} 上看到 VIP，请检查 keepalived 日志与 VRRP 单播连通性"
ipvsadm -Ln | sed -n '1,80p'
