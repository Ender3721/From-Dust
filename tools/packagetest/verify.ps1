# Load a built mod as a real JAR. Each invocation has a new scratch profile and map copies.
[CmdletBinding()]
param(
    [string]$GameDir,
    [string]$CheckCopyOf,
    [ValidateSet('meridian','armory','outpost','trailhead')]
    [string[]]$Cases = @('meridian','armory','outpost','trailhead'),
    [switch]$Offline
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).ProviderPath
Push-Location -LiteralPath $root
try {
    $folder = if ($GameDir) { [IO.Path]::GetFullPath($GameDir) } else { Join-Path $root '.gradle\mcmod\package-tests' }
    $scratch = Join-Path $folder ("packaged-probe-" + [Guid]::NewGuid().ToString('N'))
    $version = (Get-Content -LiteralPath "gradle.properties" | Where-Object { $_ -match '^mod_version=' }) -replace '^mod_version=',''
    $jar = (Resolve-Path -LiteralPath "build\libs\mcmod-$version.jar").ProviderPath
    foreach ($sub in @('mods','config','saves')) {
        $null = New-Item -ItemType Directory -Path (Join-Path $scratch $sub) -Force
    }
    $hash = (Get-FileHash -LiteralPath $jar).Hash
    Copy-Item -LiteralPath $jar -Destination (Join-Path $scratch 'mods')
    Set-Content -LiteralPath (Join-Path $scratch '.mcmod-test') -Value $hash -Encoding ASCII
    Set-Content -LiteralPath (Join-Path $scratch 'config\fml.toml') -Value 'earlyWindowControl = false' -Encoding ASCII
    Set-Content -LiteralPath (Join-Path $scratch 'options.txt') -Encoding ASCII -Value @(
        'lang:zh_cn', 'soundCategory_master:0.0', 'pauseOnLostFocus:false', 'renderDistance:5',
        'simulationDistance:5', 'maxFps:38', 'enableVsync:false', 'guiScale:3', 'fullscreen:false',
        'tutorialStep:none', 'bobView:false', 'onboardAccessibility:false'
    )
    $maps = @{meridian='Meridian';armory='Armory';outpost='Outpost';trailhead='Start'}
    $stages = @{meridian=8;armory=6;outpost=5;trailhead=0}
    Write-Output "Testing $hash in $scratch"
    $checksToRun=$Cases
    if ($CheckCopyOf) {
        $world=(Resolve-Path -LiteralPath $CheckCopyOf).ProviderPath
        if (!(Test-Path -LiteralPath (Join-Path $world 'level.dat')) -or
            (Get-Item -LiteralPath $world -Force).Attributes -band [IO.FileAttributes]::ReparsePoint -or
            $scratch.StartsWith($world+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)) {
            throw "Expected an existing independent save folder."
        }
        $destination=Join-Path $scratch 'saves\MigrationCheck'
        $lock=Join-Path $world 'session.lock'
        $guard=[IO.File]::Open($lock,[IO.FileMode]::Open,[IO.FileAccess]::Read,[IO.FileShare]::None)
        try {
            $queue=New-Object 'System.Collections.Generic.Queue[string]'
            $queue.Enqueue($world)
            while($queue.Count -gt 0) {
                $source=$queue.Dequeue()
                $part=$source.Substring($world.Length).TrimStart('\','/')
                $dest=Join-Path $destination $part
                $null=[IO.Directory]::CreateDirectory($dest)
                foreach($file in Get-ChildItem -LiteralPath $source -Force) {
                    if ($file.Attributes -band [IO.FileAttributes]::ReparsePoint) {throw 'Refusing link'}
                    if ($file.FullName -eq $lock) {continue}
                    if ($file.PSIsContainer) {$queue.Enqueue($file.FullName);continue}
                    [IO.File]::Copy($file.FullName,(Join-Path $dest $file.Name),$false)
                }
            }
            Copy-Item -LiteralPath (Join-Path $world 'level.dat') -Destination (Join-Path $scratch 'before.dat')
        } finally { $guard.Dispose() }
        $checksToRun=@('migrationProbe')
        $stages['migrationprobe']=-1
    }
    foreach ($name in ($checksToRun | Select-Object -Unique)) {
        $phase = $name.ToLowerInvariant()
        if ($CheckCopyOf) {
            $map='MigrationCheck'
            $phase='migrationProbe'
        } else {
            $map = "FromDust-" + $maps[$phase]
            Expand-Archive -LiteralPath "demo\$map.zip" -DestinationPath (Join-Path $scratch 'saves')
        }
        $log = Join-Path $scratch ("check-" + $phase + '.log')
        $options = @('--no-configuration-cache','--console=plain','-I','tools/packagetest/run.init.gradle',
            "-PmcmodTestRoot=$scratch",'-Pmod_id=dust_verifier','-Pmod_name=DustVerifier',"-P$phase")
        if ($Offline) { $options += '--offline' }
        $options += 'runClient'
        & .\gradlew.bat @options *> $log
        $result = $LASTEXITCODE
        $checks = @(Get-Content -LiteralPath $log | Where-Object { $_ -match '^PACKAGED ' })
        $expected = "PACKAGED PASS mode " + $stages[$phase]
        if ($result -ne 0 -or $checks.Count -eq 0 -or $checks[-1] -ne $expected) {
            $checks | Select-Object -Last 5
            throw "Incomplete packaged test, see $log"
        }
        Write-Output "$map $expected"
    }
    if ($hash -ne (Get-FileHash -LiteralPath $jar).Hash -or
        $hash -ne (Get-FileHash -LiteralPath (Join-Path $scratch "mods\mcmod-$version.jar")).Hash) {
        throw "The packaged JAR changed during the test"
    }
} finally {
    Pop-Location
}
