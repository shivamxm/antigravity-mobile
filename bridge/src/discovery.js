import { readdir, readFile, stat } from "node:fs/promises";
import { createConnection } from "node:net";
import { join } from "node:path";

export function isPidAlive(pid, kill = process.kill) {
  if (!Number.isInteger(pid) || pid <= 0) return false;
  try {
    kill(pid, 0);
    return true;
  } catch (error) {
    return error.code === "EPERM";
  }
}

export function isPortListening(port, host = "127.0.0.1", { timeoutMs = 250 } = {}) {
  if (!Number.isInteger(port) || port <= 0) return Promise.resolve(false);
  return new Promise((resolve) => {
    const socket = createConnection({ host, port });
    const done = (result) => {
      socket.removeAllListeners();
      socket.destroy();
      resolve(result);
    };
    socket.setTimeout(timeoutMs);
    socket.once("connect", () => done(true));
    socket.once("timeout", () => done(false));
    socket.once("error", () => done(false));
  });
}

export async function findHub({
  daemonDir,
  isAlive = isPidAlive,
  isPortOpen = isAlive === isPidAlive ? isPortListening : null,
  fsOps = {},
} = {}) {
  const read = fsOps.readdir || readdir;
  const readFileFn = fsOps.readFile || readFile;
  const statFn = fsOps.stat || stat;

  let names;
  try {
    names = await read(daemonDir);
  } catch {
    return null;
  }

  const entries = [];
  for (const name of names) {
    if (!/^(hub_\d+|ls_[a-f0-9]+)\.json$/i.test(name)) continue;
    try {
      const info = await statFn(join(daemonDir, name));
      entries.push({ name, mtimeMs: info.mtimeMs });
    } catch {}
  }
  entries.sort((a, b) => b.mtimeMs - a.mtimeMs);

  for (const { name } of entries) {
    try {
      const hub = JSON.parse(await readFileFn(join(daemonDir, name), "utf8"));
      if (!hub.pid || !hub.httpPort || !hub.csrfToken) continue;
      if (!isAlive(hub.pid)) continue;
      if (isPortOpen && !(await isPortOpen(hub.httpPort))) continue;
      return {
        pid: hub.pid,
        httpPort: hub.httpPort,
        httpsPort: hub.httpsPort,
        version: hub.lsVersion || "",
        token: hub.csrfToken,
        address: `http://127.0.0.1:${hub.httpPort}`,
        file: name,
      };
    } catch {}
  }
  return null;
}
