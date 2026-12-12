import test from "node:test";
import assert from "node:assert/strict";
import { EventEmitter } from "node:events";
import { createHeadlessManager, buildHeadlessArgs } from "../src/headless.js";

function fakeConfig() {
  return {
    geminiHome: "/tmp/gemini",
    appDataName: "antigravity",
    daemonDir: "/tmp/gemini/antigravity/daemon",
    exePath: "/bin/language_server",
    headlessEnabled: true,
  };
}

test("buildHeadlessArgs includes standalone, headless, persistent_mode, and ports", () => {
  const args = buildHeadlessArgs(fakeConfig(), {
    httpPort: 51001,
    httpsPort: 51002,
    csrfToken: "tok123",
  });
  assert.ok(args.includes("--standalone"));
  assert.ok(args.includes("--headless"));
  assert.ok(args.includes("--persistent_mode"));
  assert.ok(args.includes("51001"));
  assert.ok(args.includes("tok123"));
});

test("createHeadlessManager prefers existing live hub without spawning", async () => {
  let spawned = false;
  const mgr = createHeadlessManager(fakeConfig(), {
    findLiveHub: async () => ({ pid: 99, httpPort: 59460, address: "http://127.0.0.1:59460", token: "live" }),
    spawnFn: () => {
      spawned = true;
      return new EventEmitter();
    },
  });
  const hub = await mgr.getOrStart();
  assert.equal(hub.pid, 99);
  assert.equal(spawned, false);
});

test("createHeadlessManager throws HEADLESS_AUTH_REQUIRED when login prompt appears", async () => {
  const proc = new EventEmitter();
  proc.pid = 777;
  proc.exitCode = null;
  proc.stdout = new EventEmitter();
  proc.stderr = new EventEmitter();
  proc.kill = () => {
    proc.exitCode = 0;
  };

  const mgr = createHeadlessManager(fakeConfig(), {
    findLiveHub: async () => null,
    findPort: async () => 51010,
    isPortOpen: async () => false,
    spawnFn: () => {
      setTimeout(() => {
        proc.stdout.emit("data", Buffer.from("Enter the authorization code:\n"));
      }, 20);
      return proc;
    },
  });

  await assert.rejects(
    () => mgr.getOrStart(),
    (err) => err.statusCode === 503 && err.code === "HEADLESS_AUTH_REQUIRED"
  );
});

test("createHeadlessManager returns headless hub once port listens and auth is valid", async () => {
  const proc = new EventEmitter();
  proc.pid = 888;
  proc.exitCode = null;
  proc.stdout = new EventEmitter();
  proc.stderr = new EventEmitter();
  proc.kill = () => {
    proc.exitCode = 0;
  };

  let portCalls = 0;
  const mgr = createHeadlessManager(fakeConfig(), {
    findLiveHub: async () => null,
    findPort: async () => 51020 + portCalls++,
    isPortOpen: async () => true,
    fetchFn: async () =>
      new Response(JSON.stringify({ authResult: { hasValidAuth: true } }), { status: 200 }),
    spawnFn: () => proc,
  });

  const hub = await mgr.getOrStart();
  assert.equal(hub.pid, 888);
  assert.equal(hub.headless, true);
  assert.equal(hub.httpPort, 51020);
  mgr.stop();
});
