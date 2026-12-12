#!/usr/bin/env bash
set -euo pipefail

if ! command -v node >/dev/null 2>&1; then
  echo "Error: Node.js 22.5+ is required (https://nodejs.org/)" >&2
  exit 1
fi

INSTALL_DIR="$HOME/.antigravity-mobile"
REPO_URL="https://github.com/shivamxm/antigravity-mobile.git"

if command -v git >/dev/null 2>&1; then
  if [ -d "$INSTALL_DIR/.git" ]; then
    echo "Updating Antigravity Mobile in $INSTALL_DIR..."
    git -C "$INSTALL_DIR" pull --ff-only
  else
    rm -rf "$INSTALL_DIR"
    echo "Downloading Antigravity Mobile to $INSTALL_DIR..."
    git clone --depth 1 "$REPO_URL" "$INSTALL_DIR"
  fi
else
  TMP_ZIP="$(mktemp -t agy-mobile.XXXXXX.zip)"
  TMP_DIR="$(mktemp -d -t agy-mobile-extract.XXXXXX)"
  curl -fsSL "https://github.com/shivamxm/antigravity-mobile/archive/refs/heads/main.zip" -o "$TMP_ZIP"
  unzip -q "$TMP_ZIP" -d "$TMP_DIR"
  rm -rf "$INSTALL_DIR"
  mv "$TMP_DIR/antigravity-mobile-main" "$INSTALL_DIR"
  rm -rf "$TMP_ZIP" "$TMP_DIR"
fi

cd "$INSTALL_DIR/bridge"
if [ ! -d "node_modules" ]; then
  echo "Installing bridge dependencies..."
  npm install --omit=dev
fi

echo ""
echo "Starting Antigravity Mobile Bridge on LAN..."
exec npm run start:lan
