$ErrorActionPreference = "Stop"

if (-not (Get-Command node -ErrorAction SilentlyContinue)) {
  Write-Host "[ERROR] Node.js 22.5+ is required: https://nodejs.org/" -ForegroundColor Red
  return
}

$installDir = Join-Path $env:USERPROFILE ".antigravity-mobile"
$repoUrl = "https://github.com/shivamxm/antigravity-mobile.git"

if (Get-Command git -ErrorAction SilentlyContinue) {
  if (Test-Path (Join-Path $installDir ".git")) {
    Write-Host "Updating Antigravity Mobile in $installDir..."
    git -C $installDir pull --ff-only
  } else {
    if (Test-Path $installDir) { Remove-Item $installDir -Recurse -Force }
    Write-Host "Downloading Antigravity Mobile to $installDir..."
    git clone --depth 1 $repoUrl $installDir
  }
} else {
  $zipPath = Join-Path $env:TEMP "antigravity-mobile-main.zip"
  $extractDir = Join-Path $env:TEMP "antigravity-mobile-extract"
  Write-Host "Downloading Antigravity Mobile..."
  Invoke-WebRequest -Uri "https://github.com/shivamxm/antigravity-mobile/archive/refs/heads/main.zip" -OutFile $zipPath
  if (Test-Path $extractDir) { Remove-Item $extractDir -Recurse -Force }
  Expand-Archive -Path $zipPath -DestinationPath $extractDir -Force
  if (Test-Path $installDir) { Remove-Item $installDir -Recurse -Force }
  Move-Item (Join-Path $extractDir "antigravity-mobile-main") $installDir
  Remove-Item $zipPath, $extractDir -Recurse -Force -ErrorAction SilentlyContinue
}

$bridgeDir = Join-Path $installDir "bridge"
$launcher = Join-Path $installDir "start-bridge.bat"
try {
  $desktop = [Environment]::GetFolderPath("Desktop")
  if ($desktop -and (Test-Path $launcher)) {
    $ws = New-Object -ComObject WScript.Shell
    $sc = $ws.CreateShortcut((Join-Path $desktop "Antigravity Mobile Bridge.lnk"))
    $sc.TargetPath = $launcher
    $sc.WorkingDirectory = $installDir
    $sc.Save()
    Write-Host "Created Desktop shortcut: Antigravity Mobile Bridge" -ForegroundColor Cyan
  }
} catch {}

Set-Location $bridgeDir
if (-not (Test-Path "node_modules")) {
  Write-Host "Installing bridge dependencies..."
  npm install --omit=dev
}

Write-Host ""
Write-Host "Starting Antigravity Mobile Bridge on LAN..." -ForegroundColor Green
npm run start:lan
