@echo off
setlocal
pushd "%~dp0" || exit /b 1
powershell.exe -NoLogo -NoProfile -NonInteractive -File ".\tools\Copy-Progress.ps1"
set "result=%errorlevel%"
popd
pause
exit /b %result%
