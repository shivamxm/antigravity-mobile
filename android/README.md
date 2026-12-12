# Antigravity Android

Native Kotlin + Jetpack Compose Android client for [antigravity-remote](https://github.com/your-org/antigravity-remote), bringing Antigravity PC's conversations, projects, terminals, and live Voice Mode to your phone over LAN.

> **Status:** `v0.1.0-beta` — Designed to pair with the `antigravity-remote` Node.js bridge.

## Features

- **Conversations & Live SSE:** Real-time streaming transcripts, thinking blocks, tool call activity, diff previews, artifacts, permission prompts, and step revert.
- **Projects & Search:** PC-style `No Project` selector, project creation, collapsible `PROJECTS` list with pagination, full-text search, and two-way pinned conversation sync.
- **Voice Input & Voice Mode:** Push-to-talk dictation plus duplex Voice Mode with live captions, speakerphone/earpiece routing, and mic mute.
- **Interactive Terminals:** Launch and interact with PC shell sessions, or jump straight into a conversation's project directory from its `⋮` menu.
- **Mobile Persistence:** Stale-while-revalidate transcript cache for instant opening, plus automatic restoration of your last open project/conversation and unsent drafts (text + image attachments) across app reloads.
- **LAN Pairing:** One-tap UDP auto-discovery (`Find on Wi-Fi`) or `agy://pair` URL/QR pairing.

## Requirements

- Android 7.0+ (`minSdk 24`)
- JDK 17 & Android SDK (`compileSdk 37`)
- Running `antigravity-remote` bridge on your PC (`npm run start:lan`)

## Build & Install

```bash
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Security Note

The app sets `android:usesCleartextTraffic="true"` in `AndroidManifest.xml` intentionally so it can connect to your PC bridge over local LAN HTTP (`http://192.168.x.x:8787`). For remote access outside your home/office Wi-Fi, use a private encrypted tunnel such as Tailscale.

## License

[MIT](LICENSE)
