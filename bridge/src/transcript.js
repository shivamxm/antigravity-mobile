import { DatabaseSync } from "node:sqlite";
import { existsSync, readFileSync } from "node:fs";
import { dirname, join, basename } from "node:path";

const UUID =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const HEX_ID = /^[0-9a-f]{16,}$/i;
const BASE64_ID = /^[0-9A-Za-z+/=]{24,}$/;
const SNAKE_KEY = /^[a-z0-9]+(_[a-z0-9]+){2,}$/;

export function printableRuns(buffer, min = 4) {
  const text = Buffer.from(buffer).toString("latin1");
  const pattern = new RegExp(`[\\x20-\\x7e]{${min},}`, "g");
  return [...text.matchAll(pattern)].map((match) => match[0]);
}

function isNoiseToken(token) {
  const stripped = token.replace(/^[^0-9A-Za-z]+/, "").replace(/[^0-9A-Za-z]+$/, "");
  if (!stripped) return true;
  if (UUID.test(stripped) || HEX_ID.test(stripped) || BASE64_ID.test(stripped)) {
    return true;
  }
  return SNAKE_KEY.test(stripped);
}

export function cleanRuns(runs) {
  const kept = [];
  for (const run of runs) {
    const words = run
      .split(/\s+/)
      .map((token) => token.trim())
      .filter(
        (token) =>
          token &&
          !isNoiseToken(token) &&
          !token.includes("google3/") &&
          !token.includes(".go:")
      );
    const phrase = words.join(" ").trim();
    if (phrase.length < 4 || !/[A-Za-z]/.test(phrase)) continue;
    if (!kept.includes(phrase)) kept.push(phrase);
  }
  return kept;
}

function displayText(content) {
  if (typeof content !== "string") return "";
  const request = content.match(/<USER_REQUEST>([\s\S]*?)<\/USER_REQUEST>/);
  if (request) return request[1].trim();
  const metadata = content.match(/<ADDITIONAL_METADATA>[\s\S]*?<\/ADDITIONAL_METADATA>/);
  if (metadata) return content.replace(metadata[0], "").trim();
  return content.trim();
}

function parseMaybeJson(value) {
  if (typeof value !== "string") return value;
  const trimmed = value.trim();
  if (!trimmed) return "";
  try {
    return JSON.parse(trimmed);
  } catch {
    return value;
  }
}

function extractQuestions(toolCalls) {
  if (!Array.isArray(toolCalls)) return [];
  const questions = [];
  for (const call of toolCalls) {
    if (call?.name !== "ask_question" || !call.args?.questions) continue;
    const parsed = parseMaybeJson(call.args.questions);
    if (!Array.isArray(parsed)) continue;
    for (const q of parsed) {
      if (!q?.question) continue;
      questions.push({
        question: String(q.question),
        options: Array.isArray(q.options) ? q.options.map(String) : [],
        multiSelect: Boolean(q.is_multi_select),
      });
    }
  }
  return questions;
}

function extractPermissions(toolCalls) {
  if (!Array.isArray(toolCalls)) return [];
  const permissions = [];
  for (const call of toolCalls) {
    if (call?.name !== "ask_permission") continue;
    const args = call.args || {};
    const title =
      parseMaybeJson(args.reason) ||
      parseMaybeJson(args.description) ||
      parseMaybeJson(args.message) ||
      parseMaybeJson(args.tool_name) ||
      "Permission requested";
    const detail =
      parseMaybeJson(args.command) ||
      parseMaybeJson(args.path) ||
      parseMaybeJson(args.CommandLine) ||
      "";
    permissions.push({
      title: String(title),
      detail: detail ? String(detail) : "",
    });
  }
  return permissions;
}

function splitContentLines(raw) {
  const parsed = parseMaybeJson(raw);
  let text = typeof parsed === "string" ? parsed : String(parsed || "");
  if (typeof raw === "string" && text === raw && raw.startsWith('"')) {
    text = raw.slice(1).replace(/\\n/g, "\n").replace(/\\r/g, "");
  }
  return text ? text.split(/\r?\n/) : [];
}

function sliceChangedRegions(oldLines, newLines) {
  let start = 0;
  while (
    start < oldLines.length &&
    start < newLines.length &&
    oldLines[start] === newLines[start]
  ) {
    start++;
  }
  let oldEnd = oldLines.length - 1;
  let newEnd = newLines.length - 1;
  while (
    oldEnd >= start &&
    newEnd >= start &&
    oldLines[oldEnd] === newLines[newEnd]
  ) {
    oldEnd--;
    newEnd--;
  }
  return {
    start,
    oldEnd,
    newEnd,
    a: oldLines.slice(start, oldEnd + 1),
    b: newLines.slice(start, newEnd + 1),
  };
}

function lineDiffCounts(oldRaw, newRaw) {
  const oldLines = splitContentLines(oldRaw);
  const newLines = splitContentLines(newRaw);
  const { a, b } = sliceChangedRegions(oldLines, newLines);
  if (a.length === 0 || b.length === 0 || a.length * b.length > 250000) {
    return { added: b.length, removed: a.length };
  }
  const m = a.length;
  const n = b.length;
  let prev = new Uint32Array(n + 1);
  let curr = new Uint32Array(n + 1);
  for (let i = 1; i <= m; i++) {
    curr.fill(0);
    const ai = a[i - 1];
    for (let j = 1; j <= n; j++) {
      curr[j] = ai === b[j - 1]
        ? prev[j - 1] + 1
        : Math.max(prev[j], curr[j - 1]);
    }
    const tmp = prev;
    prev = curr;
    curr = tmp;
  }
  const lcs = prev[n];
  return {
    added: n - lcs,
    removed: m - lcs,
  };
}

function formatPatchBlock(oldRaw, newRaw) {
  const oldLines = splitContentLines(oldRaw);
  const newLines = splitContentLines(newRaw);
  const { start, oldEnd, newEnd, a, b } = sliceChangedRegions(oldLines, newLines);
  if (a.length === 0 && b.length === 0) return "";
  const ctxBefore = oldLines.slice(Math.max(0, start - 2), start).map((l) => `  ${l}`);
  const removed = a.map((l) => `- ${l}`);
  const added = b.map((l) => `+ ${l}`);
  const ctxAfter = newLines.slice(newEnd + 1, Math.min(newLines.length, newEnd + 3)).map((l) => `  ${l}`);
  const header = `@@ -${start + 1},${Math.max(1, oldEnd - start + 1)} +${start + 1},${Math.max(1, newEnd - start + 1)} @@`;
  return [header, ...ctxBefore, ...removed, ...added, ...ctxAfter].join("\n");
}

function summarizeEditDelta(name, args) {
  const lower = String(name || "").toLowerCase();
  if (lower === "edit_file") {
    const counts = lineDiffCounts(args.Target, args.Replacement);
    const diff = formatPatchBlock(args.Target, args.Replacement);
    return { ...counts, diff };
  }
  if (lower === "replace_file_content") {
    const counts = lineDiffCounts(args.TargetContent, args.ReplacementContent);
    const diff = formatPatchBlock(args.TargetContent, args.ReplacementContent);
    return { ...counts, diff };
  }
  if (lower === "multi_replace_file_content") {
    const chunks = parseMaybeJson(args.ReplacementChunks);
    if (!Array.isArray(chunks)) return null;
    let added = 0;
    let removed = 0;
    const patches = [];
    for (const c of chunks) {
      const d = lineDiffCounts(c?.TargetContent, c?.ReplacementContent);
      added += d.added;
      removed += d.removed;
      const p = formatPatchBlock(c?.TargetContent, c?.ReplacementContent);
      if (p) patches.push(p);
    }
    return { added, removed, diff: patches.join("\n\n") };
  }
  if (lower === "write_file" || lower === "write_to_file") {
    const lines = splitContentLines(args.Content || args.CodeContent);
    if (!lines.length) return null;
    const diff = [
      `@@ +1,${lines.length} (new file) @@`,
      ...lines.slice(0, 120).map((l) => `+ ${l}`),
      ...(lines.length > 120 ? [`... (+${lines.length - 120} more lines)`] : []),
    ].join("\n");
    return { added: lines.length, removed: 0, diff };
  }
  return null;
}

function summarizeToolCall(call) {
  const name = call?.name;
  if (!name || name === "ask_question" || name === "ask_permission") return null;
  const args = call.args || {};
  let detail = "";
  let command = "";
  let fullPath = "";
  if (name === "update_focus") {
    detail = String(parseMaybeJson(args.focus) || "");
  } else if (name === "update_steps") {
    const steps = parseMaybeJson(args.steps);
    if (Array.isArray(steps)) {
      const active = steps.find((s) => s.status === "in_progress");
      const done = steps.filter((s) => s.status === "done").length;
      detail = active
        ? `${done}/${steps.length} • ${active.title}`
        : `${done}/${steps.length} steps`;
    }
  } else if (name === "run_command") {
    detail = String(
      parseMaybeJson(args.toolSummary) ||
        parseMaybeJson(args.CommandLine) ||
        ""
    );
    command = String(parseMaybeJson(args.CommandLine) || "").slice(0, 800);
  } else {
    const rawPath =
      parseMaybeJson(args.Path) ||
      parseMaybeJson(args.TargetFile) ||
      parseMaybeJson(args.AbsolutePath) ||
      parseMaybeJson(args.query) ||
      "";
    if (rawPath) {
      fullPath = String(rawPath);
      const parts = fullPath.split(/[\\/]/);
      detail = parts[parts.length - 1] || fullPath;
      const startLine = parseMaybeJson(args.StartLine);
      const endLine = parseMaybeJson(args.EndLine);
      if (
        (name === "read_file" || name === "view_file") &&
        startLine &&
        endLine
      ) {
        detail += ` #L${startLine}-${endLine}`;
      }
    }
  }
  const entry = { name, detail: detail.slice(0, 140) };
  if (fullPath && fullPath !== detail) entry.path = fullPath.slice(0, 320);
  if (command) entry.command = command;
  const delta = summarizeEditDelta(name, args);
  if (delta && (delta.added > 0 || delta.removed > 0)) {
    entry.added = delta.added;
    entry.removed = delta.removed;
    if (delta.diff) entry.diff = delta.diff.slice(0, 6000);
  }
  return entry;
}

function formatQuestions(questions) {
  return questions
    .map((q, idx) => {
      const opts = q.options.map((opt, i) => `  ${i + 1}. ${opt}`).join("\n");
      return `${idx + 1}. ${q.question}${opts ? `\n${opts}` : ""}`;
    })
    .join("\n\n");
}

function formatPermissions(permissions) {
  return permissions
    .map((p) => (p.detail ? `Permission: ${p.title} (${p.detail})` : `Permission: ${p.title}`))
    .join("\n");
}

function resolveReadableJsonlPath(jsonlPath) {
  if (basename(jsonlPath) === "transcript.jsonl") {
    const fullPath = join(dirname(jsonlPath), "transcript_full.jsonl");
    if (existsSync(fullPath)) return fullPath;
  }
  return jsonlPath;
}

function normalizeMediaUri(uri) {
  return String(uri || "")
    .replace(/^file:\/\/\/([A-Za-z]:\/)/i, "$1")
    .replace(/^file:\/\//i, "")
    .replace(/\\/g, "/");
}

function resolveConversationDir(jsonlPath) {
  const logsDir = dirname(jsonlPath);
  if (basename(logsDir) === "logs") {
    const sysDir = dirname(logsDir);
    if (basename(sysDir) === ".system_generated") {
      return normalizeMediaUri(dirname(sysDir)).replace(/\/+$/, "");
    }
  }
  return normalizeMediaUri(logsDir).replace(/\/+$/, "");
}

function extractRelativeMediaPath(rawUri, convDir) {
  const norm = normalizeMediaUri(rawUri);
  if (!norm) return "";
  if (convDir && norm.toLowerCase().startsWith(convDir.toLowerCase() + "/")) {
    return norm.slice(convDir.length + 1);
  }
  const wellKnown = norm.match(/\/(\.user_uploaded\/[^/]+|\.system_generated\/logs\/media\/[^/]+)$/);
  return wellKnown ? wellKnown[1] : "";
}

export function extractRpcErrorReason(rpcErrorDetails) {
  if (!Array.isArray(rpcErrorDetails)) return "";
  for (const raw of rpcErrorDetails) {
    try {
      const parsed = typeof raw === "string" ? JSON.parse(raw) : raw;
      if (parsed?.reason) return String(parsed.reason);
    } catch {}
  }
  return "";
}

export function normalizeLsErrorStep(step, index) {
  const rawErr = step?.errorMessage?.error;
  if (!rawErr && step?.type !== "CORTEX_STEP_TYPE_ERROR_MESSAGE") return null;
  const err = rawErr || {};
  const userMessage = String(err.userErrorMessage || "").trim();
  const shortMessage = String(err.shortError || err.modelErrorMessage || "").trim();
  const text = userMessage || shortMessage || "Agent stopped with an error.";
  const errorId = String(err.errorId || "").trim();
  const errorCode = Number(err.errorCode || 0) || 0;
  const reason = extractRpcErrorReason(err.rpcErrorDetails);
  const stepIndex = step.metadata?.sourceTrajectoryStepInfo?.stepIndex ?? index;
  const isInsufficientCredits =
    reason === "INSUFFICIENT_G1_CREDITS_BALANCE" ||
    /AI credits balance is too low/i.test(text);
  return {
    index: stepIndex,
    type: "ERROR_MESSAGE",
    status: "DONE",
    source: "SYSTEM",
    text,
    errorId,
    errorCode,
    reason,
    isInsufficientCredits,
    shouldShowUser: Boolean(step?.errorMessage?.shouldShowUser ?? true),
    createdAt: String(step?.metadata?.createdAt || ""),
  };
}

function parseDurationMs(raw) {
  if (typeof raw === "number" && Number.isFinite(raw) && raw > 0) {
    return Math.round(raw < 1000 ? raw * 1000 : raw);
  }
  const str = String(raw || "").trim();
  if (!str) return 0;
  const secMatch = str.match(/^(\d+(?:\.\d+)?)s$/i);
  if (secMatch) return Math.max(0, Math.round(Number(secMatch[1]) * 1000));
  const msMatch = str.match(/^(\d+(?:\.\d+)?)ms$/i);
  if (msMatch) return Math.max(0, Math.round(Number(msMatch[1])));
  return 0;
}

function buildNormalizedStep({
  index,
  type,
  status,
  source,
  model = "",
  rawContent = "",
  rawError = "",
  thinking = "",
  thinkingDurationMs = 0,
  calls = [],
  rawMedia = [],
  convDir = "",
  createdAt = "",
  errorMeta = null,
}) {
  let stepFocus = "";
  let stepChecklist = null;
  for (const call of calls) {
    if (call?.name === "update_focus" && call.args?.focus) {
      stepFocus = String(parseMaybeJson(call.args.focus) || "");
    } else if (call?.name === "update_steps" && call.args?.steps) {
      const parsed = parseMaybeJson(call.args.steps);
      if (Array.isArray(parsed)) {
        stepChecklist = parsed
          .filter((s) => s?.title)
          .map((s) => ({ title: String(s.title), status: String(s.status || "pending") }));
      }
    }
  }

  const questions = extractQuestions(calls);
  const permissions = extractPermissions(calls);
  const tools = calls.map(summarizeToolCall).filter(Boolean);
  const bodyText = displayText(rawContent) || String(rawError || "").trim();
  const questionText = questions.length ? formatQuestions(questions) : "";
  const permissionText = permissions.length ? formatPermissions(permissions) : "";
  const toolText =
    !bodyText && !questionText && !permissionText && tools.length
      ? tools.map((t) => (t.detail ? `${t.name}: ${t.detail}` : t.name)).join(" • ")
      : "";
  const media = rawMedia
    .filter((m) => m && (m.uri || m.mime_type || m.mimeType))
    .map((m) => {
      const uri = String(m.uri || "");
      const parts = uri.split(/[\\/]/);
      const relPath = extractRelativeMediaPath(uri, convDir);
      return {
        mimeType: String(m.mime_type || m.mimeType || "image/jpeg"),
        name: parts[parts.length - 1] || "image",
        ...(relPath ? { path: relPath } : {}),
      };
    });
  const cleanThinking = String(thinking || "").trim().slice(0, 24000);
  const text =
    [bodyText, questionText, permissionText, toolText].filter(Boolean).join("\n\n") ||
    (media.length ? `${media.length} attached image(s)` : "");

  if (!text && !cleanThinking) {
    return { step: null, stepFocus, stepChecklist };
  }

  const step = {
    index,
    type,
    status,
    source,
    model,
    text,
  };
  if (createdAt) step.createdAt = createdAt;
  if (cleanThinking) step.thinking = cleanThinking;
  if (thinkingDurationMs > 0) step.thinkingDurationMs = thinkingDurationMs;
  if (media.length) step.media = media;
  if (questions.length) step.questions = questions;
  if (permissions.length) step.permissions = permissions;
  if (tools.length) step.tools = tools;
  if (stepChecklist?.length) step.checklist = stepChecklist;
  if (errorMeta) {
    if (errorMeta.errorId) step.errorId = errorMeta.errorId;
    if (errorMeta.errorCode) step.errorCode = errorMeta.errorCode;
    if (errorMeta.reason) step.reason = errorMeta.reason;
    if (errorMeta.isInsufficientCredits) step.isInsufficientCredits = true;
  }
  return { step, stepFocus, stepChecklist };
}

function parseLsToolCalls(rawToolCalls) {
  if (!Array.isArray(rawToolCalls)) return [];
  return rawToolCalls.map((tc) => {
    let args = {};
    if (typeof tc?.argumentsJson === "string" && tc.argumentsJson.trim()) {
      try {
        args = JSON.parse(tc.argumentsJson);
      } catch {
        args = {};
      }
    } else if (tc?.args && typeof tc.args === "object") {
      args = tc.args;
    }
    return { name: String(tc?.name || ""), args };
  });
}

function stripLsEnum(val, prefix) {
  const str = String(val || "");
  return str.startsWith(prefix) ? str.slice(prefix.length) : str;
}

export function normalizeLsStep(lsStep, index, { convDir = "" } = {}) {
  if (!lsStep || typeof lsStep !== "object") {
    return { step: null, stepFocus: "", stepChecklist: null };
  }
  const type = stripLsEnum(lsStep.type, "CORTEX_STEP_TYPE_");
  const status = stripLsEnum(lsStep.status, "CORTEX_STEP_STATUS_") || "DONE";
  const source = stripLsEnum(lsStep.metadata?.source, "CORTEX_STEP_SOURCE_");
  const stepIndex = lsStep.metadata?.sourceTrajectoryStepInfo?.stepIndex ?? index;
  const createdAt = String(lsStep.metadata?.createdAt || "");

  if (type === "ERROR_MESSAGE" || lsStep.errorMessage?.error) {
    const err = normalizeLsErrorStep(lsStep, stepIndex);
    if (!err) return { step: null, stepFocus: "", stepChecklist: null };
    return {
      step: {
        index: err.index,
        type: "ERROR_MESSAGE",
        status: "DONE",
        source: "SYSTEM",
        model: "",
        text: err.text,
        createdAt: err.createdAt || createdAt,
        errorId: err.errorId,
        errorCode: err.errorCode,
        reason: err.reason,
        isInsufficientCredits: err.isInsufficientCredits,
      },
      stepFocus: "",
      stepChecklist: null,
    };
  }

  if (type === "USER_INPUT") {
    const ui = lsStep.userInput || {};
    const rawContent =
      ui.userResponse ||
      (Array.isArray(ui.items) ? ui.items.map((i) => i?.text || "").join("\n") : "");
    return buildNormalizedStep({
      index: stepIndex,
      type: "USER_INPUT",
      status,
      source: source || "USER_EXPLICIT",
      rawContent,
      rawMedia: Array.isArray(ui.media) ? ui.media : [],
      convDir,
      createdAt,
    });
  }

  if (type === "PLANNER_RESPONSE") {
    const pr = lsStep.plannerResponse || {};
    const calls = parseLsToolCalls(pr.toolCalls);
    const thinking = String(pr.thinking || pr.thought || "").trim();
    const thinkingDurationMs = parseDurationMs(
      pr.thinkingDuration || pr.thoughtDuration || lsStep.metadata?.thinkingDuration
    );
    return buildNormalizedStep({
      index: stepIndex,
      type: "PLANNER_RESPONSE",
      status,
      source: source || "MODEL",
      model: String(lsStep.metadata?.modelUsage?.model || ""),
      rawContent: String(pr.modifiedResponse || pr.response || ""),
      thinking,
      thinkingDurationMs,
      calls,
      convDir,
      createdAt,
    });
  }

  if (type === "RUN_COMMAND") {
    const output = String(lsStep.runCommand?.combinedOutput?.full || "");
    if (!output) return { step: null, stepFocus: "", stepChecklist: null };
    return buildNormalizedStep({
      index: stepIndex,
      type: "GENERIC",
      status,
      source: source || "MODEL",
      rawContent: output,
      convDir,
      createdAt,
    });
  }

  if (type === "SYSTEM_MESSAGE") {
    const msg = String(lsStep.systemMessage?.message || "");
    return buildNormalizedStep({
      index: stepIndex,
      type: "SYSTEM_MESSAGE",
      status,
      source: source || "SYSTEM",
      rawContent: msg,
      convDir,
      createdAt,
    });
  }

  return { step: null, stepFocus: "", stepChecklist: null };
}

function fromJsonl(jsonlPath) {
  const effectivePath = resolveReadableJsonlPath(jsonlPath);
  const convDir = resolveConversationDir(jsonlPath);
  const lines = readFileSync(effectivePath, "utf8")
    .split(/\r?\n/)
    .filter((line) => line.trim());
  const steps = [];
  let focus = "";
  let planSteps = [];

  for (const line of lines) {
    let row;
    try {
      row = JSON.parse(line);
    } catch {
      continue;
    }
    const calls = Array.isArray(row.tool_calls) ? row.tool_calls : [];
    const { step, stepFocus, stepChecklist } = buildNormalizedStep({
      index: row.step_index,
      type: row.type,
      status: row.status,
      source: row.source,
      model: row.model || "",
      rawContent: row.content || "",
      rawError: typeof row.error === "string" ? row.error : "",
      thinking: row.thinking || "",
      thinkingDurationMs: parseDurationMs(row.thinking_duration || row.thinkingDuration),
      calls,
      rawMedia: Array.isArray(row.media) ? row.media : [],
      convDir,
      createdAt: row.created_at || "",
    });
    if (stepFocus) focus = stepFocus;
    if (stepChecklist) planSteps = stepChecklist;
    if (step) steps.push(step);
  }
  return { steps, focus, planSteps };
}

export function readTranscript(dbPath, { jsonlPath } = {}) {
  if (jsonlPath) {
    try {
      const parsed = fromJsonl(jsonlPath);
      if (parsed.steps.length > 0) {
        return {
          heuristic: false,
          source: "jsonl",
          focus: parsed.focus,
          planSteps: parsed.planSteps,
          steps: parsed.steps,
          note: "",
        };
      }
    } catch {}
  }

  const db = new DatabaseSync(dbPath, { readOnly: true });
  let rows = [];
  try {
    rows = db
      .prepare(
        "SELECT idx, step_type, status, metadata, step_payload FROM steps ORDER BY idx"
      )
      .all();
  } catch {
    rows = [];
  } finally {
    try {
      db.close();
    } catch {}
  }

  const steps = rows
    .map((row) => {
      const runs = [
        ...(row.metadata ? printableRuns(row.metadata) : []),
        ...(row.step_payload ? printableRuns(row.step_payload) : []),
      ];
      return {
        index: row.idx,
        type: row.step_type,
        status: row.status,
        text: cleanRuns(runs).join(" ").trim(),
      };
    })
    .filter((step) => step.text.length > 0);

  return {
    heuristic: true,
    source: "step-blobs",
    steps,
    note: "Text recovered heuristically from protobuf step blobs; identifiers and stack traces removed, exact fidelity not guaranteed.",
  };
}
