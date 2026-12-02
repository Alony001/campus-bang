# 校园帮 · 按课程要求生成提交包
#
# 课程要求的结构（附录B）：
#   班级-姓名-学号-大作业/
#     ├─ 01-可行性分析报告/
#     ├─ 02-源代码/
#     ├─ 03-大作业报告/
#     └─ 04-部署说明/
#
# 用法：powershell -NoProfile -ExecutionPolicy Bypass -File .\05-提交包核验\build-submission.ps1
# 只读源文件，不删除任何原始内容；输出写到 -OutDir（默认 05-提交包核验/dist-submission）。

param(
    [string]$OutDir = (Join-Path $PSScriptRoot 'dist-submission'),
    [string]$Name = 'XX班-XXX-XXXXXXXX'
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$excludeDirs = @('target', 'upload', '.backup', '.idea', 'node_modules', 'dist', 'dist-submission', '.git')
$excludeFiles = @('*.iml', '*.log', '*.original', 'Thumbs.db', '.DS_Store')
# 已废弃的 MySQL 版脚本不进提交包：文件头写着「不要执行」，但交到别人手里就可能被执行
$excludeNames = @('schema.sql', 'seed.sql')
# 目录排除只按「路径前缀」判断，不能按「任意一段目录名」判断 ——
# 后者会把 Java 包 com/campus/bang/upload 当成运行时上传目录一起剔掉，
# 结果提交包缺少 UploadController，解压后根本编译不过。
$excludePrefixes = @('campus-bang/target/', 'campus-bang/upload/', 'campus-bang/.backup/',
    'campus-bang/.idea/', 'campus-bang/node_modules/')

function Copy-Tree($src, $dst) {
    if (-not (Test-Path -LiteralPath $src)) { throw "缺少目录：$src" }
    Get-ChildItem -LiteralPath $src -Recurse -File | ForEach-Object {
        $rel = $_.FullName.Substring($src.Length).TrimStart('\', '/')
        $parts = $rel -split '[\\/]'
        $posix = ($rel -replace '\\', '/')
        if ($excludePrefixes | Where-Object { $posix.StartsWith($_) }) { return }
        if ($excludeDirs -contains $parts[0] -and $parts[0] -in @('node_modules', '.git')) { return }
        if ($excludeNames -contains $_.Name) { return }
        if ($excludeFiles | Where-Object { $rel -like $_ }) { return }
        $target = Join-Path $dst $rel
        $dir = Split-Path $target -Parent
        if (-not (Test-Path -LiteralPath $dir)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
        Copy-Item -LiteralPath $_.FullName -Destination $target
    }
}

$stage = Join-Path $env:TEMP ('submission-' + [guid]::NewGuid().ToString('N'))
$box = Join-Path $stage "$Name-大作业"
New-Item -ItemType Directory -Path $box -Force | Out-Null

Write-Host "源目录：$root"
Write-Host "暂存：$box"

# 01 可行性分析报告
$feasDst = Join-Path $box '01-可行性分析报告'
New-Item -ItemType Directory -Path $feasDst -Force | Out-Null
Get-ChildItem -LiteralPath (Join-Path $root '01-可行性分析报告') -Filter *.docx | ForEach-Object {
    $newName = if ($_.Name -match '^XX班-XXX-XXXXXXXX-(.+)$') { "$Name-$($matches[1])" } else { $_.Name }
    Copy-Item -LiteralPath $_.FullName -Destination (Join-Path $feasDst $newName)
}
Write-Host "  01 完成"

# 02 源代码
Copy-Tree (Join-Path $root '02-源代码') (Join-Path $box '02-源代码')
Write-Host "  02 完成"

# 03 大作业报告（含截图）
$reportDst = Join-Path $box '03-大作业报告'
New-Item -ItemType Directory -Path $reportDst -Force | Out-Null
Copy-Item -LiteralPath (Join-Path $root '03-大作业报告/大作业报告.md') -Destination (Join-Path $reportDst "$Name-校园帮系统开发与实现大作业报告.md")
Copy-Tree (Join-Path $root '03-大作业报告/截图') (Join-Path $reportDst '截图')
Write-Host "  03 完成"

# 04 部署说明
Copy-Tree (Join-Path $root '04-部署说明') (Join-Path $box '04-部署说明')
Write-Host "  04 完成"

# 打包
if (-not (Test-Path -LiteralPath $OutDir)) { New-Item -ItemType Directory -Path $OutDir -Force | Out-Null }
$zip = Join-Path $OutDir "$Name-大作业.zip"
if (Test-Path -LiteralPath $zip) { Remove-Item -LiteralPath $zip -Force }
Compress-Archive -Path $box -DestinationPath $zip -CompressionLevel Optimal
Remove-Item -LiteralPath $stage -Recurse -Force

$mb = [math]::Round((Get-Item -LiteralPath $zip).Length / 1MB, 2)
Write-Host ""
Write-Host "已生成：$zip（$mb MB，上限 10 MB）"
if ($mb -gt 10) { Write-Host "超过 10 MB，需继续精简" -ForegroundColor Red; exit 1 }
exit 0
