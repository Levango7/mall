<#
.SYNOPSIS
    将本地模拟支付配置切换为真实商户配置（支付宝 / 微信支付 / 抖音支付）。

.DESCRIPTION
    读取一份 JSON 配置，校验真实商户参数和密钥文件，把密钥复制到独立目录，
    并生成可直接 dot-source 的 env.real.ps1。脚本不会修改本地沙箱密钥。

    安全约束：
    - 输出目录默认 .local/merchant-real（已被 .gitignore 忽略）；
    - 不打印任何私钥、APIv3 密钥、通知解密密钥内容；
    - 异步通知地址必须是公网 HTTPS、不能带查询串、不能是 localhost。

.PARAMETER ConfigPath
    真实商户 JSON 配置路径，通常先通过 -InitTemplate 生成后再填写。

.PARAMETER OutputDir
    输出目录，默认 <项目根>/.local/merchant-real。

.PARAMETER DryRun
    只校验并打印计划，不复制文件、不生成 env.real.ps1。

.PARAMETER InitTemplate
    在 .local/merchant-real/real-merchant.json 生成空白配置模板。

.PARAMETER Force
    覆盖已存在的模板或输出目录。

.EXAMPLE
    .\scripts\switch-real-merchant.ps1 -InitTemplate
    编辑 .local\merchant-real\real-merchant.json 后：
    .\scripts\switch-real-merchant.ps1 -ConfigPath .local\merchant-real\real-merchant.json -Force

.EXAMPLE
    .\scripts\switch-real-merchant.ps1 -ConfigPath .local\merchant-real\real-merchant.json -DryRun
#>
[CmdletBinding(DefaultParameterSetName = 'Apply')]
param(
    [Parameter(Mandatory = $true, ParameterSetName = 'Apply')]
    [string]$ConfigPath,

    [Parameter(ParameterSetName = 'Apply')]
    [string]$OutputDir,

    [Parameter(ParameterSetName = 'Apply')]
    [switch]$DryRun,

    [Parameter(Mandatory = $true, ParameterSetName = 'Init')]
    [switch]$InitTemplate,

    [switch]$Force
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

function Fail([string]$message) {
    throw $message
}

function SingleQuoted([string]$value) {
    return "'" + ($value -replace "'", "''") + "'"
}

function Normalize-Serial([string]$value) {
    return ($value -replace '[\s:]', '').ToUpperInvariant()
}

function Assert-Url([string]$value, [string]$name) {
    $uri = $null
    if (-not [Uri]::TryCreate($value, [UriKind]::Absolute, [ref]$uri)) {
        Fail "$name 不是合法 URL：$value"
    }
    if ($uri.Scheme -ne 'https') {
        Fail "$name 必须是 HTTPS：$value"
    }
    if ($uri.Query -and $uri.Query.Length -gt 0) {
        Fail "$name 不能带查询串：$value"
    }
    if ($uri.Host -in @('localhost', '127.0.0.1', '::1')) {
        Fail "$name 不能使用 localhost：$value"
    }
    return $uri.AbsoluteUri
}

function Assert-Secret32([string]$value, [string]$name) {
    $length = [System.Text.Encoding]::UTF8.GetByteCount($value.Trim())
    if ($length -ne 32) {
        Fail "$name 必须为 32 字节，当前为 $length 字节"
    }
    return $value.Trim()
}

function Resolve-InputPath([string]$baseDir, [string]$value) {
    if ([string]::IsNullOrWhiteSpace($value)) {
        return $null
    }
    if ([System.IO.Path]::IsPathRooted($value)) {
        return [System.IO.Path]::GetFullPath($value)
    }
    return [System.IO.Path]::GetFullPath((Join-Path $baseDir $value))
}

function Read-KeyText([string]$path, [string]$label) {
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) {
        Fail "$label 文件不存在：$path"
    }
    $text = [System.IO.File]::ReadAllText($path)
    if ([string]::IsNullOrWhiteSpace($text)) {
        Fail "$label 文件为空：$path"
    }
    return $text
}

function Assert-PrivateKey([string]$text, [string]$label, [bool]$allowRawBase64) {
    if ($text -match 'BEGIN RSA PRIVATE KEY') {
        Fail "$label 是 PKCS#1 格式，请先转换：openssl pkcs8 -topk8 -nocrypt -in old.pem -out apiclient_key.pem"
    }
    if ($text -match 'BEGIN PRIVATE KEY') {
        return
    }
    if ($allowRawBase64) {
        $compact = ($text -replace '\s', '')
        if ($compact.Length -gt 100 -and $compact -match '^[A-Za-z0-9+/=]+$') {
            return
        }
    }
    Fail "$label 需为 PKCS#8 PEM（-----BEGIN PRIVATE KEY-----）"
}

function Assert-PublicKey([string]$text, [string]$label) {
    if ($text -match 'BEGIN CERTIFICATE' -or $text -match 'BEGIN PUBLIC KEY') {
        return
    }
    $compact = ($text -replace '\s', '')
    if ($compact.Length -gt 100 -and $compact -match '^[A-Za-z0-9+/=]+$') {
        return
    }
    Fail "$label 需为 X.509 证书或 PUBLIC KEY PEM"
}

function Copy-Key([string]$source, [string]$destDir, [string]$destName) {
    $dest = Join-Path $destDir $destName
    if (-not $DryRun) {
        New-Item -ItemType Directory -Path $destDir -Force | Out-Null
        if ([System.IO.Path]::GetFullPath($source) -ne [System.IO.Path]::GetFullPath($dest)) {
            Copy-Item -LiteralPath $source -Destination $dest -Force
        }
    }
    return $dest
}

function Write-SecretFile([string]$destDir, [string]$destName, [string]$secret) {
    $dest = Join-Path $destDir $destName
    if (-not $DryRun) {
        New-Item -ItemType Directory -Path $destDir -Force | Out-Null
        [System.IO.File]::WriteAllText($dest, $secret, $utf8NoBom)
    }
    return $dest
}

function Require-Fields($object, [string[]]$fields, [string]$prefix) {
    foreach ($field in $fields) {
        $value = $object.$field
        if ($null -eq $value -or [string]::IsNullOrWhiteSpace([string]$value)) {
            Fail "$prefix.$field 不能为空"
        }
    }
}

# ---------------------------------------------------------------- 生成模板
if ($InitTemplate) {
    $templateDir = Join-Path $projectRoot '.local\merchant-real'
    $templatePath = Join-Path $templateDir 'real-merchant.json'
    if ((Test-Path -LiteralPath $templatePath) -and -not $Force) {
        Fail "模板已存在：$templatePath（如需覆盖请加 -Force）"
    }
    $template = @'
{
  "defaultProvider": "wechat",
  "alipay": {
    "enabled": false,
    "appId": "",
    "privateKeyPath": "C:\\path\\alipay_app_private_key.txt",
    "publicKeyPath": "C:\\path\\alipay_public_key.txt",
    "gateway": "https://openapi.alipay.com/gateway.do",
    "notifyUrl": "https://your-domain.com/ecommerce/api/payment/notify",
    "returnUrl": "https://your-domain.com/ecommerce/api/payment/return"
  },
  "wechat": {
    "enabled": false,
    "appId": "",
    "mchId": "",
    "merchantSerialNo": "",
    "privateKeyPath": "C:\\path\\apiclient_key.pem",
    "publicKeyId": "",
    "platformSerialNo": "",
    "platformPublicKeyPath": "C:\\path\\wechatpay_public_key.pem",
    "apiV3Key": "",
    "apiV3KeyPath": "",
    "gateway": "https://api.mch.weixin.qq.com",
    "notifyUrl": "https://your-domain.com/ecommerce/api/payment/notify/wechat",
    "returnUrl": "https://your-domain.com/ecommerce/api/payment/return",
    "h5AppUrl": "https://your-domain.com/ecommerce"
  },
  "douyin": {
    "enabled": false,
    "appId": "",
    "mchId": "",
    "merchantSerialNo": "",
    "privateKeyPath": "C:\\path\\apiclient_key.pem",
    "platformSerialNo": "",
    "platformPublicKeyPath": "C:\\path\\douyinpay_public_key.pem",
    "encryptKey": "",
    "encryptKeyPath": "",
    "gateway": "https://api.douyinpay.com",
    "notifyUrl": "https://your-domain.com/ecommerce/api/payment/notify/douyin",
    "returnUrl": "https://your-domain.com/ecommerce/api/payment/return",
    "h5AppUrl": "https://your-domain.com/ecommerce"
  }
}
'@
    if (-not (Test-Path -LiteralPath $templateDir)) {
        New-Item -ItemType Directory -Path $templateDir -Force | Out-Null
    }
    [System.IO.File]::WriteAllText($templatePath, $template, $utf8NoBom)
    Write-Host "已生成真实商户配置模板：$templatePath"
    Write-Host "请填写后执行： .\scripts\switch-real-merchant.ps1 -ConfigPath `"$templatePath`" -Force"
    return
}

# ---------------------------------------------------------------- 读取配置
if (-not (Test-Path -LiteralPath $ConfigPath -PathType Leaf)) {
    Fail "配置文件不存在：$ConfigPath"
}
$configPathFull = (Resolve-Path -LiteralPath $ConfigPath).Path
$configDir = Split-Path -Parent $configPathFull
$config = Get-Content -LiteralPath $configPathFull -Raw -Encoding UTF8 | ConvertFrom-Json
if ($null -eq $config) {
    Fail "配置文件不是合法 JSON：$configPathFull"
}

if ([string]::IsNullOrWhiteSpace($OutputDir)) {
    $OutputDir = Join-Path $projectRoot '.local\merchant-real'
}
$OutputDir = [System.IO.Path]::GetFullPath($OutputDir)
if ((Test-Path -LiteralPath $OutputDir) -and -not $Force -and -not $DryRun) {
    Fail "输出目录已存在：$OutputDir（如需覆盖请加 -Force）"
}

$enabledProviders = New-Object System.Collections.Generic.List[string]
foreach ($provider in @('alipay', 'wechat', 'douyin')) {
    if ($config.$provider -and $config.$provider.enabled -eq $true) {
        $enabledProviders.Add($provider)
    }
}
if ($enabledProviders.Count -eq 0) {
    Fail "至少启用一个真实渠道（alipay / wechat / douyin 的 enabled 设为 true）"
}

$defaultProvider = [string]$config.defaultProvider
if ([string]::IsNullOrWhiteSpace($defaultProvider)) {
    $defaultProvider = $enabledProviders[0]
}
if ($enabledProviders -notcontains $defaultProvider) {
    Fail "defaultProvider=$defaultProvider 不在已启用渠道中"
}

$envLines = New-Object System.Collections.Generic.List[string]
$envLines.Add('# 真实商户支付环境变量（由 scripts/switch-real-merchant.ps1 生成，勿提交仓库）')
$envLines.Add('# 使用前确认：公网 HTTPS 回调已生效、商户证书序列号与平台公钥匹配')
$ordered = @($defaultProvider) + @($enabledProviders | Where-Object { $_ -ne $defaultProvider })
$envLines.Add('$env:APP_PAYMENT_PROVIDER = ' + (SingleQuoted (($ordered | ForEach-Object { $_.ToUpperInvariant() }) -join ',')))

$summary = New-Object System.Collections.Generic.List[string]

# ---------------------------------------------------------------- 支付宝
if ($enabledProviders -contains 'alipay') {
    $a = $config.alipay
    Require-Fields $a @('appId', 'privateKeyPath', 'publicKeyPath', 'notifyUrl', 'returnUrl') 'alipay'
    $gateway = if ([string]::IsNullOrWhiteSpace([string]$a.gateway)) { 'https://openapi.alipay.com/gateway.do' } else { [string]$a.gateway }
    $notifyUrl = Assert-Url ([string]$a.notifyUrl) 'alipay.notifyUrl'
    $returnUrl = Assert-Url ([string]$a.returnUrl) 'alipay.returnUrl'
    if (-not $notifyUrl.EndsWith('/api/payment/notify')) {
        Write-Warning "alipay.notifyUrl 未以 /api/payment/notify 结尾，请确认支付宝后台配置一致"
    }
    $privateSource = Resolve-InputPath $configDir ([string]$a.privateKeyPath)
    $publicSource = Resolve-InputPath $configDir ([string]$a.publicKeyPath)
    $privateText = Read-KeyText $privateSource 'alipay.privateKeyPath'
    $publicText = Read-KeyText $publicSource 'alipay.publicKeyPath'
    Assert-PrivateKey $privateText 'alipay.privateKeyPath' $true
    Assert-PublicKey $publicText 'alipay.publicKeyPath'
    $keyDir = Join-Path $OutputDir 'alipay'
    $privateDest = Copy-Key $privateSource $keyDir 'app_private_key.pem'
    $publicDest = Copy-Key $publicSource $keyDir 'alipay_public_key.pem'
    $envLines.Add('$env:APP_PAYMENT_NOTIFY_URL = ' + (SingleQuoted $notifyUrl))
    $envLines.Add('$env:APP_PAYMENT_RETURN_URL = ' + (SingleQuoted $returnUrl))
    $envLines.Add('$env:ALIPAY_GATEWAY = ' + (SingleQuoted $gateway))
    $envLines.Add('$env:ALIPAY_APP_ID = ' + (SingleQuoted ([string]$a.appId).Trim()))
    $envLines.Add('$env:ALIPAY_PRIVATE_KEY_PATH = ' + (SingleQuoted $privateDest))
    $envLines.Add('$env:ALIPAY_PUBLIC_KEY_PATH = ' + (SingleQuoted $publicDest))
    $summary.Add("支付宝: appId=$($a.appId) gateway=$gateway")
}

# ---------------------------------------------------------------- 微信支付
if ($enabledProviders -contains 'wechat') {
    $w = $config.wechat
    Require-Fields $w @('appId', 'mchId', 'merchantSerialNo', 'privateKeyPath', 'platformPublicKeyPath', 'notifyUrl', 'returnUrl', 'h5AppUrl') 'wechat'
    if ([string]::IsNullOrWhiteSpace([string]$w.publicKeyId) -and [string]::IsNullOrWhiteSpace([string]$w.platformSerialNo)) {
        Fail 'wechat.publicKeyId 与 wechat.platformSerialNo 至少填写一个'
    }
    if ([string]::IsNullOrWhiteSpace([string]$w.apiV3Key) -and [string]::IsNullOrWhiteSpace([string]$w.apiV3KeyPath)) {
        Fail 'wechat.apiV3Key 与 wechat.apiV3KeyPath 至少填写一个'
    }
    $gateway = if ([string]::IsNullOrWhiteSpace([string]$w.gateway)) { 'https://api.mch.weixin.qq.com' } else { [string]$w.gateway }
    $notifyUrl = Assert-Url ([string]$w.notifyUrl) 'wechat.notifyUrl'
    $returnUrl = Assert-Url ([string]$w.returnUrl) 'wechat.returnUrl'
    $h5AppUrl = Assert-Url ([string]$w.h5AppUrl) 'wechat.h5AppUrl'
    if (-not $notifyUrl.EndsWith('/api/payment/notify/wechat')) {
        Write-Warning "wechat.notifyUrl 未以 /api/payment/notify/wechat 结尾，请确认与微信商户平台配置一致"
    }
    $privateSource = Resolve-InputPath $configDir ([string]$w.privateKeyPath)
    $publicSource = Resolve-InputPath $configDir ([string]$w.platformPublicKeyPath)
    $privateText = Read-KeyText $privateSource 'wechat.privateKeyPath'
    $publicText = Read-KeyText $publicSource 'wechat.platformPublicKeyPath'
    Assert-PrivateKey $privateText 'wechat.privateKeyPath' $false
    Assert-PublicKey $publicText 'wechat.platformPublicKeyPath'
    if (-not [string]::IsNullOrWhiteSpace([string]$w.apiV3Key)) {
        $apiV3Key = Assert-Secret32 ([string]$w.apiV3Key) 'wechat.apiV3Key'
    } else {
        $apiV3Source = Resolve-InputPath $configDir ([string]$w.apiV3KeyPath)
        $apiV3Key = Assert-Secret32 (Read-KeyText $apiV3Source 'wechat.apiV3KeyPath') 'wechat.apiV3KeyPath'
    }
    $keyDir = Join-Path $OutputDir 'wechat'
    $privateDest = Copy-Key $privateSource $keyDir 'apiclient_key.pem'
    $publicDest = Copy-Key $publicSource $keyDir 'platform_public_key.pem'
    $apiV3Dest = Write-SecretFile $keyDir 'api_v3_key.txt' $apiV3Key
    $envLines.Add('$env:WECHAT_GATEWAY = ' + (SingleQuoted $gateway))
    $envLines.Add('$env:WECHAT_APP_ID = ' + (SingleQuoted ([string]$w.appId).Trim()))
    $envLines.Add('$env:WECHAT_MCH_ID = ' + (SingleQuoted ([string]$w.mchId).Trim()))
    $envLines.Add('$env:WECHAT_MERCHANT_SERIAL_NO = ' + (SingleQuoted (Normalize-Serial ([string]$w.merchantSerialNo))))
    $envLines.Add('$env:WECHAT_PRIVATE_KEY_PATH = ' + (SingleQuoted $privateDest))
    if (-not [string]::IsNullOrWhiteSpace([string]$w.publicKeyId)) {
        $envLines.Add('$env:WECHAT_PUBLIC_KEY_ID = ' + (SingleQuoted ([string]$w.publicKeyId).Trim()))
    } else {
        $envLines.Add('$env:WECHAT_PLATFORM_SERIAL_NO = ' + (SingleQuoted (Normalize-Serial ([string]$w.platformSerialNo))))
    }
    $envLines.Add('$env:WECHAT_PUBLIC_KEY_PATH = ' + (SingleQuoted $publicDest))
    $envLines.Add('$env:WECHAT_API_V3_KEY_PATH = ' + (SingleQuoted $apiV3Dest))
    $envLines.Add('$env:WECHAT_NOTIFY_URL = ' + (SingleQuoted $notifyUrl))
    $envLines.Add('$env:WECHAT_RETURN_URL = ' + (SingleQuoted $returnUrl))
    $envLines.Add('$env:WECHAT_H5_APP_URL = ' + (SingleQuoted $h5AppUrl))
    $summary.Add("微信支付: appId=$($w.appId) mchId=$($w.mchId) 验签=$($w.publicKeyId)$($w.platformSerialNo)")
}

# ---------------------------------------------------------------- 抖音支付
if ($enabledProviders -contains 'douyin') {
    $d = $config.douyin
    Require-Fields $d @('appId', 'mchId', 'merchantSerialNo', 'privateKeyPath', 'platformSerialNo', 'platformPublicKeyPath', 'notifyUrl', 'returnUrl', 'h5AppUrl') 'douyin'
    if ([string]::IsNullOrWhiteSpace([string]$d.encryptKey) -and [string]::IsNullOrWhiteSpace([string]$d.encryptKeyPath)) {
        Fail 'douyin.encryptKey 与 douyin.encryptKeyPath 至少填写一个'
    }
    $gateway = if ([string]::IsNullOrWhiteSpace([string]$d.gateway)) { 'https://api.douyinpay.com' } else { [string]$d.gateway }
    $notifyUrl = Assert-Url ([string]$d.notifyUrl) 'douyin.notifyUrl'
    $returnUrl = Assert-Url ([string]$d.returnUrl) 'douyin.returnUrl'
    $h5AppUrl = Assert-Url ([string]$d.h5AppUrl) 'douyin.h5AppUrl'
    if (-not $notifyUrl.EndsWith('/api/payment/notify/douyin')) {
        Write-Warning "douyin.notifyUrl 未以 /api/payment/notify/douyin 结尾，请确认与抖音支付商户平台配置一致"
    }
    $privateSource = Resolve-InputPath $configDir ([string]$d.privateKeyPath)
    $publicSource = Resolve-InputPath $configDir ([string]$d.platformPublicKeyPath)
    $privateText = Read-KeyText $privateSource 'douyin.privateKeyPath'
    $publicText = Read-KeyText $publicSource 'douyin.platformPublicKeyPath'
    Assert-PrivateKey $privateText 'douyin.privateKeyPath' $false
    Assert-PublicKey $publicText 'douyin.platformPublicKeyPath'
    if (-not [string]::IsNullOrWhiteSpace([string]$d.encryptKey)) {
        $encryptKey = Assert-Secret32 ([string]$d.encryptKey) 'douyin.encryptKey'
    } else {
        $encryptSource = Resolve-InputPath $configDir ([string]$d.encryptKeyPath)
        $encryptKey = Assert-Secret32 (Read-KeyText $encryptSource 'douyin.encryptKeyPath') 'douyin.encryptKeyPath'
    }
    $keyDir = Join-Path $OutputDir 'douyin'
    $privateDest = Copy-Key $privateSource $keyDir 'apiclient_key.pem'
    $publicDest = Copy-Key $publicSource $keyDir 'platform_public_key.pem'
    $encryptDest = Write-SecretFile $keyDir 'encrypt_key.txt' $encryptKey
    $envLines.Add('$env:DOUYIN_GATEWAY = ' + (SingleQuoted $gateway))
    $envLines.Add('$env:DOUYIN_APP_ID = ' + (SingleQuoted ([string]$d.appId).Trim()))
    $envLines.Add('$env:DOUYIN_MCH_ID = ' + (SingleQuoted ([string]$d.mchId).Trim()))
    $envLines.Add('$env:DOUYIN_MERCHANT_SERIAL_NO = ' + (SingleQuoted (Normalize-Serial ([string]$d.merchantSerialNo))))
    $envLines.Add('$env:DOUYIN_PLATFORM_SERIAL_NO = ' + (SingleQuoted (Normalize-Serial ([string]$d.platformSerialNo))))
    $envLines.Add('$env:DOUYIN_PRIVATE_KEY_PATH = ' + (SingleQuoted $privateDest))
    $envLines.Add('$env:DOUYIN_PUBLIC_KEY_PATH = ' + (SingleQuoted $publicDest))
    $envLines.Add('$env:DOUYIN_ENCRYPT_KEY_PATH = ' + (SingleQuoted $encryptDest))
    $envLines.Add('$env:DOUYIN_NOTIFY_URL = ' + (SingleQuoted $notifyUrl))
    $envLines.Add('$env:DOUYIN_RETURN_URL = ' + (SingleQuoted $returnUrl))
    $envLines.Add('$env:DOUYIN_H5_APP_URL = ' + (SingleQuoted $h5AppUrl))
    $summary.Add("抖音支付: appId=$($d.appId) mchId=$($d.mchId) 平台序列号=$(Normalize-Serial ([string]$d.platformSerialNo))")
}

$envLines.Add('')
$envLines.Add('# 启动前设置数据库口令：$env:DB_PASSWORD = ''<你的数据库口令>''')
$envPath = Join-Path $OutputDir 'env.real.ps1'

if ($DryRun) {
    Write-Host '=== 校验通过（DryRun，不写入文件） ==='
    $summary | ForEach-Object { Write-Host "  $_" }
    Write-Host "  输出目录: $OutputDir"
    Write-Host "  渠道顺序: $($ordered -join ',')"
    return
}

if (-not (Test-Path -LiteralPath $OutputDir)) {
    New-Item -ItemType Directory -Path $OutputDir -Force | Out-Null
}
[System.IO.File]::WriteAllLines($envPath, $envLines, $utf8NoBom)

Write-Host '=== 真实商户配置已生成 ==='
$summary | ForEach-Object { Write-Host "  $_" }
Write-Host "  环境文件: $envPath"
Write-Host ''
Write-Host '下一步（请先确认已完成真实扣款测试准备）：'
Write-Host "  . `"$envPath`""
Write-Host '  $env:DB_PASSWORD = ''<你的数据库口令>'''
Write-Host '  java -jar target\e-commerce-1.0-SNAPSHOT.jar --server.port=18080'
Write-Host ''
Write-Host '注意：真实渠道会产生真实资金流，建议先用 1 分钱订单验证支付与退款。'
