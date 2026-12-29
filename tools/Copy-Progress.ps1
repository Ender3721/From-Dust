[CmdletBinding()]
param(
    [string]$VersionsRoot
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
if (-not $VersionsRoot) {
    $settings = Join-Path $PSScriptRoot '..\local.properties'
    if (Test-Path -LiteralPath $settings -PathType Leaf) {
        foreach ($entry in Get-Content -LiteralPath $settings -Encoding UTF8) {
            if ($entry -match '^pclVersionsRoot=(.*)$') { $VersionsRoot = $Matches[1].Trim() }
        }
    }
    if (-not $VersionsRoot) {
        throw '请在工程根目录的 local.properties 中设置 pclVersionsRoot，指向 PCL 的 versions 目录。详见 GUIDE.md。'
    }
}
$VersionsRoot = (Resolve-Path -LiteralPath $VersionsRoot).ProviderPath
$source = Join-Path $VersionsRoot '1.21.1-寸土工坊-0.10.1\saves\新的世界'
$version = Join-Path $VersionsRoot '1.21.1-寸土工坊-0.10.2'
$saves = Join-Path $version 'saves'
$target = Join-Path $saves '新的世界'
$lock = Join-Path $source 'session.lock'
if (!(Test-Path -LiteralPath (Join-Path $source 'level.dat') -PathType Leaf) -or !(Test-Path -LiteralPath $lock -PathType Leaf)) {
    throw '没有找到 0.10.1 的「新的世界」和它的锁文件。请检查存档名和版本位置。'
}
if (!(Test-Path -LiteralPath $saves -PathType Container) -or !(Test-Path -LiteralPath (Join-Path $version 'mods\mcmod-0.10.2.jar') -PathType Leaf)) {
    throw '请先安装 0.10.2 并确认它有独立的 saves 目录。'
}
if (Test-Path -LiteralPath $target) { throw '0.10.2 里已有「新的世界」。本次未复制，绝不会覆盖已有存档。' }
# Fail closed if the source is still in use or a path redirects to external content.
foreach ($path in @($source,$lock,$version,$saves)) {
    if ((Get-Item -LiteralPath $path -Force).Attributes -band [IO.FileAttributes]::ReparsePoint) {
        throw "跳过了指向其他位置的路径 $path"
    }
}
try {
    $guard = [IO.File]::Open($lock,[IO.FileMode]::Open,[IO.FileAccess]::Read,[IO.FileShare]::None)
} catch {
    throw '「新的世界」正在使用，或锁文件不可读。请在 0.10.1 里保存并退回主菜单后重试。'
}
try {
    # Keep the verified copy outside the world list until it is complete.
    $temp = Join-Path $version ('import-' + [Guid]::NewGuid().ToString('N'))
    $null = New-Item -ItemType Directory -Path $temp
    $total = 0
    $folders = New-Object 'System.Collections.Generic.Queue[string]'
    $folders.Enqueue($source)
    while ($folders.Count -gt 0) {
        $folder = $folders.Dequeue()
        foreach ($item in Get-ChildItem -LiteralPath $folder -Force) {
            if ($item.FullName -ieq $lock) {continue}
            if ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "不复制链接 $($item.FullName)" }
            $relative = $item.FullName.Substring($source.Length+1)
            $dest = Join-Path $temp $relative
            if ($item.PSIsContainer) {
                $null = [IO.Directory]::CreateDirectory($dest)
                $folders.Enqueue($item.FullName)
                continue
            }
            [IO.File]::Copy($item.FullName,$dest,$false)
            if ((Get-FileHash -LiteralPath $dest -Algorithm SHA256).Hash -ne (Get-FileHash -LiteralPath $item.FullName -Algorithm SHA256).Hash) {
                throw "校验失败，未启用新存档。请检查 $relative"
            }
            ++$total
        }
    }
    $resolvedTemp = (Resolve-Path -LiteralPath $temp).ProviderPath
    $resolvedParent = (Resolve-Path -LiteralPath $saves).ProviderPath
    $basePath = (Resolve-Path -LiteralPath $version).ProviderPath
    if ([IO.Path]::GetDirectoryName($resolvedTemp) -ine $basePath -or
        $resolvedParent -ine (Join-Path $basePath 'saves') -or
        [IO.Path]::GetFullPath($target) -ine (Join-Path $basePath 'saves\新的世界') -or
        !(Test-Path -LiteralPath (Join-Path $resolvedTemp 'level.dat') -PathType Leaf)) {
        throw '存档目录或文件异常，停止导入。'
    }
    # A same-volume rename refuses any target created since the first check.
    [IO.Directory]::Move($resolvedTemp,$target)
    Write-Host "已复制并校验 $total 个文件。0.10.1 的原存档保留在原处。"
    Write-Host '用 PCL 打开 1.21.1-寸土工坊-0.10.2，选「单人游戏 → 新的世界」即可继续。'
} finally {
    $guard.Dispose()
}
