# 校园帮 · 提交包核验与打包
#
# 用法（在项目根目录执行）：
#   powershell -ExecutionPolicy Bypass -File .\05-提交包核验\check-package.ps1
#   powershell -ExecutionPolicy Bypass -File .\05-提交包核验\check-package.ps1 -Build
#
# 它做三件事：
#   1. 核验（只读）：必要文件是否齐全、禁止入包的东西是否还在、有没有敏感信息
#   2. 统计：入包文件数与体积，对照课程 10MB 上限
#   3. 打包（加 -Build 才做）：按排除规则生成 zip，原文件一个都不动
#
# 设计原则：默认只读。加 -Build 才写 zip，且 zip 只写到 05-提交包核验/dist/ 下。

param(
    [switch]$Build,
    [string]$OutDir = (Join-Path $PSScriptRoot 'dist')
)

$ErrorActionPreference = 'Stop'
$root = Resolve-Path (Join-Path $PSScriptRoot '..')
$fail = 0
$warn = 0

function Section($t) { Write-Host ""; Write-Host "== $t" -ForegroundColor Cyan }
function Ok($m)   { Write-Host "  [OK]   $m" -ForegroundColor Green }
function Bad($m)  { Write-Host "  [FAIL] $m" -ForegroundColor Red; $script:fail++ }
function Warn($m) { Write-Host "  [WARN] $m" -ForegroundColor Yellow; $script:warn++ }

# 入包排除规则（相对项目根）
$excludeDirs = @('target', 'upload', '.backup', '.idea', 'node_modules', 'dist', '.git')
$excludeFiles = @('*.iml', '*.log', '*.original', '.DS_Store', 'Thumbs.db')

function Test-Excluded($path) {
    $rel = $path.Substring($root.Path.Length).TrimStart('\', '/')
    $parts = $rel -split '[\\/]'
    foreach ($p in $parts) { if ($excludeDirs -contains $p) { return $true } }
    foreach ($pat in $excludeFiles) { if ($rel -like $pat) { return $true } }
    return $false
}

Write-Host "校园帮 · 提交包核验" -ForegroundColor White
Write-Host "项目根：$($root.Path)"

# ---------------------------------------------------------------- 1. 必要文件
Section "1. 必要文件"

$required = @(
    'README.md',
    'STATUS.md',
    'HANDOFF.md',
    '00-设计与文档/产品蓝图-01-定位与功能架构.md',
    '00-设计与文档/数据库设计-01-表结构与ER.md',
    '00-设计与文档/接口清单-01-REST接口定义.md',
    '00-设计与文档/界面规范-01-极简原则与术语.md',
    '00-设计与文档/PRD-01-页面与交互.md',
    '00-设计与文档/布局设计-01-信息架构与页面骨架.md',
    '00-设计与文档/合规说明-01-风险项与处理.md',
    '02-源代码/start-db.bat',
    '02-源代码/start-app.bat',
    '02-源代码/database/schema-pg.sql',
    '02-源代码/database/seed-pg.sql',
    '02-源代码/database/migration-v2-tool-stats.sql',
    '02-源代码/database/migration-v3-join-notify-guard.sql',
    '02-源代码/database/migration-v4-appeal-relation.sql',
    '02-源代码/database/migration-v5-org-media-publicity.sql',
    '02-源代码/database/migration-v6-media-access.sql',
    '02-源代码/campus-bang/pom.xml',
    '02-源代码/campus-bang/src/main/resources/application.yml',
    '03-大作业报告/大作业报告.md',
    '04-部署说明/部署说明.md'
)

foreach ($f in $required) {
    if (Test-Path (Join-Path $root $f)) { Ok $f } else { Bad "缺失：$f" }
}

# 可行性报告（docx）单独检查，文件名带占位符
$feas = Get-ChildItem (Join-Path $root '01-可行性分析报告') -Filter *.docx -ErrorAction SilentlyContinue
if ($feas) {
    Ok "可行性分析报告：$($feas[0].Name)（$([math]::Round($feas[0].Length/1KB)) KB）"
    if ($feas[0].Name -match 'XX班|XXX|XXXXXXXX') {
        Warn "可行性报告文件名含占位符 XX班-XXX-XXXXXXXX，提交前要替换"
    }
} else { Bad "缺失：01-可行性分析报告/*.docx" }

# 页面数
$pages = Get-ChildItem (Join-Path $root '02-源代码/campus-bang/src/main/resources/static') -Filter *.html
if ($pages.Count -eq 18) { Ok "静态页面：18 个" } else { Warn "静态页面：$($pages.Count) 个（文档写的是 18）" }

# Java 文件数
$java = Get-ChildItem (Join-Path $root '02-源代码/campus-bang/src/main/java') -Recurse -Filter *.java
if ($java.Count -eq 148) { Ok "Java 源文件：148 个" } else { Warn "Java 源文件：$($java.Count) 个（文档写的是 148）" }

# ---------------------------------------------------------------- 2. 不该入包的东西
Section "2. 不该入包的东西（存在是正常的，但必须被排除）"

foreach ($d in $excludeDirs) {
    $hits = Get-ChildItem (Join-Path $root $d) -ErrorAction SilentlyContinue
    if ($hits) { Ok "存在 $d\，打包时已排除" }
}

$jar = Join-Path $root '02-源代码/campus-bang/target/campus-bang.jar'
if (Test-Path $jar) {
    Ok "jar 存在（$([math]::Round((Get-Item $jar).Length/1MB,1)) MB），打包时已排除"
} else {
    Warn "没有 target/campus-bang.jar —— 老师拿到的包需要自己 mvn package"
}

# ---------------------------------------------------------------- 3. 敏感信息
Section "3. 敏感信息"

$scanFiles = Get-ChildItem $root -Recurse -File -Include *.md, *.java, *.yml, *.yaml, *.js, *.html, *.sql, *.bat, *.ps1 |
    Where-Object { -not (Test-Excluded $_.FullName) }

$patterns = @{
    '真实手机号'      = '\b1[3-9]\d{9}\b'
    '疑似私钥'        = 'BEGIN (RSA|OPENSSH|PRIVATE)'
    '云服务 AccessKey' = 'AKIA[0-9A-Z]{16}'
    '硬编码密码赋值'  = '(?i)(password|passwd|pwd)\s*[:=]\s*"(?!\*|$|\$\{)[^"]{6,}"'
}

foreach ($name in $patterns.Keys) {
    $hit = $scanFiles | Select-String -Pattern $patterns[$name] -AllMatches -ErrorAction SilentlyContinue |
        Where-Object { $_.Path -notmatch 'schema-pg\.sql|seed-pg\.sql|application\.yml|部署说明|大作业报告|HANDOFF' }
    # 测试夹具里的手机号是假号码，用来验证「联系方式外露」检测，不算泄露
    if ($name -eq '真实手机号') { $hit = $hit | Where-Object { $_.Path -notmatch '[\\/]test[\\/]' } }
    if ($hit) {
        Warn "$name 疑似命中 $($hit.Count) 处："
        $hit | Select-Object -First 5 | ForEach-Object { Write-Host "         $($_.Path.Replace($root.Path,'')):$($_.LineNumber)" }
    } else {
        Ok "$name：未发现"
    }
}

# 演示账号密码是公开的，单独确认
$yml = Get-Content (Join-Path $root '02-源代码/campus-bang/src/main/resources/application.yml') -Raw
if ($yml -match 'password:\s*\$\{DB_PASSWORD:postgres\}') {
    Warn "数据库默认口令是 postgres（演示可接受，上线必改）—— 见部署说明 §11"
} else { Ok "数据库默认口令已被覆盖" }

# ---------------------------------------------------------------- 4. 占位符
Section "4. 待替换的占位符"

$placeholderHits = $scanFiles | Select-String -Pattern 'XX班|XXXXXXXX' -ErrorAction SilentlyContinue |
    Where-Object { $_.Path -match '大作业报告|可行性' }
if ($placeholderHits) {
    Warn "报告里有 $($placeholderHits.Count) 处班级/姓名/学号占位符，提交前必须替换："
    $placeholderHits | Select-Object -First 6 | ForEach-Object {
        Write-Host "         $(Split-Path $_.Path -Leaf):$($_.LineNumber)"
    }
} else { Ok "报告里没有占位符" }

# ---------------------------------------------------------------- 5. 体积
Section "5. 体积"

$included = Get-ChildItem $root -Recurse -File | Where-Object { -not (Test-Excluded $_.FullName) }
$totalBytes = ($included | Measure-Object Length -Sum).Sum
$totalMB = [math]::Round($totalBytes / 1MB, 2)
$limitMB = 10

Write-Host ("  入包文件：{0} 个，合计 {1} MB" -f $included.Count, $totalMB)
if ($totalMB -le $limitMB) { Ok "在课程 $limitMB MB 上限内（余量 $([math]::Round($limitMB - $totalMB,2)) MB）" }
else { Bad "超过 $limitMB MB 上限，超 $([math]::Round($totalMB - $limitMB,2)) MB" }

$biggest = $included | Sort-Object Length -Descending | Select-Object -First 5
Write-Host "  最大的五个文件："
$biggest | ForEach-Object { Write-Host ("    {0,8:N0} KB  {1}" -f ($_.Length/1KB), $_.FullName.Replace($root.Path,'')) }

# ---------------------------------------------------------------- 6. 编码
Section "6. 编码（中文必须 UTF-8，不能是 GBK）"

$bad = 0
foreach ($f in $included | Where-Object { $_.Extension -in '.md', '.java', '.sql', '.js', '.html', '.css', '.yml' }) {
    $bytes = [System.IO.File]::ReadAllBytes($f.FullName)
    if ($bytes.Length -ge 2 -and $bytes[0] -eq 0xFF -and $bytes[1] -eq 0xFE) {
        Bad "UTF-16 LE 带 BOM：$($f.FullName.Replace($root.Path,''))"; $bad++
    } elseif ($bytes.Length -ge 3 -and $bytes[0] -eq 0xEF -and $bytes[1] -eq 0xBB -and $bytes[2] -eq 0xBF) {
        Warn "UTF-8 带 BOM：$($f.FullName.Replace($root.Path,''))"; $bad++
    }
}
if ($bad -eq 0) { Ok "全部为 UTF-8 无 BOM" }

# ---------------------------------------------------------------- 7. 打包
Section "7. 打包"

if ($Build) {
    if (-not (Test-Path $OutDir)) { New-Item -ItemType Directory -Path $OutDir | Out-Null }
    $zip = Join-Path $OutDir '校园帮-提交包.zip'
    if (Test-Path $zip) { Remove-Item $zip -Force }

    $stage = Join-Path $env:TEMP ("campus-pack-" + [guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $stage | Out-Null
    foreach ($f in $included) {
        $rel = $f.FullName.Substring($root.Path.Length).TrimStart('\', '/')
        $dest = Join-Path $stage $rel
        $destDir = Split-Path $dest -Parent
        if (-not (Test-Path $destDir)) { New-Item -ItemType Directory -Path $destDir -Force | Out-Null }
        Copy-Item $f.FullName $dest
    }
    Compress-Archive -Path (Join-Path $stage '*') -DestinationPath $zip -CompressionLevel Optimal
    Remove-Item $stage -Recurse -Force

    $zipMB = [math]::Round((Get-Item $zip).Length / 1MB, 2)
    Ok "已生成：$zip（$zipMB MB）"
    if ($zipMB -gt $limitMB) { Bad "压缩包超过 $limitMB MB" }
    Write-Host "  提醒：提交前把文件名改成「班级-姓名-学号-校园帮.zip」"
} else {
    Write-Host "  未打包。加 -Build 参数才会生成 zip："
    Write-Host "    powershell -ExecutionPolicy Bypass -File .\05-提交包核验\check-package.ps1 -Build"
}

# ---------------------------------------------------------------- 结论
Write-Host ""
Write-Host ("==== 结论：{0} 项失败，{1} 项警告 ====" -f $fail, $warn) -ForegroundColor $(if ($fail -gt 0) { 'Red' } elseif ($warn -gt 0) { 'Yellow' } else { 'Green' })
if ($fail -gt 0) { exit 1 } else { exit 0 }
