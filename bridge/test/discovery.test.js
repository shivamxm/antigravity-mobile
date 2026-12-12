import test from "node:test";
import assert from "node:assert/strict";
import { createServer } from "node:net";
import { mkdtemp, writeFile, utimes, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { findHub, isPortListening } from "../src/discovery.js";

async function makeHubDir() {
  return mkdtemp(join(tmpdir(), "agy-hub-"));
}

test("picks newest hub whose pid is alive", async () => {
  const dir = await makeHubDir();
  try {
    const oldFile = join(dir, "hub_1000.json");
    const newFile = join(dir, "hub_2000.json");
    await writeFile(
      oldFile,
      JSON.stringify({ pid: 11, httpPort: 1000, csrfToken: "old", lsVersion: "2.0" })
    );
    await writeFile(
      newFile,
      JSON.stringify({ pid: 22, httpPort: 2000, csrfToken: "new", lsVersion: "2.34.0" })
    );
    await utimes(oldFile, new Date(1000), new Date(1000));
    await utimes(newFile, new Date(2000), new Date(2000));

    const hub = await findHub({ daemonDir: dir, isAlive: (pid) => pid === 22 });
    assert.equal(hub.pid, 22);
    assert.equal(hub.address, "http://127.0.0.1:2000");
    assert.equal(hub.token, "new");
    assert.equal(hub.version, "2.34.0");
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});

test("returns null when every hub pid is dead", async () => {
  const dir = await makeHubDir();
  try {
    await writeFile(
      join(dir, "hub_1000.json"),
      JSON.stringify({ pid: 11, httpPort: 1000, csrfToken: "old" })
    );
    const hub = await findHub({ daemonDir: dir, isAlive: () => false });
    assert.equal(hub, null);
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});

test("returns null when the daemon directory is missing", async () => {
  const hub = await findHub({ daemonDir: join(tmpdir(), "definitely-missing-agy") });
  assert.equal(hub, null);
});

test("skips hub when pid is alive but port is not listening (PID reuse)", async () => {
  const dir = await makeHubDir();
  try {
    await writeFile(
      join(dir, "hub_1000.json"),
      JSON.stringify({ pid: 11, httpPort: 1000, csrfToken: "stale" })
    );
    await writeFile(
      join(dir, "hub_2000.json"),
      JSON.stringify({ pid: 22, httpPort: 2000, csrfToken: "live" })
    );
    const hub = await findHub({
      daemonDir: dir,
      isAlive: () => true,
      isPortOpen: async (port) => port === 2000,
    });
    assert.equal(hub.pid, 22);
    assert.equal(hub.httpPort, 2000);
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});

test("isPortListening detects open vs closed loopback port", async () => {
  const srv = createServer();
  await new Promise((resolve) => srv.listen(0, "127.0.0.1", resolve));
  const { port } = srv.address();
  try {
    assert.equal(await isPortListening(port), true);
  } finally {
    await new Promise((resolve) => srv.close(resolve));
  }
  assert.equal(await isPortListening(port), false);
});

test("falls back to live ls_*.json discovery file when hub_*.json is absent or dead", async () => {
  const dir = await makeHubDir();
  try {
    await writeFile(
      join(dir, "ls_e3b0c44298fc1c14.json"),
      JSON.stringify({ pid: 77, httpPort: 54157, httpsPort: 54158, csrfToken: "ls-tok", lsVersion: "2.34.0" })
    );
    const hub = await findHub({ daemonDir: dir, isAlive: (pid) => pid === 77 });
    assert.equal(hub.pid, 77);
    assert.equal(hub.httpPort, 54157);
    assert.equal(hub.token, "ls-tok");
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});
