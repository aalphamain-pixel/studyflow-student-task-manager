@echo off
setlocal
title Stop StudyFlow
if not defined PORT set PORT=8080

echo Looking for StudyFlow on port %PORT% ...
set FOUND=
for /f "tokens=5" %%p in ('netstat -ano ^| findstr ":%PORT%" ^| findstr LISTENING') do (
  echo Stopping process %%p ...
  taskkill /PID %%p /F >nul 2>nul
  set FOUND=1
)
if defined FOUND (
  echo StudyFlow stopped.
) else (
  echo Nothing is listening on port %PORT%. StudyFlow is probably not running.
)
pause
endlocal
