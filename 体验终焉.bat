@echo off
setlocal
pushd "%~dp0" || exit /b 1
if not exist "run\saves\FromDust-Meridian" if exist "demo\FromDust-Meridian.zip" (
    echo Preparing the From Dust meridian...
    powershell.exe -NoLogo -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; Expand-Archive -LiteralPath 'demo\FromDust-Meridian.zip' -DestinationPath 'run\saves'"
    if errorlevel 1 (
        echo Could not prepare the meridian. See README.md.
        pause
        popd
        exit /b 1
    )
)
if not exist "run\saves\FromDust-Meridian\level.dat" (
    echo No meridian save in run\saves\FromDust-Meridian. See README.md.
    pause
    popd
    exit /b 1
)
call gradlew.bat runClient -Pmeridian --console=plain %*
set "result=%errorlevel%"
if not "%result%"=="0" pause
popd
exit /b %result%
