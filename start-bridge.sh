#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/bridge"

if ! command -v node >/dev/null 2>&1; then
  echo "Error: Node.js 22.5+ is required (https://nodejs.org/)" >&2
  exit 1
fi

if [ ! -d "node_modules" ]; then
  echo "Installing bridge dependencies..."
  npm install
fi

echo "Starting Antigravity Mobile Bridge on LAN..."
exec npm run start:lan
