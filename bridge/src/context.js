import { existsSync } from "node:fs";
import { readdir } from "node:fs/promises";
import { basename, join, relative, sep } from "node:path";
import { DatabaseSync } from "node:sqlite";
import { fileURLToPath } from "node:url";

const SKIP_DIRS = new Set([
  "node_modules",
  "build",
  "dist",
  "target",
  "__pycache__",
  "out",
]);

const BUILTIN_ACTIONS = [
  { name: "plan", description: "Plan complex steps before executing" },
  { name: "goal", description: "Run thoroughly until goal is achieved" },
  { name: "grill-me", description: "Interactive interview on design decisions" },
  { name: "teamwork", description: "Delegate across a team of agents" },
  { name: "boost", description: "Deep thinking and rigorous verification" },
  { name: "compact", description: "Summarize context window" },
  { name: "browser", description: "Use live webview browser" },
  { name: "learn", description: "Persist workflow or rule for future tasks" },
  { name: "schedule", description: "Schedule a one-shot timer or cron job" },
  { name: "plugin", description: "Manage or create Antigravity plugins" },
];

export function readRecentIdeProjects(stateDbPath) {
  if (!stateDbPath || !existsSync(stateDbPath)) return [];
  let db;
  try {
    db = new DatabaseSync(stateDbPath, { readOnly: true });
    const row = db
      .prepare("SELECT value FROM ItemTable WHERE key = 'history.recentlyOpenedPathsList'")
      .get();
    if (!row?.value) return [];
    const parsed = JSON.parse(row.value);
    const entries = Array.isArray(parsed?.entries) ? parsed.entries : [];
    const out = [];
    for (const entry of entries) {
      const uri = String(entry?.folderUri || "");
      if (!uri.startsWith("file://")) continue;
      try {
        const fsPath = fileURLToPath(uri);
        if (existsSync(fsPath)) {
          out.push({
            name: basename(fsPath) || fsPath,
            path: fsPath,
            absolutePath: fsPath,
          });
        }
      } catch {}
    }
    return out;
  } catch {
    return [];
  } finally {
    try {
      db?.close();
    } catch {}
  }
}

export async function listContextItems({
  projectsDir,
  workflowsDir = "",
  stateDbPath = "",
  playgroundDir = "",
  extraProjects = [],
  query = "",
  maxFiles = 150,
  maxFolders = 60,
} = {}) {
  const q = String(query || "").trim().toLowerCase();
  const folders = [];
  const files = [];
  const seenFolderPaths = new Set();

  function addTopFolder(item) {
    if (!item?.path) return;
    const key = (item.absolutePath || item.path).toLowerCase();
    if (seenFolderPaths.has(key)) return;
    if (q && !item.name.toLowerCase().includes(q) && !item.path.toLowerCase().includes(q)) return;
    seenFolderPaths.add(key);
    folders.push(item);
  }

  for (const recent of readRecentIdeProjects(stateDbPath)) {
    addTopFolder(recent);
  }
  for (const proj of extraProjects) {
    addTopFolder(proj);
  }

  async function walk(dir, depth) {
    if (depth > 3 || (files.length >= maxFiles && folders.length >= maxFolders)) return;
    let entries;
    try {
      entries = await readdir(dir, { withFileTypes: true });
    } catch {
      return;
    }
    for (const entry of entries) {
      if (entry.name.startsWith(".")) continue;
      if (entry.isDirectory() && SKIP_DIRS.has(entry.name)) continue;
      const fullPath = join(dir, entry.name);
      const rel = relative(projectsDir, fullPath).split(sep).join("/");
      if (entry.isDirectory()) {
        const absKey = fullPath.toLowerCase();
        if (!seenFolderPaths.has(absKey) && folders.length < maxFolders && (!q || rel.toLowerCase().includes(q))) {
          seenFolderPaths.add(absKey);
          folders.push({
            name: entry.name,
            path: rel,
            absolutePath: fullPath,
          });
        }
        await walk(fullPath, depth + 1);
      } else if (entry.isFile()) {
        if (files.length < maxFiles && (!q || rel.toLowerCase().includes(q))) {
          files.push({
            name: entry.name,
            path: rel,
            absolutePath: fullPath,
          });
        }
      }
    }
  }

  if (projectsDir) {
    await walk(projectsDir, 0);
  }

  if (playgroundDir && existsSync(playgroundDir)) {
    try {
      const pgEntries = await readdir(playgroundDir, { withFileTypes: true });
      for (const entry of pgEntries) {
        if (!entry.isDirectory() || entry.name.startsWith(".")) continue;
        const fullPath = join(playgroundDir, entry.name);
        addTopFolder({
          name: entry.name,
          path: fullPath,
          absolutePath: fullPath,
        });
      }
    } catch {}
  }

  const actions = [...BUILTIN_ACTIONS];
  if (workflowsDir) {
    try {
      const wfEntries = await readdir(workflowsDir, { withFileTypes: true });
      for (const entry of wfEntries) {
        if (!entry.isFile() || !entry.name.endsWith(".md")) continue;
        const name = entry.name.replace(/\.md$/i, "");
        if (!actions.some((a) => a.name === name)) {
          actions.push({ name, description: "Custom workflow" });
        }
      }
    } catch {}
  }

  const filteredActions = q
    ? actions.filter(
        (a) =>
          a.name.toLowerCase().includes(q) ||
          a.description.toLowerCase().includes(q)
      )
    : actions;

  return { folders, files, actions: filteredActions };
}
