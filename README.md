# Antigravity Mobile

Native Android app (Kotlin + Jetpack Compose) and lightweight Node.js LAN bridge for **Antigravity IDE**.

Most remote wrappers for Antigravity just mirror the Electron window over Chrome DevTools Protocol (CDP) or wrap a web page. This talks directly to Antigravity's local **Language Server** (`LanguageServerService` + `/voice/ws`) and reads/writes its on-disk state — so you get a real native Android UI, low-latency SSE streaming, and **live two-way Voice Mode** from your phone.

> **Status:** `v0.1.0-beta` (tested on Windows 11 + Android)

---

## What Makes It Different

- **Live Duplex Voice Mode (`/voice/ws`):** Real-time two-way voice calls with Antigravity using native Android `AudioRecord` / `AudioTrack` and protobuf framing — with live captions, speakerphone/earpiece switching, and selectable voices (`Fola`, `Arlo`, etc.), plus push-to-talk dictation.
- **No CDP, No WebView, No Screen Streaming:** Communicates directly with the Language Server over gRPC-over-HTTP and Server-Sent Events (SSE), alongside local SQLite (`conversation_summaries.db`), JSONL transcripts, and `annotations/*.pbtxt`.
- **Full Conversation Control:** Stream thinking blocks, tool calls, diffs, and artifacts; queue follow-ups; abort runs; approve tool permissions; or revert steps with a file rollback preview.
- **Project-Aware PC Terminals:** Open shells on your PC in your home folder, or tap **Open Terminal** from any chat's menu to drop straight into that conversation's project directory.
- **Two-Way Pins & Workspaces:** Switch/create projects (`No Project`), search history, and sync pinned chats with Antigravity PC (works even when the IDE is closed).
- **Doesn't Lose Your Work:** Caches recent chats locally for instant open while SSE catches up, restores your last open chat/project after swiping the app from Recents, and saves unsent drafts + image attachments.

---

## Setup

### 1. Install the Android App
Download `antigravity-mobile-v0.1.0-beta.apk` from **[Releases](../../releases)** and install it on your phone.

### 2. Run the PC Bridge (1-Line Command)
Requires [Node.js 22.5+](https://nodejs.org/) and **Antigravity IDE** open on your PC.

- **Windows (PowerShell):**
  ```powershell
  irm https://raw.githubusercontent.com/shivamxm/antigravity-mobile/main/install.ps1 | iex
  ```
- **macOS / Linux:**
  ```bash
  curl -fsSL https://raw.githubusercontent.com/shivamxm/antigravity-mobile/main/install.sh | bash
  ```

*(After first setup, a Desktop shortcut **Antigravity Mobile Bridge** is created on Windows — just double-click it next time, or run `./start-bridge.sh` on macOS/Linux.)*

### 3. Connect
Keep your phone and PC on the same Wi-Fi (or Tailscale), open **Antigravity Mobile**, and tap **Find on Wi-Fi** (or scan the QR code).

### Optional: Headless Mode (IDE Closed)
To keep using chats when Antigravity IDE is closed, run a one-time headless login first:
```bash
cd bridge
npm run login
```

---

## Repo Layout

```text
├── bridge/             # Node.js bridge (HTTP, SSE, /voice/ws, UDP discovery)
├── android/            # Kotlin + Jetpack Compose Android client
├── start-bridge.bat    # Windows launcher
├── start-bridge.sh     # macOS / Linux launcher
└── LICENSE             # MIT
```

## Build & Test

```bash
# Bridge tests
cd bridge && npm install && npm test

# Android unit tests + debug APK
cd android && ./gradlew testDebugUnitTest assembleDebug
```

## Security

Built for **local Wi-Fi (LAN)** or private tunnels like **Tailscale**. Bearer tokens are stored locally in `bridge/.agy-remote-token`. The Android manifest enables `usesCleartextTraffic="true"` for local LAN HTTP (`http://192.168.x.x:8787`) — don't expose port `8787` directly to the public internet.

## License

[MIT](LICENSE)
