import { mkdir } from "node:fs/promises";
import { homedir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import QRCode from "qrcode";
import { loadConfig, lanUrls } from "./config.js";
import { createSummaryStore } from "./summaryStore.js";
import { readPinnedIdsFromAnnotations, writePinnedInAnnotation } from "./summaries.js";
import { newConversation, getMetadata } from "./agentapi.js";
import { readTranscript } from "./transcript.js";
import { listArtifacts, readArtifact, readArtifactBytes } from "./artifacts.js";
import { listContextItems } from "./context.js";
import {
  cancelCascade,
  getAvailableModels,
  getCascadeLiveState,
  getRevertPreview,
  resolveRequestedModel,
  revertCascadeToStep,
  searchConversations,
  sendCascadeMediaMessage,
  sendCascadeMessage,
  startCascadeWithMedia,
  submitInteraction,
} from "./interactions.js";
import { createMessageQueue } from "./queue.js";
import { createHeadlessManager } from "./headless.js";
import { createLiveStreamManager } from "./liveStream.js";
import { createAudioManager } from "./audio.js";
import { createVoiceCallManager } from "./voiceCall.js";
import { createTerminalManager, inferProjectDirFromSteps } from "./terminals.js";
import { startDiscoveryResponder } from "./discoveryBeacon.js";
import { createServer } from "./server.js";

const config = loadConfig();
const bridgeLogLines = [];
function recordBridgeLog(level, args) {
  const line = `[${new Date().toISOString().slice(11, 19)}] ${args.map((a) => (typeof a === "string" ? a : String(a))).join(" ")}`;
  bridgeLogLines.push(level === "error" ? `ERR ${line}` : line);
  if (bridgeLogLines.length > 200) bridgeLogLines.shift();
}
const origLog = console.log.bind(console);
const origErr = console.error.bind(console);
console.log = (...args) => {
  recordBridgeLog("info", args);
  origLog(...args);
};
console.error = (...args) => {
  recordBridgeLog("error", args);
  origErr(...args);
};
const summaries = createSummaryStore({ dbPath: config.summariesDb });
const headless = createHeadlessManager(config);

async function dispatchTaskMessage(id, content, images, model = "", permissionMode = "") {
  if (Array.isArray(images) && images.length > 0) {
    return withHubRetry((activeHub) =>
      sendCascadeMediaMessage(activeHub, id, content, images, {
        brainDir: config.brainDir,
        model,
        permissionMode,
      })
    );
  }
  return withHubRetry((activeHub) =>
    sendCascadeMessage(activeHub, id, content, { model, permissionMode })
  );
}

const queue = createMessageQueue({
  getTask: (id) => summaries.getTask(id),
  onDispatch: (id, entry) =>
    dispatchTaskMessage(id, entry.content, entry.images, entry.model, entry.permissionMode),
  logger: (error) => console.error("queue dispatch failed:", error.message),
});

const queueTimer = setInterval(() => {
  queue.flushReady().catch((error) => console.error(error.message));
}, 400);
queueTimer.unref?.();

let hub = null;
let hubCheckedAt = 0;
let cachedUserName = "";
let cachedUserHubKey = "";

async function fetchUserName(activeHub) {
  if (!activeHub) return "";
  const hubKey = `${activeHub.pid}:${activeHub.httpPort}`;
  if (cachedUserName && cachedUserHubKey === hubKey) return cachedUserName;
  try {
    const res = await fetch(
      `${activeHub.address}/exa.language_server_pb.LanguageServerService/GetUserStatus`,
      {
        method: "POST",
        headers: {
          "content-type": "application/json",
          "x-codeium-csrf-token": activeHub.token,
        },
        body: "{}",
      }
    );
    if (res.ok) {
      const data = await res.json();
      const full = data?.userStatus?.name || "";
      if (full) {
        cachedUserName = full.split(/\s+/)[0];
        cachedUserHubKey = hubKey;
      }
    }
  } catch {}
  return cachedUserName;
}

async function currentHub(force = false) {
  if (!force && hub && Date.now() - hubCheckedAt < 5000) return hub;
  hub = await headless.current();
  hubCheckedAt = Date.now();
  return hub;
}

async function requireHub(force = false) {
  const activeHub = await currentHub(force);
  if (activeHub) return activeHub;
  const started = await headless.getOrStart();
  if (started) {
    hub = started;
    hubCheckedAt = Date.now();
    return started;
  }
  throw Object.assign(new Error("Antigravity IDE is not running"), {
    statusCode: 503,
    code: "IDE_OFFLINE",
  });
}

async function withHubRetry(fn) {
  const activeHub = await requireHub(false);
  try {
    return await fn(activeHub);
  } catch (error) {
    const freshHub = await currentHub(true);
    if (!freshHub || freshHub.httpPort === activeHub.httpPort) throw error;
    return fn(freshHub);
  }
}

const deps = {
  async hubInfo() {
    const activeHub = await currentHub();
    if (!activeHub) return null;
    const userName = await fetchUserName(activeHub);
    return {
      pid: activeHub.pid,
      httpPort: activeHub.httpPort,
      version: activeHub.version,
      headless: Boolean(activeHub.headless),
      userName,
    };
  },
  async pairingInfo() {
    const urls = lanUrls(config.port);
    const primaryUrl = urls[0] || `http://127.0.0.1:${config.port}`;
    const pairingUri = `agy://pair?url=${encodeURIComponent(primaryUrl)}&token=${encodeURIComponent(config.token)}`;
    const qrSvg = await QRCode.toString(pairingUri, { type: "svg", margin: 1 });
    return {
      token: config.token,
      urls,
      primaryUrl,
      pairingUri,
      qrSvg,
    };
  },
  async getModels() {
    const activeHub = await currentHub(true).catch(() => null);
    if (!activeHub) {
      return { models: [], defaultModel: "", groups: [], usage: { description: "", groups: [] } };
    }
    return getAvailableModels(activeHub).catch(() => ({
      models: [],
      defaultModel: "",
      groups: [],
      usage: { description: "", groups: [] },
    }));
  },
  getContext(query) {
    const appData = process.env.APPDATA || "";
    const stateDbPath = appData ? join(appData, "Antigravity", "User", "globalStorage", "state.vscdb") : "";
    const playgroundDir = join(homedir(), ".gemini", "antigravity", "playground");
    return listContextItems({
      projectsDir: config.projectsDir,
      workflowsDir: config.workflowsDir,
      stateDbPath,
      playgroundDir,
      extraProjects: summaries.listWorkspaces(60),
      query,
    });
  },
  async createProject(body) {
    const rawName = String(body?.name || "").trim();
    if (!rawName || /[\\/:*?"<>|]/.test(rawName) || rawName === "." || rawName === "..") {
      throw Object.assign(new Error("valid project name required"), { statusCode: 400 });
    }
    const baseDir = config.projectsDir || join(homedir(), "projects");
    const target = join(baseDir, rawName);
    await mkdir(target, { recursive: true });
    return {
      name: rawName,
      path: rawName,
      absolutePath: target,
    };
  },
  async listTasks(limit) {
    const annotationsDir = join(homedir(), ".gemini", "antigravity", "annotations");
    const [tasks, diskPinnedIds, activeHub] = await Promise.all([
      Promise.resolve(summaries.listTasks(limit)),
      readPinnedIdsFromAnnotations(annotationsDir),
      currentHub(false).catch(() => null),
    ]);
    if (!activeHub) {
      return tasks.map((t) => ({ ...t, pinned: diskPinnedIds.has(t.id) }));
    }
    const active = tasks.filter((t) => t.status !== "idle");
    const liveMap = new Map();
    const [trajData] = await Promise.all([
      fetch(`${activeHub.address}/exa.language_server_pb.LanguageServerService/GetAllCascadeTrajectories`, {
        method: "POST",
        headers: {
          "x-codeium-csrf-token": activeHub.token,
          "content-type": "application/json",
        },
        body: "{}",
      })
        .then((r) => (r.ok ? r.json() : null))
        .catch(() => null),
      ...active.slice(0, 6).map(async (t) => {
        const live = await getCascadeLiveState(activeHub, t.id).catch(() => null);
        if (live) liveMap.set(t.id, live);
      }),
    ]);
    const trajSummaries = trajData?.trajectorySummaries || {};
    return tasks.map((t) => {
      const live = liveMap.get(t.id);
      const liveAnn = trajSummaries?.[t.id]?.annotations;
      const pinned = liveAnn ? Boolean(liveAnn.pinned) : diskPinnedIds.has(t.id);
      const hasPending = live ? Boolean(live.pendingInteractions?.length) : false;
      return {
        ...t,
        pinned,
        status: hasPending ? "waiting" : t.status,
        needsAttention: hasPending,
      };
    });
  },
  async setTaskPinned(id, pinned) {
    const activeHub = await currentHub(false).catch(() => null);
    if (!activeHub) {
      const annotationsDir = join(homedir(), ".gemini", "antigravity", "annotations");
      await writePinnedInAnnotation(annotationsDir, id, Boolean(pinned));
      return { ok: true, pinned: Boolean(pinned) };
    }
    const res = await fetch(
      `${activeHub.address}/exa.language_server_pb.LanguageServerService/UpdateConversationAnnotations`,
      {
        method: "POST",
        headers: {
          "x-codeium-csrf-token": activeHub.token,
          "content-type": "application/json",
        },
        body: JSON.stringify({
          cascadeId: id,
          annotations: { pinned: Boolean(pinned) },
          mergeAnnotations: true,
        }),
      }
    );
    if (!res.ok) {
      throw Object.assign(new Error(`failed to update pin (${res.status})`), { statusCode: 502 });
    }
    return { ok: true, pinned: Boolean(pinned) };
  },
  async searchTasks(query) {
    const q = String(query || "").trim();
    if (!q) return [];
    return withHubRetry((activeHub) => searchConversations(activeHub, q)).catch(() => []);
  },
  async getTask(id, opts = {}) {
    if (!opts.quick) {
      const liveSnap = await liveStream.getSnapshot(id);
      if (liveSnap) return liveSnap;
    }
    const task = summaries.getTask(id);
    if (!task) return null;
    let transcript = null;
    try {
      transcript = readTranscript(join(config.conversationsDir, `${id}.db`), {
        jsonlPath: join(
          config.brainDir,
          id,
          ".system_generated",
          "logs",
          "transcript.jsonl"
        ),
      });
    } catch {}
    const activeHub = opts.quick ? null : await currentHub().catch(() => null);
    const [artifacts, liveState] = await Promise.all([
      listArtifacts(config.brainDir, id).catch(() => []),
      activeHub
        ? getCascadeLiveState(activeHub, id).catch(() => ({
            pendingInteractions: [],
            runningTasks: [],
            errorSteps: [],
            latestError: null,
          }))
        : Promise.resolve({
            pendingInteractions: [],
            runningTasks: [],
            errorSteps: [],
            latestError: null,
          }),
    ]);
    if (transcript && Array.isArray(transcript.steps) && liveState.errorSteps?.length) {
      const byIndex = new Map(transcript.steps.map((s) => [s.index, s]));
      for (const errStep of liveState.errorSteps) {
        const existing = byIndex.get(errStep.index);
        if (existing) {
          existing.errorId = existing.errorId || errStep.errorId;
          existing.reason = existing.reason || errStep.reason;
          existing.errorCode = existing.errorCode || errStep.errorCode;
          existing.isInsufficientCredits =
            existing.isInsufficientCredits || errStep.isInsufficientCredits;
        } else {
          transcript.steps.push(errStep);
        }
      }
      transcript.steps.sort((a, b) => (a.index ?? 0) - (b.index ?? 0));
    }
    return {
      ...task,
      transcript,
      artifacts,
      pendingInteractions: liveState.pendingInteractions,
      runningTasks: liveState.runningTasks,
      latestError: liveState.latestError || null,
      queuedMessages: queue.list(id),
    };
  },
  listArtifacts(id) {
    return listArtifacts(config.brainDir, id);
  },
  async readArtifact(id, name) {
    try {
      return await readArtifact(config.brainDir, id, name);
    } catch (error) {
      if (error.code === "ENOENT") return null;
      throw error;
    }
  },
  async readMedia(id, name) {
    try {
      return await readArtifactBytes(config.brainDir, id, name);
    } catch (error) {
      if (error.code === "ENOENT") return null;
      throw error;
    }
  },
  getTaskMetadata(id) {
    return withHubRetry((activeHub) =>
      getMetadata(id, { hub: activeHub, exePath: config.exePath })
    );
  },
  async startTask(body) {
    const activeHub = await requireHub(true);
    const hasImages = Array.isArray(body.images) && body.images.length > 0;
    if (hasImages || body.workspace || body.permissionMode) {
      let model = body.model || "";
      if (!model) {
        const cat = await getAvailableModels(activeHub).catch(() => null);
        model = cat?.defaultModel || cat?.models?.find((m) => !m.disabled && m.model)?.model || "";
      }
      return startCascadeWithMedia(activeHub, body.prompt || "", body.images || [], {
        brainDir: config.brainDir,
        model,
        permissionMode: body.permissionMode || "",
        workspace: body.workspace || "",
        projectsDir: config.projectsDir,
      });
    }
    const resolved = body.model
      ? await resolveRequestedModel(activeHub, body.model).catch(() => null)
      : null;
    return newConversation(
      body.prompt,
      { hub: activeHub, exePath: config.exePath },
      { model: resolved?.id || body.model, title: body.title }
    );
  },
  sendMessage(id, content, images, model, permissionMode) {
    return dispatchTaskMessage(id, content, images, model, permissionMode);
  },
  submitInteraction(id, body) {
    return withHubRetry((activeHub) => submitInteraction(activeHub, id, body));
  },
  abortTask(id) {
    return withHubRetry((activeHub) => cancelCascade(activeHub, id));
  },
  getRevertPreview(id, stepIndex) {
    return withHubRetry((activeHub) => getRevertPreview(activeHub, id, stepIndex));
  },
  revertTask(id, body = {}) {
    return withHubRetry((activeHub) =>
      revertCascadeToStep(activeHub, id, body.stepIndex, {
        conversationOnly: Boolean(body.conversationOnly),
        suppressErrorStep: Boolean(body.suppressErrorStep),
      })
    );
  },
  subscribeTaskEvents(id, req, res) {
    liveStream.subscribe(id, req, res);
  },
  enqueueMessage(id, body) {
    const item = queue.enqueue(id, body);
    liveStream.notifyQueue(id);
    return item;
  },
  async sendQueuedNow(id, msgId) {
    const res = await queue.sendNow(id, msgId);
    liveStream.notifyQueue(id);
    return res;
  },
  updateQueuedMessage(id, msgId, content) {
    const res = queue.update(id, msgId, content);
    liveStream.notifyQueue(id);
    return res;
  },
  deleteQueuedMessage(id, msgId) {
    const res = queue.remove(id, msgId);
    liveStream.notifyQueue(id);
    return res;
  },
  createAudioSession(body) {
    return audio.createSession(body);
  },
  pushAudioChunk(id, body) {
    return audio.pushChunk(id, body);
  },
  endAudioSession(id, body) {
    return audio.endSession(id, body);
  },
  cancelAudioSession(id) {
    return audio.cancelSession(id);
  },
  subscribeAudioEvents(id, req, res) {
    audio.subscribe(id, req, res);
  },
  handleVoiceUpgrade(id, req, socket, head, voice) {
    voiceCall.handleUpgrade(id, req, socket, head, voice);
  },
  listTerminals() {
    return terminals.list();
  },
  listHostProcesses() {
    return terminals.listHostProcesses();
  },
  killHostProcess(pid) {
    return terminals.killHostProcess(pid);
  },
  getBridgeLogs() {
    return { text: bridgeLogLines.join("\n"), count: bridgeLogLines.length };
  },
  async createTerminal(body) {
    let cwd = String(body?.cwd || "").trim();
    const conversationId = String(body?.conversationId || "").trim();
    if (!cwd && conversationId) {
      const activeHub = await currentHub(false).catch(() => null);
      if (activeHub) {
        try {
          const res = await fetch(`${activeHub.address}/exa.language_server_pb.LanguageServerService/GetAllCascadeTrajectories`, {
            method: "POST",
            headers: {
              "x-codeium-csrf-token": activeHub.token,
              "content-type": "application/json",
            },
            body: "{}",
          });
          if (res.ok) {
            const data = await res.json();
            const wsUri = data?.trajectorySummaries?.[conversationId]?.workspaces?.[0]?.workspaceFolderAbsoluteUri || "";
            if (wsUri.startsWith("file://")) {
              cwd = fileURLToPath(wsUri);
            }
          }
        } catch {}
      }
      if (!cwd) {
        try {
          const task = await deps.getTask(conversationId, { quick: true });
          const steps = task?.transcript?.steps || task?.steps || [];
          cwd = inferProjectDirFromSteps(steps, config.projectsDir || join(homedir(), "projects"));
        } catch {}
      }
    }
    return terminals.create({ ...body, cwd });
  },
  getTerminal(id, opts) {
    return terminals.get(id, opts);
  },
  sendTerminalInput(id, body) {
    return terminals.sendInput(id, body);
  },
  closeTerminal(id) {
    return terminals.close(id);
  },
};

const terminals = createTerminalManager({
  defaultCwd: homedir(),
  logger: (error) => console.error("terminal:", error?.message || error),
});

const audio = createAudioManager({
  getHub: () => requireHub(false),
});

const voiceCall = createVoiceCallManager({
  getHub: () => requireHub(true),
  logger: (error) => console.error("voice:", error?.message || error),
});

const liveStream = createLiveStreamManager({
  getHub: () => currentHub(false),
  brainDir: config.brainDir,
  getTaskSummary: (id) => summaries.getTask(id),
  getFallbackTask: (id, opts) => deps.getTask(id, opts),
  listArtifacts: (id) => deps.listArtifacts(id),
  getQueuedMessages: (id) => queue.list(id),
});

const server = createServer({
  token: config.token,
  deps,
  logger: (error) => console.error(error.message),
});

let initialHub = await currentHub(true);
let startupNote = "";
if (!initialHub && config.headlessEnabled) {
  try {
    initialHub = await headless.getOrStart();
    hub = initialHub;
    hubCheckedAt = Date.now();
  } catch (error) {
    startupNote = error.message;
  }
}

let discoveryResponder = null;

server.listen(config.port, config.host, async () => {
  console.log(`agy-remote listening on http://${config.host}:${config.port}`);
  if (config.host === "0.0.0.0") {
    discoveryResponder = await startDiscoveryResponder({
      port: config.port,
      discoveryPort: config.port + 1,
      getUrls: () => lanUrls(config.port),
      token: config.token,
      logger: (error) => console.error(error.message),
    }).catch(() => null);
    for (const url of lanUrls(config.port)) {
      console.log(`lan: ${url}`);
    }
    try {
      const pair = await deps.pairingInfo();
      const termQr = await QRCode.toString(pair.pairingUri, {
        type: "terminal",
        small: true,
      });
      console.log(`pair URL: ${pair.primaryUrl}`);
      console.log(termQr);
    } catch {}
  }
  console.log(`token: ${config.token}`);
  if (initialHub) {
    const mode = initialHub.headless ? "headless" : "attached";
    console.log(`${mode}: pid ${initialHub.pid} at ${initialHub.address}`);
  } else {
    console.log(
      startupNote
        ? `offline: ${startupNote}`
        : "attached: none (open Antigravity or run 'npm run login' for headless mode)"
    );
  }
});

for (const sig of ["SIGINT", "SIGTERM"]) {
  process.on(sig, () => {
    terminals.closeAll();
    voiceCall.closeAll();
    audio.closeAll();
    liveStream.closeAll();
    discoveryResponder?.close();
    headless.stop();
    server.close(() => process.exit(0));
  });
}

