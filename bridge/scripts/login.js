import { spawn } from "node:child_process";
import { randomBytes } from "node:crypto";
import { loadConfig } from "../src/config.js";
import { findHub } from "../src/discovery.js";
import { buildHeadlessArgs, findFreePort } from "../src/headless.js";

const config = loadConfig();

const activeIde = await findHub({ daemonDir: config.daemonDir });
if (activeIde) {
  console.error(
    `Antigravity is already running (pid ${activeIde.pid}). Close Antigravity first before running headless login so only one server accesses the store.`
  );
  process.exit(1);
}

const httpPort = await findFreePort();
const httpsPort = await findFreePort();
const csrfToken = randomBytes(16).toString("hex");
const args = buildHeadlessArgs(config, { httpPort, httpsPort, csrfToken });

console.log("Starting headless Antigravity language server for one-time OAuth login...");
const child = spawn(config.exePath, args, {
  stdio: "inherit",
});

let done = false;
const timer = setInterval(async () => {
  if (done) return;
  try {
    const res = await fetch(
      `http://127.0.0.1:${httpPort}/exa.language_server_pb.LanguageServerService/GetAuthStatus`,
      {
        method: "POST",
        headers: {
          "content-type": "application/json",
          "x-codeium-csrf-token": csrfToken,
        },
        body: "{}",
      }
    );
    if (!res.ok) return;
    const data = await res.json();
    if (data?.authResult?.hasValidAuth) {
      done = true;
      clearInterval(timer);
      console.log("\nHeadless login succeeded! You can now run 'npm start' without Antigravity IDE open.");
      child.kill();
      process.exit(0);
    }
  } catch {}
}, 1000);

child.on("exit", (code) => {
  clearInterval(timer);
  if (!done) process.exit(code ?? 1);
});
