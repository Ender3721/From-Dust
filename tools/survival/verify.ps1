# Run an isolated survival test and require the game-side completion marker.
# A graceful exit from Minecraft can otherwise return zero even after a failed assertion.
[CmdletBinding()]
param(
    [string] $GameDir,
    [Alias('OverflowOnly')][switch] $ProductionOnly,
    [switch] $Offline
)
$ErrorActionPreference = 'Stop'
$project = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
Push-Location -LiteralPath $project
try {
    $mode = if ($ProductionOnly) { 'production' } else { 'active' }
    $folder = if ($GameDir) { [IO.Path]::GetFullPath($GameDir) } else { Join-Path $project '.gradle\mcmod\survival' }
    New-Item -ItemType Directory -Path $folder -Force | Out-Null
    $log = Join-Path $folder ("result-" + $mode + '.log')
    $gradleArgs = @('--no-configuration-cache', '--console=plain', '-I', 'tools/survival/run.init.gradle')
    if ($GameDir) { $gradleArgs += "-PmcmodTestRoot=$folder" }
    if ($ProductionOnly) { $gradleArgs += '-PproductionOnly' }
    if ($Offline) { $gradleArgs += '--offline' }
    $gradleArgs += 'runClient'
    Write-Output "Running the $mode route. Client output goes to $log"
    & .\gradlew.bat @gradleArgs *> $log
    $result = $LASTEXITCODE
    $report = @(Get-Content -LiteralPath $log | Where-Object { $_ -match '^DUST_SURVIVAL ' })
    $report | Where-Object { $_ -match ' (ARM|COMPASS) stage | (PASS|FAIL) ' }
    if ($result -ne 0 -or $report.Count -eq 0 -or $report[-1] -notmatch '^DUST_SURVIVAL \d+t PASS ') {
        throw "Incomplete survival check. See $log"
    }
    $report | Set-Content -LiteralPath (Join-Path $folder ("result-" + $mode + '.txt')) -Encoding UTF8
} finally {
    Pop-Location
}
