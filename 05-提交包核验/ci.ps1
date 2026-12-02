# 本地 CI：一条命令跑完全部验收，输出「通过/失败」
#
# 为什么需要它：Gitee 不执行 GitHub Actions，而 GitHub 在部分网络下不可达。
# 这个脚本把 ci.yml 里的步骤在本地用 Docker 完整跑一遍，任何装了 Docker 的机器都能复现。
#
# 用法：
#   powershell -NoProfile -ExecutionPolicy Bypass -File .\05-提交包核验\ci.ps1
#   -SkipDocker   跳过容器，直接用本机 jar + 本机 PostgreSQL（需要 DB_URL）
#
# 退出码：0 全绿，1 有失败。

param(
    [string]$ComposeDir = '',
    [switch]$SkipDocker,
    [int]$Port = 8080
)

$ErrorActionPreference = 'Continue'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
if (-not $ComposeDir) { $ComposeDir = Join-Path $root '02-源代码' }
$testDir = Join-Path $root '02-源代码\campus-bang\src\test\js'

$script:failed = 0
function Step($name, [scriptblock]$action) {
    Write-Host ""
    Write-Host "== $name" -ForegroundColor Cyan
    $stepOk = $true
    try {
        & $action
        if ($LASTEXITCODE -ne 0) { $stepOk = $false }
    } catch {
        Write-Host "  $($_.Exception.Message)" -ForegroundColor Red
        $stepOk = $false
    }
    if (-not $stepOk) {
        Write-Host "  [FAIL] $name" -ForegroundColor Red
        $script:failed++
    } else {
        Write-Host "  [OK]   $name" -ForegroundColor Green
    }
}

Write-Host "校园帮 · 本地 CI" -ForegroundColor White
Write-Host "项目根：$root"

# 1. 构建 + 单元测试
Step '构建与单元测试（mvn package）' {
    Push-Location (Join-Path $root '02-源代码\campus-bang')
    & mvn.cmd -B -q package
    Pop-Location
}

# 2. 前端静态回归（不需要网络与数据库）
Step '前端静态回归' {
    & node (Join-Path $testDir 'frontend-regression.test.js')
}

if ($SkipDocker) {
    Write-Host ""
    Write-Host "已跳过容器步骤。请自行保证 $Port 端口有可用实例，再单独跑 e2e/media/ops。" -ForegroundColor Yellow
} else {
    # 3. 容器栈：重建数据卷，保证 e2e 跑在干净库上
    #    REGISTER_PER_HOUR 放宽：e2e + 媒体回归会连续注册十来个账号，
    #    默认 10 次/IP/小时是生产口径，测试环境必须放大，否则测的是限流不是功能。
    $env:REGISTER_PER_HOUR = '100'
    Step '容器构建与启动（docker compose up -d --build）' {
        Push-Location $ComposeDir
        & docker compose down -v 2>&1 | Out-Null
        & docker compose up -d --build
        Pop-Location
    }

    # 4. 等健康检查通过
    Step '等待服务健康' {
        $ok = $false
        for ($i = 0; $i -lt 60; $i++) {
            try {
                $r = Invoke-WebRequest -Uri "http://127.0.0.1:$Port/api/health" -UseBasicParsing -TimeoutSec 3
                if ($r.StatusCode -eq 200) { $ok = $true; break }
            } catch { }
            Start-Sleep -Seconds 2
        }
        if (-not $ok) { throw '服务未在 120 秒内通过健康检查' }
    }

    $env:E2E_BASE_URL = "http://127.0.0.1:$Port"
    $env:MEDIA_BASE_URL = "http://127.0.0.1:$Port"
    $env:OPS_BASE_URL = "http://127.0.0.1:$Port"

    Step '整链路回归（真实 PostgreSQL）' { & node (Join-Path $testDir 'pg-e2e.test.js') }
    Step '运维接口冒烟' { & node (Join-Path $testDir 'ops-smoke.test.js') }
    Step '媒体权限回归' { & node (Join-Path $testDir 'media-access.test.js') }

    # 5. 收尾：保留容器便于排查，只打印状态
    Write-Host ""
    Write-Host "== 容器状态" -ForegroundColor Cyan
    Push-Location $ComposeDir
    & docker compose ps --format '{{.Name}} {{.Status}}'
    Pop-Location
}

Write-Host ""
if ($script:failed -gt 0) {
    Write-Host "==== 结论：$($script:failed) 步失败 ====" -ForegroundColor Red
    exit 1
}
Write-Host "==== 结论：全部通过 ====" -ForegroundColor Green
exit 0
