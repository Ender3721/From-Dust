@echo off
setlocal
pushd "%~dp0" || exit /b 1
if not exist "run\saves\FromDust-Outpost" if exist "demo\FromDust-Outpost.zip" (
    echo Preparing the From Dust outpost...
    powershell.exe -NoLogo -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; Expand-Archive -LiteralPath 'demo\FromDust-Outpost.zip' -DestinationPath 'run\saves'"
    if errorlevel 1 (
        echo Could not prepare the outpost. See README.md.
        pause
        popd
        exit /b 1
    )
)
if not exist "run\saves\FromDust-Outpost\level.dat" (
    echo No outpost save in run\saves\FromDust-Outpost. See README.md.
    pause
    popd
    exit /b 1
)
call gradlew.bat runClient -Poutpost --console=plain %*
set "result=%errorlevel%"
if not "%result%"=="0" pause
popd
exit /b %result%
