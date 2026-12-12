import { spawn } from "node:child_process";
import { randomBytes } from "node:crypto";
import { createServer } from "node:net";
import { findHub, isPortListening } from "./discovery.js";

export function findFreePort(host = "127.0.0.1") {
  return new Promise((resolve, reject) => {
    const srv = createServer();
    srv.unref();
    srv.on("error", reject);
    srv.listen(0, host, () => {
      const { port } = srv.address();
      srv.close((err) => (err ? reject(err) : resolve(port)));
    });
  });
}

export function buildHeadlessArgs(
  config,
  { httpPort, httpsPort, csrfToken, persistent = true }
) {
  const args = [
    "--standalone",
    "--headless",
    "--override_ide_name",
    "antigravity",
    "--subclient_type",
    "hub",
    "--override_ide_version",
    "2.34.0",
    "--override_user_agent_name",
    "antigravity",
    "--http_server_port",
    String(httpPort),
    "--https_server_port",
    String(httpsPort),
    "--csrf_token",
    csrfToken,
    "--gemini_dir",
    config.geminiHome,
    "--app_data_dir",
    config.appDataName || "antigravity",
    "--api_server_url",
    "https://generativelanguage.googleapis.com",
    "--cloud_code_endpoint",
    "https://daily-cloudcode-pa.googleapis.com",
  ];
  if (persistent) args.push("--persistent_mode");
  return args;
}

async function checkAuthValid(address, token, fetchFn = fetch) {
  try {
    const res = await fetchFn(
      `${address}/exa.language_server_pb.LanguageServerService/GetAuthStatus`,
      {
        method: "POST",
        headers: {
          "content-type": "application/json",
          "x-codeium-csrf-token": token,
        },
        body: "{}",
      }
    );
    if (!res.ok) return false;
    const data = await res.json();
    return Boolean(data?.authResult?.hasValidAuth);
  } catch {
    return false;
  }
}

export function createHeadlessManager(
  config,
  {
    spawnFn = spawn,
    findPort = findFreePort,
    isPortOpen = isPortListening,
    findLiveHub = findHub,
    fetchFn = fetch,
    timeoutMs = 15000,
  } = {}
) {
  let child = null;
  let childHub = null;
  let pendingStart = null;

  function stop() {
    if (child && child.exitCode === null) {
      try {
        child.kill();
      } catch {}
    }
    child = null;
    childHub = null;
  }

  async function current() {
    const live = await findLiveHub({ daemonDir: config.daemonDir });
    if (live) return live;
    if (child && child.exitCode === null && childHub) {
      if (await isPortOpen(childHub.httpPort)) return childHub;
    }
    return null;
  }

  async function spawnOnce() {
    const existing = await current();
    if (existing) return existing;

    const httpPort = await findPort();
    const httpsPort = await findPort();
    const csrfToken = randomBytes(16).toString("hex");
    const args = buildHeadlessArgs(config, { httpPort, httpsPort, csrfToken });

    const proc = spawnFn(config.exePath, args, {
      stdio: ["ignore", "pipe", "pipe"],
      windowsHide: true,
    });
    child = proc;

    let authPromptSeen = false;
    let logs = "";
    const onData = (chunk) => {
      const text = chunk.toString("utf8");
      logs = (logs + text).slice(-4000);
      if (
        text.includes("Enter the authorization code") ||
        text.includes("awaiting_code")
      ) {
        authPromptSeen = true;
      }
    };
    proc.stdout?.on("data", onData);
    proc.stderr?.on("data", onData);
    proc.on("exit", () => {
      if (child === proc) {
        child = null;
        childHub = null;
      }
    });

    const address = `http://127.0.0.1:${httpPort}`;
    const deadline = Date.now() + timeoutMs;

    while (Date.now() < deadline) {
      if (authPromptSeen) {
        stop();
        throw Object.assign(
          new Error(
            "Headless auth required. Run 'npm run login' once in a terminal, or open Antigravity IDE."
          ),
          { statusCode: 503, code: "HEADLESS_AUTH_REQUIRED" }
        );
      }
      if (proc.exitCode !== null) {
        stop();
        throw new Error(
          `headless language_server exited (${proc.exitCode}): ${logs.trim().slice(-300)}`
        );
      }
      if (await isPortOpen(httpPort)) {
        const authed = await checkAuthValid(address, csrfToken, fetchFn);
        if (!authed) {
          stop();
          throw Object.assign(
            new Error(
              "Headless auth required. Run 'npm run login' once in a terminal, or open Antigravity IDE."
            ),
            { statusCode: 503, code: "HEADLESS_AUTH_REQUIRED" }
          );
        }
        childHub = {
          pid: proc.pid,
          httpPort,
          httpsPort,
          version: "2.34.0",
          token: csrfToken,
          address,
          headless: true,
        };
        return childHub;
      }
      await new Promise((r) => setTimeout(r, 250));
    }

    stop();
    throw new Error("timed out waiting for headless language_server");
  }

  async function getOrStart() {
    const existing = await current();
    if (existing) return existing;
    if (!config.headlessEnabled) return null;
    if (!pendingStart) {
      pendingStart = spawnOnce().finally(() => {
        pendingStart = null;
      });
    }
    return pendingStart;
  }

  return { current, getOrStart, stop };
}
