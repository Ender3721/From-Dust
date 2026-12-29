@echo off
setlocal
pushd "%~dp0" || exit /b 1
call gradlew.bat build --console=plain %*
set "result=%errorlevel%"
if not "%result%"=="0" goto done
echo.
echo Output folder: "%CD%\build\libs"
dir /b "build\libs\*.jar"
:done
pause
popd
exit /b %result%
