@echo off
setlocal
title StudyFlow - Demo mode (no MySQL needed)
cd /d "%~dp0"

echo ============================================
echo   StudyFlow - DEMO mode
echo   Uses a built-in file database (H2), so no
echo   MySQL setup is needed. For the real setup,
echo   install MySQL and use run.bat instead.
echo ============================================
echo.

where java >nul 2>nul
if errorlevel 1 (
  echo [ERROR] Java was not found. Install Java 21 JDK from https://adoptium.net
  pause
  exit /b 1
)

if not defined PORT set PORT=8080
REM Optional: set JWT_SECRET in Environment Variables to stay logged in after restarts.

echo Building the app (first run downloads dependencies, please wait)...
call mvnw.cmd -q -DskipTests package
if errorlevel 1 (
  echo [ERROR] Build failed. Check Java 21 and your internet connection.
  pause
  exit /b 1
)

echo Starting StudyFlow... a Chrome window will open when it is ready.
start "" /min powershell -NoProfile -Command ^
  "for ($i=0; $i -lt 90; $i++) { try { $r = Invoke-WebRequest -UseBasicParsing http://localhost:%PORT%/actuator/health -TimeoutSec 2; if ($r.StatusCode -eq 200) { break } } catch { Start-Sleep -Seconds 2 } }; try { Start-Process chrome 'http://localhost:%PORT%' } catch { Start-Process 'http://localhost:%PORT%' }"

java -jar target\student-task-manager.jar --spring.profiles.active=local

echo.
echo StudyFlow stopped.
pause
endlocal
