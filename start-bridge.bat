@echo off
setlocal
cd /d "%~dp0bridge"

where node >nul 2>nul
if errorlevel 1 (
  echo [ERROR] Node.js 22.5+ is required.
  echo Download it from: https://nodejs.org/
  pause
  exit /b 1
)

if not exist "node_modules" (
  echo Installing bridge dependencies...
  call npm install
  if errorlevel 1 (
    echo [ERROR] npm install failed.
    pause
    exit /b 1
  )
)

echo Starting Antigravity Mobile Bridge on LAN...
echo Scan the QR code below with the Android app, or tap "Find on Wi-Fi".
echo.
call npm run start:lan
pause
