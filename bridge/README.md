# Antigravity Remote (Bridge)

Local Node.js bridge that exposes a running **Antigravity IDE** Language Server over your LAN (`http`/`SSE`/`WebSocket`) so you can monitor, control, and talk to your agents from the [Antigravity Android](https://github.com/your-org/antigravity-android) app.

> **Status:** `v0.1.0-beta` — Built and tested on Windows 11 + Android. macOS and Linux support is experimental.

## How It Works

Instead of screen-streaming or mouse automation, `antigravity-remote` attaches directly to Antigravity's local Language Server (`hub_*.json` / `ls_*.json`) and reads/streams structured state:

- **Conversations & Live Streaming:** Reads `conversation_summaries.db`, `conversations/*.db`, and `transcript.jsonl`, and streams live updates over Server-Sent Events (`/tasks/:id/events`).
- **Two-Way Actions:** Start chats, send replies/images, queue follow-ups, abort turns, revert steps, approve/deny tool permissions, and answer agent questions.
- **Projects & Pin Sync:** Lists/creates workspace projects and syncs pinned conversations two-way with `UpdateConversationAnnotations` and `annotations/*.pbtxt` (including offline pin/unpin).
- **Voice Mode & Audio:** Proxies `/voice/ws` for real-time duplex voice calls and audio transcription.
- **Interactive Terminals:** Spawns and streams interactive shell sessions (your home directory or inferred project directory).
- **LAN Discovery:** Responds to UDP `AGY_DISCOVER` broadcasts and prints a QR pairing code on startup.

## Prerequisites

- **Node.js 22.5+** (uses built-in `node:sqlite` via `--experimental-sqlite`)
- **Antigravity IDE** installed on the host machine

## Quick Start

```bash
npm install
npm run start:lan
```

1. Scan the terminal QR code (or tap **Find on Wi-Fi** in the Android app) to pair.
2. Your bearer token is stored locally in `.agy-remote-token` (gitignored).

### Optional: Headless Mode (When IDE Is Closed)

If Antigravity IDE is closed, the bridge can spawn a standalone `--headless` Language Server on demand. Run a one-time login first:

```bash
npm run login
```

> **Note:** Closing Antigravity IDE while an agent is mid-turn terminates that IDE Language Server process. Persisted conversation history is preserved on disk so you can resume with a follow-up message, but in-flight tool execution does not migrate across processes.

## Scripts

- `npm start` — Start bridge bound to localhost (`127.0.0.1:8787`)
- `npm run start:lan` — Start bridge on all LAN interfaces (`0.0.0.0:8787`) with QR code
- `npm run login` — One-time headless Language Server authentication
- `npm test` — Run the Node test suite (`node --experimental-sqlite --test "test/**/*.test.js"`)

## Security Notes

- Designed for **trusted local networks (LAN)** or private overlays like **Tailscale**.
- All API routes (except `/health` and pairing metadata) require the generated bearer token.
- Do not expose port `8787` directly to the public internet without a TLS-terminating reverse proxy or VPN.

## License

[MIT](LICENSE)
