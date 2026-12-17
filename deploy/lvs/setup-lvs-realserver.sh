#!/usr/bin/env bash
# LVS DR 真实服务器（Nginx 节点）初始化脚本：
# 1) 关闭 ARP 应答并配置 ARP 宣告，避免 Real Server 抢答 VIP 导致流量错乱；
# 2) 将 VIP 绑定到 lo 环回口并设置开机自启（systemd）；
# 3) 不修改 Nginx 配置：Nginx 正常监听 0.0.0.0:80/443 即可。
# 用法：sudo ./setup-lvs-realserver.sh 10.0.0.100 [32]
set -euo pipefail

VIP="${1:-}"
VIP_CIDR="${2:-32}"
LO_DEV="${LO_DEV:-lo}"

if [[ "${EUID}" -ne 0 ]]; then
  echo "请使用 root 或 sudo 执行本脚本" >&2
  exit 1
fi
if [[ -z "${VIP}" || ! "${VIP}" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  echo "用法：sudo $0 <VIP> [CIDR，默认 32]，例如 sudo $0 10.0.0.100 32" >&2
  exit 1
fi
if [[ ! "${VIP_CIDR}" =~ ^[0-9]+$ ]]; then
  echo "CIDR 必须为数字（DR 模式 Real Server 推荐 32）" >&2
  exit 1
fi

# ARP 抑制：只对本机 IP 应答 ARP，不对外宣告 VIP；lo 接口同样配置
cat > /etc/sysctl.d/99-lvs-realserver.conf <<EOF
net.ipv4.conf.all.arp_ignore = 1
net.ipv4.conf.default.arp_ignore = 1
net.ipv4.conf.all.arp_announce = 2
net.ipv4.conf.default.arp_announce = 2
net.ipv4.conf.${LO_DEV}.arp_ignore = 1
net.ipv4.conf.${LO_DEV}.arp_announce = 2
EOF
sysctl --system >/dev/null

# 立即生效（幂等：已存在则不重复添加）
if ! ip addr show dev "${LO_DEV}" | grep -q "inet ${VIP}/"; then
  ip addr add "${VIP}/${VIP_CIDR}" dev "${LO_DEV}"
fi

# 开机自启：lo 别名不会被网络管理工具稳定持久化，使用独立 systemd 单元
cat > /etc/systemd/system/lvs-realserver-vip.service <<EOF
[Unit]
Description=Add LVS Real Server VIP ${VIP} to ${LO_DEV}
After=network-online.target
Wants=network-online.target

[Service]
Type=oneshot
RemainAfterExit=yes
ExecStart=-/sbin/ip addr add ${VIP}/${VIP_CIDR} dev ${LO_DEV}
ExecStop=-/sbin/ip addr del ${VIP}/${VIP_CIDR} dev ${LO_DEV}

[Install]
WantedBy=multi-user.target
EOF
systemctl daemon-reload
systemctl enable --now lvs-realserver-vip.service >/dev/null 2>&1 || systemctl restart lvs-realserver-vip.service

# 放行 HTTP/HTTPS（若启用了 firewalld）
if command -v firewall-cmd >/dev/null 2>&1 && firewall-cmd --state >/dev/null 2>&1; then
  firewall-cmd --permanent --add-service=http >/dev/null
  firewall-cmd --permanent --add-service=https >/dev/null
  firewall-cmd --reload >/dev/null
fi

echo "LVS Real Server 配置完成：VIP=${VIP}/${VIP_CIDR} 已绑定到 ${LO_DEV}，ARP 抑制已生效"
ip -o addr show dev "${LO_DEV}" | grep -F "${VIP}" || true
sysctl net.ipv4.conf.all.arp_ignore net.ipv4.conf.all.arp_announce
