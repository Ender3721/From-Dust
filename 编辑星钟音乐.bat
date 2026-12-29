@echo off
setlocal
pushd "%~dp0" || exit /b 1
set PYTHONUTF8=1
set PYTHONDONTWRITEBYTECODE=1
python -B tools\music_env.py
if errorlevel 1 goto failed
python -B tools\star_music.py %*
if errorlevel 1 goto failed
popd
exit /b 0
:failed
echo Music editor failed to start. Please check Python and the error above.
popd
pause
exit /b 1
