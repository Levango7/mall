[CmdletBinding()]
param(
    [string]$DbPassword = $env:DB_PASSWORD,
    [int]$Port = 18080,
    [switch]$StartApp,
    [switch]$SkipTests,
    [switch]$DatabaseOnly
)

$ErrorActionPreference = 'Stop'
$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..\..\..')).Path
if (-not (Test-Path (Join-Path $ProjectRoot 'pom.xml'))) {
    throw "未找到项目根目录的 pom.xml：$ProjectRoot"
}
if ([string]::IsNullOrWhiteSpace($DbPassword)) {
    throw '请先设置 DB_PASSWORD 环境变量，或传入 -DbPassword；不要把口令写入仓库。'
}
$env:DB_PASSWORD = $DbPassword

function Wait-DockerReady {
    for ($i = 0; $i -lt 48; $i++) {
        docker info --format '{{.ServerVersion}}' 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) {
            Write-Output '[OK] Docker 引擎已就绪'
            return
        }
        Start-Sleep -Seconds 5
    }
    throw 'Docker 引擎在 240 秒内未就绪，请检查 Docker Desktop。'
}

function Start-DockerIfNeeded {
    docker info --format '{{.ServerVersion}}' 2>$null | Out-Null
    if ($LASTEXITCODE -eq 0) {
        return
    }

    $candidates = @(
        'E:\Docker\Program\Docker Desktop.exe',
        "$env:ProgramFiles\Docker\Docker\Docker Desktop.exe",
        "${env:ProgramFiles(x86)}\Docker\Docker\Docker Desktop.exe"
    )
    $desktop = $candidates | Where-Object { Test-Path $_ } | Select-Object -First 1
    if (-not $desktop) {
        throw 'Docker Desktop 未运行，且未找到可执行文件。'
    }
    Write-Output "[..] 启动 Docker Desktop：$desktop"
    Start-Process -FilePath $desktop -ArgumentList '-Autostart'
    Wait-DockerReady
}

function Wait-PostgresReady {
    for ($i = 0; $i -lt 24; $i++) {
        docker exec ecommerce-pg pg_isready -U ecommerce -d ecommerce 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) {
            Write-Output '[OK] PostgreSQL ecommerce-pg 已就绪'
            return
        }
        Start-Sleep -Seconds 3
    }
    throw 'PostgreSQL 容器在 72 秒内未就绪，请检查 docker logs ecommerce-pg。'
}

Start-DockerIfNeeded
$containers = docker ps -a --format '{{.Names}}'
if ($containers -notcontains 'ecommerce-pg') {
    throw 'ecommerce-pg 容器不存在。请按 README 的 docker run 命令创建；不要自动删除或重建数据卷。'
}
$running = docker ps --filter 'name=ecommerce-pg' --format '{{.Names}}'
if ($running -notcontains 'ecommerce-pg') {
    docker start ecommerce-pg | Out-Null
    Write-Output '[OK] 已启动 ecommerce-pg'
}
Wait-PostgresReady

if ($DatabaseOnly) {
    Write-Output '[DONE] 数据库恢复完成（-DatabaseOnly）'
    exit 0
}

Push-Location $ProjectRoot
try {
    if (-not $SkipTests) {
        Write-Output '[..] 运行 Maven 全量测试'
        & mvn.cmd test
        if ($LASTEXITCODE -ne 0) {
            throw 'Maven 测试失败。'
        }
    }

    if ($StartApp) {
        Write-Output '[..] 打包可执行 jar'
        & mvn.cmd -q -DskipTests package
        if ($LASTEXITCODE -ne 0) {
            throw 'Maven 打包失败；如果 jar 被运行中的应用占用，请先停止该进程。'
        }

        $listeners = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
        foreach ($listener in $listeners) {
            Write-Output "[..] 停止占用端口 $Port 的进程 $($listener.OwningProcess)"
            Stop-Process -Id $listener.OwningProcess -Force -ErrorAction SilentlyContinue
        }
        Start-Sleep -Seconds 2

        $jar = Join-Path $ProjectRoot 'target\e-commerce-1.0-SNAPSHOT.jar'
        $outLog = Join-Path $ProjectRoot 'target\app.log'
        $errLog = Join-Path $ProjectRoot 'target\app-error.log'
        $process = Start-Process -FilePath 'java.exe' `
            -ArgumentList @('-jar', $jar, "--server.port=$Port") `
            -WorkingDirectory $ProjectRoot `
            -RedirectStandardOutput $outLog -RedirectStandardError $errLog `
            -WindowStyle Hidden -PassThru

        $ready = $false
        for ($i = 0; $i -lt 30; $i++) {
            try {
                $response = Invoke-WebRequest -UseBasicParsing -TimeoutSec 3 `
                    -Uri "http://localhost:$Port/ecommerce/api/product/list"
                if ($response.StatusCode -eq 200) {
                    $ready = $true
                    break
                }
            } catch {
                Start-Sleep -Seconds 2
            }
        }
        if (-not $ready) {
            throw "应用未在 60 秒内就绪，请查看 $outLog 和 $errLog"
        }
        Write-Output "[OK] 应用已启动：http://localhost:$Port/ecommerce （PID $($process.Id)）"
    }
} finally {
    Pop-Location
}

Write-Output '[DONE] 恢复与验证完成'
