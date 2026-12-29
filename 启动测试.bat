@echo off
setlocal
pushd "%~dp0" || exit /b 1
call gradlew.bat runClient --console=plain %*
set "result=%errorlevel%"
if not "%result%"=="0" pause
popd
exit /b %result%
