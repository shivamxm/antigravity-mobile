import { DatabaseSync } from "node:sqlite";
import { mkdir, readdir, readFile, writeFile } from "node:fs/promises";
import { basename, join } from "node:path";
import { fileURLToPath } from "node:url";

export const SUMMARY_COLUMNS =
  "conversation_id,title,preview,step_count,status,not_fully_idle,killed,last_modified_time,last_user_input_time,workspace_uris";

export function openSummaries(dbPath) {
  const db = new DatabaseSync(dbPath, { readOnly: true });
  try {
    db.exec("PRAGMA busy_timeout = 1500");
  } catch {}
  return db;
}

export function mapStatus(raw) {
  const value = String(raw || "");
  if (/RUNNING|ACTIVE|IN_PROGRESS/i.test(value)) return "running";
  if (/ERROR|FAIL|CANCEL/i.test(value)) return "error";
  if (/IDLE|DONE|COMPLETE|SUCCESS/i.test(value)) return "idle";
  return value ? value.toLowerCase() : "unknown";
}

function parseWorkspaceUri(rawUris) {
  if (!rawUris) return { workspacePath: "", workspaceName: "" };
  try {
    const arr = typeof rawUris === "string" ? JSON.parse(rawUris) : rawUris;
    const first = Array.isArray(arr) ? String(arr[0] || "") : "";
    if (!first) return { workspacePath: "", workspaceName: "" };
    let fsPath = first;
    if (first.startsWith("file://")) {
      try {
        fsPath = fileURLToPath(first);
      } catch {
        fsPath = decodeURIComponent(first.replace(/^file:\/\/\/?/i, ""));
      }
    }
    const clean = fsPath.replace(/[\\/]+$/, "");
    return {
      workspacePath: clean,
      workspaceName: basename(clean) || clean,
    };
  } catch {
    return { workspacePath: "", workspaceName: "" };
  }
}

function toTask(row) {
  if (!row) return null;
  const ws = parseWorkspaceUri(row.workspace_uris);
  return {
    id: row.conversation_id,
    title: row.title || row.preview || "",
    preview: row.preview || "",
    steps: row.step_count ?? 0,
    status: mapStatus(row.status),
    needsAttention: false,
    killed: Boolean(row.killed),
    modifiedAt: row.last_modified_time,
    lastUserInputAt: row.last_user_input_time,
    workspacePath: ws.workspacePath,
    workspaceName: ws.workspaceName,
  };
}

export function listSummaryWorkspaces(db, limit = 50) {
  const rows = db
    .prepare(
      "SELECT workspace_uris FROM conversation_summaries WHERE workspace_uris IS NOT NULL AND workspace_uris != '' AND workspace_uris != '[]' ORDER BY last_modified_time DESC LIMIT ?"
    )
    .all(limit);
  const seen = new Set();
  const out = [];
  for (const row of rows) {
    const ws = parseWorkspaceUri(row.workspace_uris);
    if (!ws.workspacePath) continue;
    const key = ws.workspacePath.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    out.push({
      name: ws.workspaceName,
      path: ws.workspacePath,
      absolutePath: ws.workspacePath,
    });
  }
  return out;
}

export function listTasks(db, limit = 20) {
  const count = Math.max(1, Math.min(300, Number(limit) || 20));
  return db
    .prepare(
      `SELECT ${SUMMARY_COLUMNS} FROM conversation_summaries ORDER BY last_modified_time DESC LIMIT ?`
    )
    .all(count)
    .map(toTask);
}

export function getTask(db, conversationId) {
  return toTask(
    db
      .prepare(
        `SELECT ${SUMMARY_COLUMNS} FROM conversation_summaries WHERE conversation_id = ?`
      )
      .get(conversationId)
  );
}

export async function readPinnedIdsFromAnnotations(annotationsDir) {
  const pinned = new Set();
  if (!annotationsDir) return pinned;
  let entries;
  try {
    entries = await readdir(annotationsDir, { withFileTypes: true });
  } catch {
    return pinned;
  }
  await Promise.all(
    entries
      .filter((entry) => entry.isFile() && entry.name.endsWith(".pbtxt"))
      .map(async (entry) => {
        try {
          const text = await readFile(join(annotationsDir, entry.name), "utf8");
          if (/\bpinned\s*:\s*true\b/.test(text)) {
            pinned.add(entry.name.slice(0, -".pbtxt".length));
          }
        } catch {}
      })
  );
  return pinned;
}

export async function writePinnedInAnnotation(annotationsDir, id, pinned) {
  if (!annotationsDir || !id) return;
  await mkdir(annotationsDir, { recursive: true });
  const filePath = join(annotationsDir, `${id}.pbtxt`);
  let text = "";
  try {
    text = await readFile(filePath, "utf8");
  } catch {}
  const cleaned = text.replace(/\s*\bpinned\s*:\s*(?:true|false)\b/g, "").trim();
  const next = pinned ? (cleaned ? `${cleaned} pinned:true` : "pinned:true") : cleaned;
  await writeFile(filePath, next ? `${next}\n` : "", "utf8");
}
