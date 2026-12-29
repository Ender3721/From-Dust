@echo off
setlocal
pushd "%~dp0" || exit /b 1
if not exist "run\saves\FromDust-Armory" if exist "demo\FromDust-Armory.zip" (
    echo Preparing the From Dust armory...
    powershell.exe -NoLogo -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; Expand-Archive -LiteralPath 'demo\FromDust-Armory.zip' -DestinationPath 'run\saves'"
    if errorlevel 1 (
        echo Could not prepare the armory. See README.md.
        pause
        popd
        exit /b 1
    )
)
if not exist "run\saves\FromDust-Armory\level.dat" (
    echo No armory save in run\saves\FromDust-Armory. See README.md.
    pause
    popd
    exit /b 1
)
call gradlew.bat runClient -Parmory --console=plain %*
set "result=%errorlevel%"
if not "%result%"=="0" pause
popd
exit /b %result%
