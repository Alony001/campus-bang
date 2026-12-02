# 数据库迁移：按版本顺序执行并记录，可重复运行
#
# 为什么不用 Flyway：本项目要求零新增依赖。这里用最小的「版本表 + 顺序执行」
# 达到同样目的：记录已执行版本、跳过已执行的、失败即停。
# 代价：没有 checksum 校验（改了已发布的脚本不会报错）。规则是——已发布的脚本不再修改。
#
# 用法：
#   powershell -NoProfile -ExecutionPolicy Bypass -File .\database\migrate.ps1 -Db campus_bang

param(
    [string]$Db = 'campus_bang',
    [string]$PgBin = 'D:\dev\pgsql\pgsql\bin',
    [string]$User = 'postgres',
    [string]$HostName = '127.0.0.1',
    [int]$Port = 5432
)

$ErrorActionPreference = 'Stop'
$psql = Join-Path $PgBin 'psql.exe'
if (-not (Test-Path $psql)) { throw "找不到 psql：$psql" }

$env:PGCLIENTENCODING = 'UTF8'

& $psql -X -q -h $HostName -p $Port -U $User -d $Db -v ON_ERROR_STOP=1 -c @"
CREATE TABLE IF NOT EXISTS schema_version (
  version     varchar(40) PRIMARY KEY,
  applied_at  timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  script      varchar(200) NOT NULL
);
"@
if ($LASTEXITCODE -ne 0) { throw '无法创建 schema_version' }

$scripts = Get-ChildItem -LiteralPath $PSScriptRoot -Filter 'migration-v*.sql' |
    Sort-Object { [int]([regex]::Match($_.Name, 'v(\d+)').Groups[1].Value) }

foreach ($s in $scripts) {
    $version = [regex]::Match($s.Name, 'v(\d+)').Groups[1].Value
    $done = & $psql -X -q -h $HostName -p $Port -U $User -d $Db -At `
        -c "SELECT 1 FROM schema_version WHERE version = 'v$version'"
    if ($done -eq '1') {
        Write-Host "跳过 v$version（已执行）"
        continue
    }
    Write-Host "执行 $($s.Name) ..."
    & $psql -X -q -h $HostName -p $Port -U $User -d $Db -v ON_ERROR_STOP=1 -f $s.FullName
    if ($LASTEXITCODE -ne 0) { throw "迁移失败：$($s.Name)，已停止，后续脚本未执行" }
    & $psql -X -q -h $HostName -p $Port -U $User -d $Db -v ON_ERROR_STOP=1 `
        -c "INSERT INTO schema_version (version, script) VALUES ('v$version', '$($s.Name)')"
    if ($LASTEXITCODE -ne 0) { throw "记录版本失败：v$version" }
}

Write-Host ''
& $psql -X -P pager=off -h $HostName -p $Port -U $User -d $Db `
    -c "SELECT version, applied_at FROM schema_version ORDER BY applied_at"
