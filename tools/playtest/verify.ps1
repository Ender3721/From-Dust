# Opt-in client checks. Each scenario runs in a separate scratch world.
[CmdletBinding()]
param(
    [ValidateSet('score','trialcraft','waves','outcome','benefits','loot','creative','export','finalgear','collision','layout','meridian','finale','trial','ledger','reforge','strike','survey','portal','domain','supplies','snow','light','lord','tuning','learn','drain','powers','wings','foods','night','personal','bench','packs','gear','earth','materials','slices','modes','blink','pursuit','wild','arena','factory','route')]
    [string[]]$Cases = @('bench','packs'),
    [string]$GameDir,
    [switch]$Offline
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).ProviderPath
Push-Location -LiteralPath $root
try {
    $dir = if ($GameDir) { [IO.Path]::GetFullPath($GameDir) } else { Join-Path $root '.gradle\mcmod\playtest' }
    $null = New-Item -ItemType Directory -Path $dir -Force
    foreach ($case in $Cases) {
        $phase = $case.ToLowerInvariant()
        $log = Join-Path $dir ("check-" + $phase + '.log')
        $gradleArgs = @('--no-configuration-cache', '--console=plain', '-I', 'tools/playtest/run.init.gradle', "-PtestPhase=$phase")
        if ($GameDir) { $gradleArgs += "-PmcmodTestRoot=$dir" }
        if ($Offline) { $gradleArgs += '--offline' }
        $gradleArgs += 'runClient'
        Write-Output "Testing $phase in a disposable world. Details in $log"
        $savedDriver = $env:ALSOFT_DRIVERS
        try {
            if ($phase -eq 'score') { $env:ALSOFT_DRIVERS = 'null' }
            & .\gradlew.bat @gradleArgs *> $log
            $result = $LASTEXITCODE
        } finally {
            $env:ALSOFT_DRIVERS = $savedDriver
        }
        $checks = @(Get-Content -LiteralPath $log | Where-Object { $_ -match '^DUST_CHECK ' })
        if ($result -ne 0 -or $checks.Count -eq 0 -or $checks[-1] -ne "DUST_CHECK PASS $phase") {
            $checks | Select-Object -Last 5
            throw "Incomplete test. See $log"
        }
        $checks[-1]
    }
} finally {
    Pop-Location
}
