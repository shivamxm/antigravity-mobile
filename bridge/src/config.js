import { homedir, networkInterfaces } from "node:os";
import { join } from "node:path";
import { readFileSync, writeFileSync } from "node:fs";
import { randomBytes } from "node:crypto";
import { fileURLToPath } from "node:url";

const projectRoot = fileURLToPath(new URL("..", import.meta.url));

function readOrCreateToken(file) {
  try {
    const existing = readFileSync(file, "utf8").trim();
    if (existing) return existing;
  } catch {}
  const token = randomBytes(24).toString("hex");
  try {
    writeFileSync(file, token, { mode: 0o600 });
  } catch {}
  return token;
}

function defaultExePath(env) {
  if (env.AGY_LS_EXE) return env.AGY_LS_EXE;
  if (process.platform === "darwin") {
    return "/Applications/Antigravity.app/Contents/Resources/bin/language_server";
  }
  if (process.platform === "linux") {
    return "/usr/share/antigravity/resources/bin/language_server";
  }
  return join(
    env.LOCALAPPDATA || "",
    "Programs",
    "antigravity",
    "resources",
    "bin",
    "language_server.exe"
  );
}

const VIRTUAL_IFACE_RE =
  /^(utun|tun|tap|wg|warp|cloudflare|vethernet|docker|br-|wsl|lo|vbox|vmware)/i;

function ifacePriority(name, address) {
  if (/^(wi-?fi|wlan|airport)/i.test(name)) return 0;
  if (/^(ethernet|eth\d|en\d)/i.test(name)) return 1;
  if (address.startsWith("100.")) return 3;
  if (VIRTUAL_IFACE_RE.test(name)) return 8;
  return 2;
}

export function lanUrls(port, ifaces = networkInterfaces()) {
  const ranked = [];
  for (const [name, entries] of Object.entries(ifaces)) {
    for (const entry of entries || []) {
      if (entry.family !== "IPv4" || entry.internal) continue;
      if (entry.address.startsWith("169.254.")) continue;
      ranked.push({
        url: `http://${entry.address}:${port}`,
        priority: ifacePriority(name, entry.address),
        virtual: VIRTUAL_IFACE_RE.test(name),
      });
    }
  }
  const preferred = ranked.filter((item) => !item.virtual);
  const pool = preferred.length ? preferred : ranked;
  pool.sort((a, b) => a.priority - b.priority);
  return pool.map((item) => item.url);
}

export function loadConfig(env = process.env, argv = process.argv) {
  const geminiHome = env.AGY_GEMINI_HOME || join(homedir(), ".gemini");
  const appDataName = env.AGY_APP_DATA_DIR || "antigravity";
  const appDir = join(geminiHome, appDataName);
  const tokenFile = env.AGY_REMOTE_TOKEN_FILE || join(projectRoot, ".agy-remote-token");
  const exePath = defaultExePath(env);
  const lan = argv.includes("--lan") || env.AGY_REMOTE_LAN === "1";

  return {
    projectRoot,
    host: env.AGY_REMOTE_HOST || (lan ? "0.0.0.0" : "127.0.0.1"),
    port: Number(env.AGY_REMOTE_PORT || 8787),
    lan,
    token: env.AGY_REMOTE_TOKEN || readOrCreateToken(tokenFile),
    geminiHome,
    appDataName,
    appDir,
    daemonDir: join(appDir, "daemon"),
    summariesDb: join(appDir, "conversation_summaries.db"),
    conversationsDir: join(appDir, "conversations"),
    brainDir: join(appDir, "brain"),
    projectsDir: env.AGY_PROJECTS_DIR || join(homedir(), "Projects"),
    workflowsDir: join(appDir, "global_workflows"),
    exePath,
    headlessEnabled: env.AGY_HEADLESS !== "0",
  };
}
