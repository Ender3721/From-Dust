# An isolated NeoForge GameTestServer with no listener or regular world.
[CmdletBinding()]
param(
    [string]$GameDir,
    [switch]$Offline
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).ProviderPath
Push-Location -LiteralPath $root
try {
    $folder = if ($GameDir) { [IO.Path]::GetFullPath($GameDir) } else { Join-Path $root '.gradle\mcmod\server-tests' }
    $scratch = Join-Path $folder ("run-" + [Guid]::NewGuid().ToString('N'))
    $null = New-Item -ItemType Directory -Path $scratch -Force
    $log = Join-Path $folder 'check-server.log'
    $options = @('--no-configuration-cache','--console=plain','-I','tools/servertest/run.init.gradle',"-PmcmodTestRoot=$scratch")
    if ($Offline) { $options += '--offline' }
    $options += 'runServer'
    Write-Output "Testing in a dedicated scratch world. Details in $log"
    & .\gradlew.bat @options *> $log
    $result = $LASTEXITCODE
    $checks = @(Get-Content -LiteralPath $log | Where-Object { $_ -match '^DUST_SERVER PASS ' })
    $checks
    if ($result -ne 0 -or ($checks | Sort-Object -Unique | Measure-Object).Count -ne 10) {
        throw "Incomplete dedicated game test, see $log"
    }
} finally {
    Pop-Location
}
