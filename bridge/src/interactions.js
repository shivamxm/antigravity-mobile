import { mkdir, writeFile } from "node:fs/promises";
import { randomBytes } from "node:crypto";
import { isAbsolute, join, resolve } from "node:path";
import { pathToFileURL } from "node:url";
import { normalizeLsErrorStep } from "./transcript.js";

const LS_SERVICE = "exa.language_server_pb.LanguageServerService";

async function rpcCall(hub, method, body, { fetchFn = fetch } = {}) {
  if (!hub) {
    throw Object.assign(new Error("Antigravity IDE is not running"), {
      statusCode: 503,
      code: "IDE_OFFLINE",
    });
  }
  const res = await fetchFn(`${hub.address}/${LS_SERVICE}/${method}`, {
    method: "POST",
    headers: {
      "content-type": "application/json",
      "x-codeium-csrf-token": hub.token,
    },
    body: JSON.stringify(body),
  });
  const text = await res.text();
  let parsed = {};
  try {
    parsed = text ? JSON.parse(text) : {};
  } catch {
    throw new Error(`LS ${method} returned non-JSON (${res.status})`);
  }
  if (!res.ok) {
    throw new Error(parsed.message || `LS ${method} failed (${res.status})`);
  }
  return parsed;
}

function normalizeInteractionStep(step, index) {
  const req = step?.requestedInteraction;
  if (!req) return null;
  const trajectoryId =
    step.metadata?.sourceTrajectoryStepInfo?.trajectoryId || "";
  const stepIndex =
    step.metadata?.sourceTrajectoryStepInfo?.stepIndex ?? index;

  if (req.askQuestion) {
    const questions = (req.askQuestion.questions || []).map((q) => ({
      question: q.question || "",
      multiSelect: Boolean(q.isMultiSelect),
      options: (q.options || []).map((o) => ({
        id: String(o.id ?? ""),
        text: String(o.text ?? ""),
      })),
    }));
    return {
      kind: "askQuestion",
      trajectoryId,
      stepIndex,
      questions,
    };
  }

  if (req.permission) {
    return {
      kind: "permission",
      trajectoryId,
      stepIndex,
      actionDescription: req.permission.actionDescription || "Permission requested",
      action: req.permission.resource?.action || "",
      target: req.permission.resource?.target || "",
      shellName: req.permission.shellName || "",
      suggestedPersistPattern: req.permission.suggestedPersistPattern || "",
    };
  }

  if (req.runCommand) {
    return {
      kind: "runCommand",
      trajectoryId,
      stepIndex,
      proposedCommandLine: req.runCommand.proposedCommandLine || "",
    };
  }

  return {
    kind: "other",
    trajectoryId,
    stepIndex,
    keys: Object.keys(req),
  };
}

function buildModelGroups(models, rawGrouped = {}) {
  const groups = [];
  const emittedGroup = new Set();
  const groupKeys = Object.keys(rawGrouped || {});

  for (const m of models) {
    const matchedKey = groupKeys.find(
      (k) => m.id === k || m.id.startsWith(`${k}-`)
    );
    if (matchedKey) {
      if (emittedGroup.has(matchedKey)) continue;
      emittedGroup.add(matchedKey);
      const meta = rawGrouped[matchedKey] || {};
      const levels = Array.isArray(meta.supportedThinkingLevels)
        ? meta.supportedThinkingLevels
        : [];
      const memberModels = models.filter(
        (cand) => cand.id === matchedKey || cand.id.startsWith(`${matchedKey}-`)
      );
      const variants = [];
      for (const lvl of levels) {
        const suffix = String(lvl?.thinkingSuffix || "");
        const cand = memberModels.find((c) => c.id === `${matchedKey}-${suffix}`);
        if (cand) {
          variants.push({
            id: cand.id,
            model: cand.model,
            label: cand.label,
            thinkingSuffix: suffix,
            thinkingDisplayName: String(lvl?.thinkingDisplayName || suffix),
            disabled: cand.disabled,
            tagTitle: cand.tagTitle,
            isDefault: cand.isDefault,
          });
        }
      }
      for (const cand of memberModels) {
        if (!variants.some((v) => v.id === cand.id)) {
          variants.push({
            id: cand.id,
            model: cand.model,
            label: cand.label,
            thinkingSuffix: "",
            thinkingDisplayName: cand.label,
            disabled: cand.disabled,
            tagTitle: cand.tagTitle,
            isDefault: cand.isDefault,
          });
        }
      }
      groups.push({
        id: matchedKey,
        displayName: String(meta.displayName || variants[0]?.label || matchedKey),
        disabled: variants.every((v) => v.disabled),
        tagTitle: variants.find((v) => v.tagTitle)?.tagTitle || "",
        variants,
      });
    } else {
      groups.push({
        id: m.id,
        displayName: m.label,
        disabled: m.disabled,
        tagTitle: m.tagTitle,
        variants: [
          {
            id: m.id,
            model: m.model,
            label: m.label,
            thinkingSuffix: "",
            thinkingDisplayName: "",
            disabled: m.disabled,
            tagTitle: m.tagTitle,
            isDefault: m.isDefault,
          },
        ],
      });
    }
  }
  return groups;
}

const modelCache = new Map();
const MODEL_CACHE_TTL_MS = 60_000;

async function fetchModelConfigsCached(hub, { fetchFn = fetch } = {}) {
  const canCache = fetchFn === fetch && hub?.address;
  const cacheKey = canCache ? `${hub.address}:${hub.token || ""}` : "";
  if (canCache) {
    const hit = modelCache.get(cacheKey);
    if (hit && Date.now() - hit.at < MODEL_CACHE_TTL_MS) {
      return hit.models;
    }
  }
  const data = await rpcCall(hub, "GetCascadeModelConfigData", {}, { fetchFn });
  const configs = Array.isArray(data?.clientModelConfigs) ? data.clientModelConfigs : [];
  const models = configs.map((m) => {
    const modelEnum = String(m?.modelOrAlias?.model || m?.modelOrAlias?.alias || "");
    const id = String(m?.modelId || modelEnum);
    return {
      id,
      model: modelEnum,
      label: String(m?.label || id || modelEnum),
      disabled: Boolean(m?.disabled),
    };
  });
  if (canCache) {
    modelCache.set(cacheKey, { at: Date.now(), models });
  }
  return models;
}

export async function getAvailableModels(hub, { fetchFn = fetch } = {}) {
  const [data, quotaData] = await Promise.all([
    rpcCall(hub, "GetCascadeModelConfigData", {}, { fetchFn }),
    rpcCall(hub, "RetrieveUserQuotaSummary", {}, { fetchFn }).catch(() => null),
  ]);
  const defaultModel = String(
    data?.defaultOverrideModelConfig?.modelOrAlias?.model || ""
  );
  const configs = Array.isArray(data?.clientModelConfigs)
    ? data.clientModelConfigs
    : [];
  const models = configs.map((m) => {
    const modelEnum = String(m?.modelOrAlias?.model || m?.modelOrAlias?.alias || "");
    const id = String(m?.modelId || modelEnum);
    return {
      id,
      model: modelEnum,
      label: String(m?.label || id || modelEnum),
      disabled: Boolean(m?.disabled),
      tagTitle: String(m?.tagTitle || ""),
      remainingFraction:
        typeof m?.quotaInfo?.remainingFraction === "number"
          ? m.quotaInfo.remainingFraction
          : null,
      isDefault: Boolean(defaultModel && modelEnum === defaultModel),
    };
  });
  if (fetchFn === fetch && hub?.address) {
    modelCache.set(`${hub.address}:${hub.token || ""}`, { at: Date.now(), models });
  }
  const groups = buildModelGroups(models, data?.groupedModels || {});
  const rawUsage = quotaData?.response || {};
  const usage = {
    description: String(rawUsage.description || ""),
    groups: (Array.isArray(rawUsage.groups) ? rawUsage.groups : []).map((g) => ({
      displayName: String(g?.displayName || ""),
      description: String(g?.description || ""),
      buckets: (Array.isArray(g?.buckets) ? g.buckets : []).map((b) => ({
        bucketId: String(b?.bucketId || ""),
        window: String(b?.window || ""),
        displayName: String(b?.displayName || ""),
        description: String(b?.description || ""),
        remainingFraction:
          typeof b?.remainingFraction === "number" ? b.remainingFraction : null,
        resetTime: String(b?.resetTime || ""),
      })),
    })),
  };
  return { models, defaultModel, groups, usage };
}

export async function resolveRequestedModel(hub, modelKey, { fetchFn = fetch } = {}) {
  const key = String(modelKey || "").trim();
  if (!key) return null;
  if (/^MODEL_/i.test(key)) {
    return { id: key, model: key };
  }
  const models = await fetchModelConfigsCached(hub, { fetchFn }).catch(() => []);
  const found = models.find((m) => m.id === key || m.model === key || m.label === key);
  if (found && !found.disabled) {
    return { id: found.id, model: found.model };
  }
  return { id: key, model: "" };
}

export function extractLiveStateFromSteps(steps = []) {
  const pendingInteractions = [];
  const runningTasks = [];
  const errorSteps = [];
  const seenTaskIds = new Set();
  let lastUserIdx = -1;
  let lastPlannerReplyIdx = -1;
  let latestErrorStep = null;

  for (let i = 0; i < steps.length; i++) {
    const step = steps[i];
    if (!step) continue;
    if (step?.type === "CORTEX_STEP_TYPE_USER_INPUT") {
      lastUserIdx = i;
    } else if (
      step?.type === "CORTEX_STEP_TYPE_PLANNER_RESPONSE" &&
      String(step?.plannerResponse?.modifiedResponse || step?.plannerResponse?.response || "").trim()
    ) {
      lastPlannerReplyIdx = i;
    }

    if (step?.status === "CORTEX_STEP_STATUS_WAITING" && step.requestedInteraction) {
      const normalized = normalizeInteractionStep(step, i);
      if (normalized) pendingInteractions.push(normalized);
    } else if (
      step?.status === "CORTEX_STEP_STATUS_RUNNING" &&
      step?.taskDetails?.id &&
      !seenTaskIds.has(step.taskDetails.id)
    ) {
      seenTaskIds.add(step.taskDetails.id);
      runningTasks.push({
        id: String(step.taskDetails.id),
        title: String(step.taskDetails.title || ""),
        description: String(step.taskDetails.description || ""),
        isDaemon: Boolean(step.taskDetails.isDaemon),
        startedAt: String(
          step.taskDetails.movedToBackgroundAt || step.metadata?.createdAt || ""
        ),
      });
    } else if (step?.type === "CORTEX_STEP_TYPE_ERROR_MESSAGE" || step?.errorMessage?.error) {
      const normalizedErr = normalizeLsErrorStep(step, i);
      if (normalizedErr) {
        errorSteps.push(normalizedErr);
        latestErrorStep = { ...normalizedErr, _arrIdx: i };
      }
    }
  }

  let latestError = null;
  if (
    latestErrorStep &&
    latestErrorStep._arrIdx > lastUserIdx &&
    latestErrorStep._arrIdx > lastPlannerReplyIdx
  ) {
    latestError = {
      stepIndex: latestErrorStep.index,
      message: latestErrorStep.text,
      errorId: latestErrorStep.errorId,
      errorCode: latestErrorStep.errorCode,
      reason: latestErrorStep.reason,
      isInsufficientCredits: latestErrorStep.isInsufficientCredits,
      createdAt: latestErrorStep.createdAt,
    };
  }

  return { pendingInteractions, runningTasks, errorSteps, latestError };
}

export async function getCascadeLiveState(
  hub,
  conversationId,
  { fetchFn = fetch } = {}
) {
  const data = await rpcCall(
    hub,
    "GetCascadeTrajectorySteps",
    { cascadeId: conversationId },
    { fetchFn }
  );
  const steps = Array.isArray(data.steps) ? data.steps : [];
  return extractLiveStateFromSteps(steps);
}

export async function getPendingInteractions(
  hub,
  conversationId,
  { fetchFn = fetch } = {}
) {
  const { pendingInteractions } = await getCascadeLiveState(hub, conversationId, {
    fetchFn,
  });
  return pendingInteractions;
}

function buildAskQuestionResponses(pending, payload) {
  const rawQuestions = pending.questions || [];
  if (Array.isArray(payload.responses) && payload.responses.length > 0) {
    return rawQuestions.map((q, idx) => {
      const ans = payload.responses[idx] || {};
      const entry = {
        question: q.question,
        options: q.options,
      };
      if (Array.isArray(ans.selectedOptionIds) && ans.selectedOptionIds.length) {
        entry.selectedOptionIds = ans.selectedOptionIds.map(String);
      }
      if (ans.writeInResponse) entry.writeInResponse = String(ans.writeInResponse);
      if (ans.skipped) entry.skipped = true;
      return entry;
    });
  }

  return rawQuestions.map((q, idx) => {
    const entry = {
      question: q.question,
      options: q.options,
    };
    if (idx === 0) {
      if (Array.isArray(payload.selectedOptionIds) && payload.selectedOptionIds.length) {
        entry.selectedOptionIds = payload.selectedOptionIds.map(String);
      } else if (payload.optionId) {
        entry.selectedOptionIds = [String(payload.optionId)];
      }
      if (payload.writeInResponse) {
        entry.writeInResponse = String(payload.writeInResponse);
      }
      if (payload.skipped) entry.skipped = true;
    }
    return entry;
  });
}

export async function submitInteraction(
  hub,
  conversationId,
  payload = {},
  { fetchFn = fetch } = {}
) {
  const hasDirectTarget =
    Boolean(payload.trajectoryId) &&
    payload.stepIndex !== undefined &&
    (payload.kind === "permission" || payload.kind === "runCommand");

  let target;
  if (hasDirectTarget) {
    target = {
      kind: payload.kind,
      trajectoryId: String(payload.trajectoryId),
      stepIndex: Number(payload.stepIndex),
      proposedCommandLine: String(payload.proposedCommandLine || ""),
    };
  } else {
    const pendingList = await getPendingInteractions(hub, conversationId, { fetchFn });
    if (!pendingList.length) {
      throw Object.assign(new Error("no pending interaction for this task"), {
        statusCode: 409,
        code: "NO_PENDING_INTERACTION",
      });
    }

    target =
      pendingList.find((p) =>
        payload.stepIndex !== undefined ? p.stepIndex === Number(payload.stepIndex) : true
      ) || pendingList[0];
  }

  const interaction = {
    trajectoryId: payload.trajectoryId || target.trajectoryId,
    stepIndex: payload.stepIndex !== undefined ? Number(payload.stepIndex) : target.stepIndex,
  };

  if (target.kind === "askQuestion") {
    interaction.askQuestion = {
      responses: buildAskQuestionResponses(target, payload),
    };
  } else if (target.kind === "permission") {
    interaction.permission = {
      allow: Boolean(payload.allow),
      scope: payload.scope || "PERMISSION_SCOPE_ONCE",
    };
  } else if (target.kind === "runCommand") {
    const confirm = Boolean(payload.confirm ?? payload.allow);
    interaction.runCommand = {
      confirm,
      proposedCommandLine: target.proposedCommandLine || "",
      submittedCommandLine: payload.submittedCommandLine || target.proposedCommandLine || "",
    };
  } else {
    throw Object.assign(
      new Error(`unsupported pending interaction kind: ${target.kind}`),
      { statusCode: 400 }
    );
  }

  try {
    await rpcCall(
      hub,
      "HandleCascadeUserInteraction",
      { cascadeId: conversationId, interaction },
      { fetchFn }
    );
  } catch (err) {
    if (hasDirectTarget && /not waiting|no pending|invalid step/i.test(String(err?.message || ""))) {
      throw Object.assign(new Error("no pending interaction for this task"), {
        statusCode: 409,
        code: "NO_PENDING_INTERACTION",
      });
    }
    throw err;
  }

  return { ok: true, kind: target.kind, stepIndex: interaction.stepIndex };
}

function extForMime(mimeType) {
  const lower = String(mimeType || "").toLowerCase();
  if (lower.includes("png")) return "png";
  if (lower.includes("webp")) return "webp";
  if (lower.includes("gif")) return "gif";
  return "jpg";
}

function normalizeImageAttachments(images) {
  if (!Array.isArray(images)) return [];
  return images
    .slice(0, 4)
    .map((img) => {
      const mimeType = String(img?.mimeType || "image/jpeg");
      const rawData = String(img?.dataBase64 || img?.inlineData || "");
      const cleanedBase64 = rawData.replace(/^data:[^;]+;base64,/, "").trim();
      return { mimeType, inlineData: cleanedBase64 };
    })
    .filter((img) => img.mimeType.startsWith("image/") && img.inlineData.length > 0);
}

async function persistMediaFiles(brainDir, conversationId, media) {
  if (!brainDir || !conversationId || !media.length) return media;
  const uploadDir = join(brainDir, conversationId, ".user_uploaded");
  await mkdir(uploadDir, { recursive: true });
  const now = Date.now();
  const out = [];
  for (let i = 0; i < media.length; i++) {
    const item = media[i];
    const ext = extForMime(item.mimeType);
    const filename = `media_${now}_${randomBytes(4).toString("hex")}.${ext}`;
    const filePath = join(uploadDir, filename);
    await writeFile(filePath, Buffer.from(item.inlineData, "base64"));
    out.push({
      mimeType: item.mimeType,
      inlineData: item.inlineData,
      uri: filePath.replace(/\\/g, "/"),
    });
  }
  return out;
}

const PERMISSION_PRESETS = {
  request_review: {
    policy: "CASCADE_COMMANDS_AUTO_EXECUTION_OFF",
    enableModelAutoRun: false,
    preset: "AGENT_PERMISSION_PRESET_REQUEST_REVIEW",
    grants: { ask: ["command(*)", "unsandboxed(*)"] },
  },
  off: {
    policy: "CASCADE_COMMANDS_AUTO_EXECUTION_OFF",
    enableModelAutoRun: false,
    preset: "AGENT_PERMISSION_PRESET_REQUEST_REVIEW",
    grants: { ask: ["command(*)", "unsandboxed(*)"] },
  },
  default: {
    policy: "CASCADE_COMMANDS_AUTO_EXECUTION_PROCEED_IN_SANDBOX",
    enableModelAutoRun: false,
    preset: "AGENT_PERMISSION_PRESET_DEFAULT",
    grants: { ask: ["unsandboxed(*)"] },
  },
  sandbox: {
    policy: "CASCADE_COMMANDS_AUTO_EXECUTION_PROCEED_IN_SANDBOX",
    enableModelAutoRun: false,
    preset: "AGENT_PERMISSION_PRESET_DEFAULT",
    grants: { ask: ["unsandboxed(*)"] },
  },
  auto: {
    policy: "CASCADE_COMMANDS_AUTO_EXECUTION_AUTO",
    enableModelAutoRun: true,
    preset: "AGENT_PERMISSION_PRESET_AUTO",
    grants: {},
  },
  turbo: {
    policy: "CASCADE_COMMANDS_AUTO_EXECUTION_EAGER",
    enableModelAutoRun: true,
    preset: "AGENT_PERMISSION_PRESET_TURBO",
    grants: { allow: ["command(*)", "unsandboxed(*)"] },
  },
  eager: {
    policy: "CASCADE_COMMANDS_AUTO_EXECUTION_EAGER",
    enableModelAutoRun: true,
    preset: "AGENT_PERMISSION_PRESET_TURBO",
    grants: { allow: ["command(*)", "unsandboxed(*)"] },
  },
};

export function resolvePermissionSpec(mode) {
  const key = String(mode || "").trim().toLowerCase().replace(/[\s-]+/g, "_");
  return PERMISSION_PRESETS[key] || null;
}

export function resolvePermissionPolicy(mode) {
  return resolvePermissionSpec(mode)?.policy || "";
}

export async function sendCascadeMediaMessage(
  hub,
  conversationId,
  content,
  images,
  { brainDir, model = "", permissionMode = "", fetchFn = fetch } = {}
) {
  const normalized = normalizeImageAttachments(images);
  if (!normalized.length) {
    throw Object.assign(new Error("at least one valid image is required"), {
      statusCode: 400,
    });
  }
  const media = await persistMediaFiles(brainDir, conversationId, normalized);
  return sendCascadeMessage(hub, conversationId, content || "See attached image(s).", {
    media,
    model,
    permissionMode,
    fetchFn,
  });
}

export async function sendCascadeMessage(
  hub,
  conversationId,
  content,
  { media = [], model = "", permissionMode = "", fetchFn = fetch } = {}
) {
  const text = String(content || "").trim() || (media.length ? "See attached image(s)." : "");
  const body = {
    cascadeId: conversationId,
    items: [{ text }],
  };
  if (media.length) body.media = media;
  const plannerConfig = {};
  if (model) {
    const resolved = await resolveRequestedModel(hub, model, { fetchFn });
    if (resolved?.model) {
      plannerConfig.requestedModel = { model: resolved.model };
    }
  }
  const perm = resolvePermissionSpec(permissionMode);
  if (perm) {
    if (Object.keys(perm.grants).length > 0) {
      body.permissionsConfig = perm.grants;
    }
    plannerConfig.toolConfig = {
      permissionConfig: {
        permissionsV2: true,
        effectivePermissionPreset: perm.preset,
        effectiveGrants: perm.grants,
      },
      runCommand: {
        autoCommandConfig: {
          enableModelAutoRun: perm.enableModelAutoRun,
          autoExecutionPolicy: perm.policy,
        },
      },
    };
  }
  if (Object.keys(plannerConfig).length > 0) {
    body.cascadeConfig = { plannerConfig };
  }
  await rpcCall(hub, "SendUserCascadeMessage", body, { fetchFn });
  return { ok: true, conversationId, attached: media.length };
}

export function resolveWorkspacePath(workspace, projectsDir = "") {
  const clean = String(workspace || "").trim();
  if (!clean) return "";
  if (isAbsolute(clean) || /^[A-Za-z]:[\\/]/.test(clean)) return resolve(clean);
  if (projectsDir) return resolve(projectsDir, clean);
  return resolve(clean);
}

export async function addTrackedWorkspace(hub, workspacePath, { fetchFn = fetch } = {}) {
  if (!workspacePath) return;
  try {
    await rpcCall(hub, "AddTrackedWorkspace", { workspace: workspacePath }, { fetchFn });
  } catch {}
}

export async function startCascadeWithMedia(
  hub,
  prompt,
  images,
  { brainDir, model = "", permissionMode = "", workspace = "", projectsDir = "", fetchFn = fetch } = {}
) {
  const resolvedWs = resolveWorkspacePath(workspace, projectsDir);
  const workspaceUri = resolvedWs ? pathToFileURL(resolvedWs).href : "";
  if (resolvedWs) {
    await addTrackedWorkspace(hub, resolvedWs, { fetchFn });
  }
  const perm = resolvePermissionSpec(permissionMode);
  const startBody = { source: "CORTEX_TRAJECTORY_SOURCE_AGENT_API" };
  if (workspaceUri) startBody.workspaceUris = [workspaceUri];
  if (perm && Object.keys(perm.grants).length > 0) {
    startBody.permissionsConfig = perm.grants;
  }
  const started = await rpcCall(
    hub,
    "StartCascade",
    startBody,
    { fetchFn }
  );
  const conversationId = started?.cascadeId;
  if (!conversationId) {
    throw new Error("StartCascade returned no cascadeId");
  }
  if (Array.isArray(images) && images.length > 0) {
    await sendCascadeMediaMessage(hub, conversationId, prompt, images, {
      brainDir,
      model,
      permissionMode,
      fetchFn,
    });
  } else {
    await sendCascadeMessage(hub, conversationId, prompt, {
      model,
      permissionMode,
      fetchFn,
    });
  }
  return { conversationId };
}

export async function cancelCascade(hub, conversationId, { fetchFn = fetch } = {}) {
  await rpcCall(
    hub,
    "CancelCascadeInvocation",
    { cascadeId: conversationId },
    { fetchFn }
  );
  return { ok: true, conversationId };
}

function formatUnifiedDiffLines(lines = []) {
  const out = [];
  let added = 0;
  let removed = 0;
  for (const line of lines) {
    const t = String(line?.type || "");
    const text = String(line?.text ?? "");
    if (t.includes("ADDED")) {
      added++;
      out.push(`+ ${text}`);
    } else if (t.includes("REMOVED")) {
      removed++;
      out.push(`- ${text}`);
    } else {
      out.push(`  ${text}`);
    }
  }
  return { added, removed, diff: out.slice(0, 200).join("\n") };
}

export async function getRevertPreview(hub, conversationId, stepIndex, { fetchFn = fetch } = {}) {
  const idx = Number(stepIndex);
  if (!Number.isInteger(idx) || idx < 0) {
    throw Object.assign(new Error("valid stepIndex required"), { statusCode: 400 });
  }
  const data = await rpcCall(
    hub,
    "GetRevertPreview",
    { cascadeId: conversationId, stepIndex: idx },
    { fetchFn }
  );
  const raw = Array.isArray(data?.codeEditPreviews) ? data.codeEditPreviews : [];
  const files = raw.map((item) => {
    const uri = String(item?.fileUri || "");
    const cleanPath = uri
      .replace(/^file:\/\/\/([A-Za-z]:\/)/i, "$1")
      .replace(/^file:\/\//i, "");
    const name = cleanPath.split(/[\\/]/).pop() || cleanPath || "file";
    const { added, removed, diff } = formatUnifiedDiffLines(item?.diff?.lines || []);
    return {
      name,
      path: cleanPath,
      actionType: String(item?.actionType || ""),
      added,
      removed,
      diff,
    };
  });
  return { ok: true, stepIndex: idx, files };
}

export async function revertCascadeToStep(
  hub,
  conversationId,
  stepIndex,
  { conversationOnly = false, suppressErrorStep = false, fetchFn = fetch } = {}
) {
  const idx = Number(stepIndex);
  if (!Number.isInteger(idx) || idx < 0) {
    throw Object.assign(new Error("valid stepIndex required"), { statusCode: 400 });
  }
  let res;
  try {
    res = await rpcCall(
      hub,
      "RevertToCascadeStep",
      {
        cascadeId: conversationId,
        stepIndex: idx,
        conversationOnly: Boolean(conversationOnly),
        suppressErrorStep: Boolean(suppressErrorStep),
      },
      { fetchFn }
    );
  } catch (err) {
    if (/step_index out of bounds/i.test(String(err?.message || ""))) {
      throw Object.assign(
        new Error("Cannot revert that step right now (nothing committed after it yet)."),
        { statusCode: 409, code: "STEP_OUT_OF_BOUNDS" }
      );
    }
    throw err;
  }
  return {
    ok: true,
    conversationId,
    stepIndex: idx,
    conversationOnly: Boolean(conversationOnly),
    metadata: res?.metadata || null,
  };
}

export async function searchConversations(hub, query, { fetchFn = fetch } = {}) {
  const q = String(query || "").trim();
  if (!q) return [];
  const data = await rpcCall(hub, "SearchConversations", { query: q }, { fetchFn });
  const raw = Array.isArray(data?.results) ? data.results : [];
  return raw
    .map((item) => ({
      id: String(item?.cascadeId || ""),
      title: String(item?.title || "Untitled conversation"),
      snippet: String(item?.snippet || ""),
      lastModifiedTime: item?.lastModifiedTime || null,
      matchSource: String(item?.matchSource || ""),
      matchedStepIndex:
        typeof item?.matchedStepIndex === "number" ? item.matchedStepIndex : null,
    }))
    .filter((r) => Boolean(r.id));
}
