import { execFile, spawn } from "node:child_process";
import { randomUUID } from "node:crypto";
import { existsSync, statSync } from "node:fs";
import { homedir } from "node:os";
import { basename, dirname, isAbsolute, join, normalize } from "node:path";

function isDirectory(dirPath) {
  if (!dirPath) return false;
  try {
    return existsSync(dirPath) && statSync(dirPath).isDirectory();
  } catch {
    return false;
  }
}

export function inferProjectDirFromSteps(steps = [], projectsDir = "") {
  const normProjects = projectsDir ? normalize(projectsDir).replace(/[\\/]+$/, "") : "";
  const normProjectsLower = normProjects.toLowerCase();
  for (let i = steps.length - 1; i >= 0; i--) {
    const tools = Array.isArray(steps[i]?.tools) ? steps[i].tools : [];
    for (let j = tools.length - 1; j >= 0; j--) {
      let raw = String(tools[j]?.path || "").trim();
      if (!raw) continue;
      raw = raw.replace(/^file:\/\/\/([A-Za-z]:\/)/i, "$1").replace(/^file:\/\//i, "");
      const norm = normalize(raw);
      if (normProjectsLower && norm.toLowerCase().startsWith(normProjectsLower + "\\") ||
          normProjectsLower && norm.toLowerCase().startsWith(normProjectsLower + "/")) {
        const rest = norm.slice(normProjects.length + 1);
        const firstSeg = rest.split(/[\\/]/)[0];
        if (firstSeg) {
          const candidate = join(normProjects, firstSeg);
          if (isDirectory(candidate)) return candidate;
        }
      }
      if (isDirectory(norm)) return norm;
      const parent = dirname(norm);
      if (parent && parent !== norm && isDirectory(parent)) return parent;
    }
  }
  return "";
}

export function createTerminalManager({
  defaultCwd = "",
  maxBufferChars = 120_000,
  logger = () => {},
} = {}) {
  const sessions = new Map();

  function resolveCwd(requestedCwd = "") {
    const clean = String(requestedCwd || "").trim();
    if (clean) {
      if (isDirectory(clean)) return clean;
      if (!isAbsolute(clean) && isDirectory(defaultCwd)) {
        const joined = join(defaultCwd, clean);
        if (isDirectory(joined)) return joined;
      }
    }
    if (isDirectory(defaultCwd)) return defaultCwd;
    const home = homedir();
    if (isDirectory(home)) return home;
    return process.cwd();
  }

  function appendOutput(session, rawText) {
    const clean = String(rawText || "").replace(/\r\n/g, "\n").replace(/\r/g, "\n");
    if (!clean) return;
    session.buffer += clean;
    if (session.buffer.length > maxBufferChars) {
      const drop = session.buffer.length - maxBufferChars;
      session.buffer = session.buffer.slice(drop);
      session.baseOffset += drop;
    }
    session.updatedAt = new Date().toISOString();
  }

  function summarize(session) {
    const lines = session.buffer.trimEnd().split("\n");
    const preview = (lines[lines.length - 1] || "").slice(0, 140);
    return {
      id: session.id,
      title: session.title,
      cwd: session.cwd,
      shell: session.shell,
      pid: session.pid,
      running: session.running,
      exitCode: session.exitCode,
      createdAt: session.createdAt,
      updatedAt: session.updatedAt,
      offset: session.baseOffset + session.buffer.length,
      preview,
    };
  }

  function killProcessTree(session) {
    const pid = session.pid;
    if (!pid || !session.running) return;
    if (process.platform === "win32") {
      execFile("taskkill", ["/PID", String(pid), "/T", "/F"], { windowsHide: true }, () => {});
    } else {
      try {
        session.child.kill("SIGTERM");
      } catch {}
    }
  }

  function create({ title = "", cwd = "", shell = "" } = {}) {
    const resolvedCwd = resolveCwd(cwd);
    const id = randomUUID().slice(0, 8);
    const isWin = process.platform === "win32";
    const reqShell = String(shell || "").trim().toLowerCase();

    let cmd;
    let args;
    let shellLabel;
    if (isWin) {
      if (reqShell === "cmd" || reqShell === "cmd.exe") {
        cmd = "cmd.exe";
        args = ["/Q"];
        shellLabel = "cmd";
      } else {
        cmd = "powershell.exe";
        args = ["-NoLogo", "-NoProfile", "-Command", "-"];
        shellLabel = "powershell";
      }
    } else {
      cmd = reqShell || process.env.SHELL || "/bin/sh";
      args = [];
      shellLabel = basename(cmd);
    }

    const child = spawn(cmd, args, {
      cwd: resolvedCwd,
      stdio: ["pipe", "pipe", "pipe"],
      windowsHide: true,
      env: { ...process.env, TERM: "dumb" },
    });

    const now = new Date().toISOString();
    const session = {
      id,
      title: String(title || "").trim() || basename(resolvedCwd) || "Terminal",
      cwd: resolvedCwd,
      shell: shellLabel,
      pid: child.pid || null,
      running: true,
      exitCode: null,
      createdAt: now,
      updatedAt: now,
      buffer: "",
      baseOffset: 0,
      child,
    };

    const banner =
      isWin && shellLabel === "powershell"
        ? `Windows PowerShell\nCopyright (C) Microsoft Corporation. All rights reserved.\n\nPS ${resolvedCwd}> `
        : `[${shellLabel}] ${resolvedCwd}\nPS ${resolvedCwd}> `;
    appendOutput(session, banner);

    child.stdout?.on("data", (chunk) => {
      appendOutput(session, chunk.toString("utf8"));
    });
    child.stderr?.on("data", (chunk) => {
      appendOutput(session, chunk.toString("utf8"));
    });
    child.on("error", (err) => {
      logger(err);
      session.running = false;
      appendOutput(session, `\n[error] ${err?.message || "spawn failed"}\n`);
    });
    child.on("close", (code) => {
      session.running = false;
      session.exitCode = typeof code === "number" ? code : null;
      appendOutput(session, `\n[exited ${session.exitCode ?? 0}]\n`);
    });

    sessions.set(id, session);
    return summarize(session);
  }

  function list() {
    return Array.from(sessions.values())
      .sort((a, b) => (a.running === b.running ? b.updatedAt.localeCompare(a.updatedAt) : a.running ? -1 : 1))
      .map(summarize);
  }

  function get(id, { since = 0 } = {}) {
    const session = sessions.get(id);
    if (!session) return null;
    const totalOffset = session.baseOffset + session.buffer.length;
    const reqSince = Number.isFinite(Number(since)) ? Math.max(0, Number(since)) : 0;
    const reset = reqSince < session.baseOffset;
    const startIdx = reset ? 0 : Math.min(session.buffer.length, reqSince - session.baseOffset);
    return {
      terminal: summarize(session),
      output: session.buffer.slice(startIdx),
      offset: totalOffset,
      reset,
    };
  }

  function sendInput(id, { input = "", appendNewline = true, signal = "" } = {}) {
    const session = sessions.get(id);
    if (!session) {
      throw Object.assign(new Error("terminal not found"), { statusCode: 404 });
    }
    if (!session.running) {
      throw Object.assign(new Error("terminal has exited"), { statusCode: 409 });
    }
    const sig = String(signal || "").trim().toUpperCase();
    if (sig === "SIGINT" || sig === "CTRL_C") {
      appendOutput(session, "^C\n");
      try {
        if (process.platform === "win32" && session.pid) {
          execFile(
            "powershell.exe",
            [
              "-NoLogo",
              "-NoProfile",
              "-Command",
              `Get-CimInstance Win32_Process -Filter "ParentProcessId=${session.pid}" | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }`,
            ],
            { windowsHide: true },
            () => {}
          );
        } else {
          session.child.stdin?.write("\x03");
          session.child.kill("SIGINT");
        }
      } catch {}
      return { ok: true, terminal: summarize(session) };
    }
    if (sig === "EOF" || sig === "CTRL_D") {
      try {
        session.child.stdin?.end();
      } catch {}
      return { ok: true, terminal: summarize(session) };
    }
    const text = String(input ?? "");
    const eol = appendNewline ? (process.platform === "win32" ? "\r\n" : "\n") : "";
    if (appendNewline && text.length > 0) {
      appendOutput(session, `PS> ${text}\n`);
    }
    try {
      session.child.stdin?.write(text + eol);
    } catch (err) {
      throw Object.assign(new Error(err?.message || "failed to write to terminal"), { statusCode: 500 });
    }
    return { ok: true, terminal: summarize(session) };
  }

  function close(id) {
    const session = sessions.get(id);
    if (!session) return false;
    killProcessTree(session);
    sessions.delete(id);
    return true;
  }

  function closeAll() {
    for (const session of sessions.values()) {
      killProcessTree(session);
    }
    sessions.clear();
  }

  function listHostProcesses() {
    if (process.platform !== "win32") return Promise.resolve([]);
    const psScript = [
      "Get-CimInstance Win32_Process |",
      "Where-Object { $_.Name -match '^(node|powershell|pwsh|cmd|python|python3|java|adb|language_server)\\.exe$' } |",
      "Select-Object ProcessId, Name, CommandLine | ConvertTo-Json -Compress",
    ].join(" ");
    return new Promise((resolve) => {
      execFile(
        "powershell.exe",
        ["-NoLogo", "-NoProfile", "-Command", psScript],
        { windowsHide: true, timeout: 2500, maxBuffer: 512 * 1024 },
        (err, stdout) => {
          if (err || !stdout) return resolve([]);
          try {
            const parsed = JSON.parse(stdout.trim());
            const rows = Array.isArray(parsed) ? parsed : [parsed];
            const managedPids = new Set(Array.from(sessions.values()).map((s) => s.pid).filter(Boolean));
            const out = [];
            for (const row of rows) {
              const pid = Number(row?.ProcessId);
              const name = String(row?.Name || "");
              const cmd = String(row?.CommandLine || "").trim();
              if (!pid || !name) continue;
              if (managedPids.has(pid)) continue;
              if (/sidecar_sdk|chrome-extension|rea-agents|agy-node\.cmd|rea mcp|Win32_Process/i.test(cmd)) continue;
              if (/^adb\.exe$/i.test(name)) continue;
              if (/^cmd\.exe$/i.test(name) && !cmd) continue;
              if (/^powershell\.exe$/i.test(name) && /Get-NetTCPConnection|src[\\/]index\.js/i.test(cmd)) continue;
              const isBridge = pid === process.pid;
              if (!isBridge && /^node\.exe$/i.test(name) && /src[\\/]index\.js/i.test(cmd)) continue;
              const isLs = /^language_server\.exe$/i.test(name);
              const label = isBridge
                ? "antigravity-remote (Bridge)"
                : isLs
                ? "Antigravity Language Server"
                : name.replace(/\.exe$/i, "");
              out.push({
                pid,
                name,
                label,
                kind: isBridge ? "bridge" : isLs ? "hub" : "process",
                commandLine: cmd || name,
                protected: isBridge || isLs,
              });
            }
            out.sort((a, b) => Number(b.protected) - Number(a.protected) || a.label.localeCompare(b.label));
            resolve(out);
          } catch {
            resolve([]);
          }
        }
      );
    });
  }

  function killHostProcess(pid) {
    const num = Number(pid);
    if (!Number.isInteger(num) || num <= 0 || num === process.pid) return false;
    if (process.platform === "win32") {
      execFile("taskkill", ["/PID", String(num), "/T", "/F"], { windowsHide: true }, () => {});
      return true;
    }
    try {
      process.kill(num, "SIGTERM");
      return true;
    } catch {
      return false;
    }
  }

  return {
    create,
    list,
    get,
    sendInput,
    close,
    closeAll,
    listHostProcesses,
    killHostProcess,
  };
}
