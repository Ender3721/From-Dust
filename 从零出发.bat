@echo off
setlocal
pushd "%~dp0" || exit /b 1
if not exist "run\saves\FromDust-Start" if exist "demo\FromDust-Start.zip" (
    echo Preparing the From Dust trailhead...
    powershell.exe -NoLogo -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; Expand-Archive -LiteralPath 'demo\FromDust-Start.zip' -DestinationPath 'run\saves'"
    if errorlevel 1 (
        echo Could not prepare the trailhead. See README.md.
        pause
        popd
        exit /b 1
    )
)
if not exist "run\saves\FromDust-Start\level.dat" (
    echo No trailhead save in run\saves\FromDust-Start. See README.md.
    pause
    popd
    exit /b 1
)
call gradlew.bat runClient -Ptrailhead --console=plain %*
set "result=%errorlevel%"
if not "%result%"=="0" pause
popd
exit /b %result%
