@echo off
setlocal
pushd "%~dp0" || exit /b 1
if not exist "run\saves\FromDust-Factory" if exist "demo\FromDust-Factory.zip" (
    echo Preparing the From Dust showcase...
    powershell.exe -NoLogo -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; Expand-Archive -LiteralPath 'demo\FromDust-Factory.zip' -DestinationPath 'run\saves'"
    if errorlevel 1 (
        echo Could not prepare the showcase. See README.md.
        pause
        popd
        exit /b 1
    )
)
if not exist "run\saves\FromDust-Factory\level.dat" (
    echo No showcase save in run\saves\FromDust-Factory. See README.md.
    pause
    popd
    exit /b 1
)
call gradlew.bat runClient -Pshowcase --console=plain %*
set "result=%errorlevel%"
if not "%result%"=="0" pause
popd
exit /b %result%
