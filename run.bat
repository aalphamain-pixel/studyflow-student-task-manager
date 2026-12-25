@echo off
setlocal EnableDelayedExpansion
title StudyFlow - Student Task Manager
cd /d "%~dp0"

echo ============================================
echo   StudyFlow - Student Task Manager
echo ============================================
echo.

REM --- 1. Java check ---
where java >nul 2>nul
if errorlevel 1 (
  echo [ERROR] Java was not found on this computer.
  echo Please install Java 21 JDK from https://adoptium.net
  echo then double-click run.bat again.
  pause
  exit /b 1
)
for /f "tokens=3" %%v in ('java -version 2^>^&1 ^| findstr /i "version"') do set JAVA_VER=%%~v
echo Java found: %JAVA_VER%

REM --- 2. Database settings (MySQL) ---
REM Edit these three lines if your MySQL username/password are different,
REM or set DB_USERNAME / DB_PASSWORD in Windows Environment Variables.
if not defined DB_USERNAME set DB_USERNAME=root
if not defined DB_PASSWORD (
  set /p DB_PASSWORD=Enter your MySQL password for user "%DB_USERNAME%" (leave empty if none): 
)
REM Optional: set JWT_SECRET in Environment Variables to stay logged in after restarts.
if not defined PORT set PORT=8080

echo.
echo Database : MySQL at localhost:3306 / student_task_manager
echo Website  : http://localhost:%PORT%
echo.
echo Building the app (first run downloads dependencies, please wait)...
call mvnw.cmd -q -DskipTests package
if errorlevel 1 (
  echo.
  echo [ERROR] Build failed. Check that Java 21 is installed and you are online
  echo for the first dependency download.
  pause
  exit /b 1
)

echo Starting StudyFlow... a Chrome window will open when it is ready.
echo Keep this window open while you use the app. Press Ctrl+C to stop.
echo.

REM --- 3. Open Chrome once the health check answers ---
start "" /min powershell -NoProfile -Command ^
  "for ($i=0; $i -lt 90; $i++) { try { $r = Invoke-WebRequest -UseBasicParsing http://localhost:%PORT%/actuator/health -TimeoutSec 2; if ($r.StatusCode -eq 200) { break } } catch { Start-Sleep -Seconds 2 } }; try { Start-Process chrome 'http://localhost:%PORT%' } catch { Start-Process 'http://localhost:%PORT%' }"

java -jar target\student-task-manager.jar

echo.
echo StudyFlow stopped.
pause
endlocal
