import { join } from "node:path";
import { normalizeLsStep } from "./transcript.js";
import { extractLiveStateFromSteps } from "./interactions.js";

const LS_STREAM_PATH = "/exa.language_server_pb.LanguageServerService/StreamAgentStateUpdates";

export function encodeConnectEnvelope(obj) {
  const json = Buffer.from(JSON.stringify(obj), "utf8");
  const hdr = Buffer.alloc(5);
  hdr[0] = 0;
  hdr.writeUInt32BE(json.length, 1);
  return Buffer.concat([hdr, json]);
}

export function consumeConnectFrames(buffer, onFrame) {
  let buf = buffer;
  while (buf.length >= 5) {
    const flags = buf[0];
    const len = buf.readUInt32BE(1);
    if (buf.length < 5 + len) break;
    const payload = buf.subarray(5, 5 + len).toString("utf8");
    buf = buf.subarray(5 + len);
    let parsed = null;
    try {
      parsed = payload ? JSON.parse(payload) : null;
    } catch {
      parsed = null;
    }
    onFrame({ flags, data: parsed });
  }
  return buf;
}

export function mapRunStatus(rawStatus, pendingInteractions = []) {
  if (Array.isArray(pendingInteractions) && pendingInteractions.length > 0) {
    return "waiting";
  }
  const upper = String(rawStatus || "").toUpperCase();
  if (upper.includes("WAITING")) return "waiting";
  if (upper.includes("RUNNING") || upper.includes("GENERATING")) return "running";
  if (upper.includes("IDLE") || upper.includes("COMPLETED")) return "idle";
  return "idle";
}

function writeSse(res, event, data) {
  if (res.writableEnded || res.destroyed) return;
  res.write(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`);
}

export function createLiveStreamManager({
  getHub,
  brainDir,
  getTaskSummary,
  getFallbackTask,
  listArtifacts,
  getQueuedMessages,
  fetchFn = fetch,
  coalesceMs = 16,
  keepaliveMs = 15000,
  idleCloseMs = 15000,
} = {}) {
  const watchers = new Map();

  function createWatcher(conversationId) {
    const clients = new Set();
    const rawSteps = [];
    const normalizedByIndex = new Map();
    const dirtyStepIndices = new Set();
    let hydrated = false;
    let rawRunStatus = "";
    let focus = "";
    let planSteps = [];
    let lastLiveState = { pendingInteractions: [], runningTasks: [], errorSteps: [], latestError: null };
    let abortCtrl = null;
    let closed = false;
    let reconnectAttempt = 0;
    let reconnectTimer = null;
    let idleTimer = null;
    let flushTimer = null;
    let stateVersion = 0;
    let emittedVersion = 0;

    const convDir = brainDir ? join(brainDir, conversationId).replace(/\\/g, "/") : "";

    function scheduleIdleCheck() {
      clearTimeout(idleTimer);
      if (clients.size === 0 && !closed) {
        idleTimer = setTimeout(() => {
          if (clients.size === 0) destroy();
        }, idleCloseMs);
        idleTimer.unref?.();
      }
    }

    function computeNeedsAttention(live) {
      return Boolean(live?.pendingInteractions?.length);
    }

    function applyUpdateFrame(payload) {
      const update = payload?.update || payload;
      if (!update || typeof update !== "object") return;
      if (update.status) rawRunStatus = String(update.status);

      const su = update.mainTrajectoryUpdate?.stepsUpdate;
      const isInitialHydration = !hydrated;
      if (su && Array.isArray(su.steps)) {
        const totalLength = Number(su.totalLength);
        if (Number.isInteger(totalLength) && totalLength >= 0 && rawSteps.length > totalLength) {
          for (let j = totalLength; j < rawSteps.length; j++) {
            normalizedByIndex.delete(j);
          }
          rawSteps.length = totalLength;
          focus = "";
          planSteps = [];
          for (const s of [...normalizedByIndex.values()].sort((a, b) => (a.index ?? 0) - (b.index ?? 0))) {
            if (s.checklist?.length) planSteps = s.checklist;
            const focusTool = s.tools?.findLast?.((t) => t.name === "update_focus")?.detail;
            if (focusTool) focus = focusTool;
          }
        }
        const indices = Array.isArray(su.indices) ? su.indices : [];
        const tailCutoff = Math.max(0, su.steps.length - 8);
        for (let i = 0; i < su.steps.length; i++) {
          const stepIndex = Number.isInteger(indices[i]) ? indices[i] : i;
          const lsStep = su.steps[i];
          rawSteps[stepIndex] = lsStep;
          const { step, stepFocus, stepChecklist } = normalizeLsStep(lsStep, stepIndex, {
            convDir,
          });
          if (stepFocus) focus = stepFocus;
          if (stepChecklist?.length) planSteps = stepChecklist;
          if (step) {
            normalizedByIndex.set(step.index, step);
            if (!isInitialHydration || step.type === "ERROR_MESSAGE" || i >= tailCutoff) {
              dirtyStepIndices.add(step.index);
            }
          } else {
            normalizedByIndex.delete(stepIndex);
          }
        }
        hydrated = true;
      }

      lastLiveState = extractLiveStateFromSteps(rawSteps);
      stateVersion++;
      scheduleFlush();
    }

    function buildOrderedSteps() {
      return [...normalizedByIndex.values()].sort((a, b) => (a.index ?? 0) - (b.index ?? 0));
    }

    async function buildFullSnapshot() {
      if (hydrated) {
        const summary = (await getTaskSummary?.(conversationId)) || {
          id: conversationId,
          title: conversationId,
          preview: "",
          steps: rawSteps.length,
          status: mapRunStatus(rawRunStatus, lastLiveState.pendingInteractions),
          needsAttention: computeNeedsAttention(lastLiveState),
          killed: false,
          modifiedAt: new Date().toISOString(),
        };
        const artifacts = (await listArtifacts?.(conversationId).catch(() => [])) || [];
        return {
          ...summary,
          status: mapRunStatus(rawRunStatus, lastLiveState.pendingInteractions),
          needsAttention: computeNeedsAttention(lastLiveState),
          steps: rawSteps.length || summary.steps,
          transcript: {
            heuristic: false,
            source: "live",
            focus,
            planSteps,
            steps: buildOrderedSteps(),
            note: "",
          },
          artifacts,
          pendingInteractions: lastLiveState.pendingInteractions,
          runningTasks: lastLiveState.runningTasks,
          latestError: lastLiveState.latestError || null,
          queuedMessages: getQueuedMessages ? getQueuedMessages(conversationId) : [],
        };
      }
      return getFallbackTask ? await getFallbackTask(conversationId, { quick: true }) : null;
    }

    function getHydratedSnapshot() {
      return hydrated ? buildFullSnapshot() : null;
    }

    function buildPatchPayload() {
      const status = mapRunStatus(rawRunStatus, lastLiveState.pendingInteractions);
      const upsertSteps = [...dirtyStepIndices]
        .sort((a, b) => a - b)
        .map((idx) => normalizedByIndex.get(idx))
        .filter(Boolean);
      dirtyStepIndices.clear();
      return {
        status,
        needsAttention: computeNeedsAttention(lastLiveState),
        totalSteps: rawSteps.length,
        focus,
        planSteps,
        pendingInteractions: lastLiveState.pendingInteractions,
        runningTasks: lastLiveState.runningTasks,
        latestError: lastLiveState.latestError || null,
        queuedMessages: getQueuedMessages ? getQueuedMessages(conversationId) : [],
        upsertSteps,
      };
    }

    function flushPatch() {
      flushTimer = null;
      if (closed || clients.size === 0) return;
      if (emittedVersion === stateVersion && dirtyStepIndices.size === 0) return;
      emittedVersion = stateVersion;
      const patch = buildPatchPayload();
      for (const res of clients) {
        writeSse(res, "patch", patch);
      }
    }

    function scheduleFlush() {
      if (flushTimer || clients.size === 0) return;
      flushTimer = setTimeout(flushPatch, coalesceMs);
      flushTimer.unref?.();
    }

    async function connectLoop() {
      while (!closed && clients.size > 0) {
        let reader = null;
        try {
          const hub = await getHub?.();
          if (!hub?.address || !hub?.token) {
            throw new Error("Antigravity IDE offline");
          }
          abortCtrl = new AbortController();
          const res = await fetchFn(`${hub.address}${LS_STREAM_PATH}`, {
            method: "POST",
            headers: {
              "content-type": "application/connect+json",
              "connect-protocol-version": "1",
              "x-codeium-csrf-token": hub.token,
            },
            body: encodeConnectEnvelope({ conversationId }),
            signal: abortCtrl.signal,
          });
          if (!res.ok || !res.body) {
            throw new Error(`StreamAgentStateUpdates HTTP ${res.status}`);
          }
          reconnectAttempt = 0;
          reader = res.body.getReader();
          let pendingBuf = Buffer.alloc(0);
          let streamErrored = false;
          while (!closed && clients.size > 0) {
            const { value, done } = await reader.read();
            if (done) break;
            pendingBuf = Buffer.concat([pendingBuf, Buffer.from(value)]);
            pendingBuf = consumeConnectFrames(pendingBuf, ({ flags, data }) => {
              if (flags === 2) {
                if (data?.error) streamErrored = true;
                return;
              }
              if (flags === 0 && data) {
                applyUpdateFrame(data);
              }
            });
            if (streamErrored) break;
          }
        } catch (err) {
          if (closed || err?.name === "AbortError") break;
        } finally {
          reader?.cancel?.().catch(() => {});
          abortCtrl = null;
        }

        if (closed || clients.size === 0) break;
        const backoff = Math.min(4000, 500 * Math.pow(2, reconnectAttempt++));
        await new Promise((resolve) => {
          reconnectTimer = setTimeout(resolve, backoff);
          reconnectTimer.unref?.();
        });
      }
    }

    function addClient(req, res) {
      clearTimeout(idleTimer);
      res.writeHead(200, {
        "content-type": "text/event-stream; charset=utf-8",
        "cache-control": "no-cache, no-transform",
        connection: "keep-alive",
        "x-accel-buffering": "no",
      });
      res.flushHeaders?.();
      res.write(": connected\n\n");
      clients.add(res);

      const wasRunning = Boolean(abortCtrl);
      if (!wasRunning && clients.size === 1) {
        connectLoop();
      }

      buildFullSnapshot()
        .then((snap) => {
          if (!res.writableEnded && !res.destroyed && snap) {
            writeSse(res, "snapshot", snap);
          }
        })
        .catch(() => {});

      const pingTimer = setInterval(() => {
        if (!res.writableEnded && !res.destroyed) {
          res.write(": ping\n\n");
        }
      }, keepaliveMs);
      pingTimer.unref?.();

      const cleanup = () => {
        clearInterval(pingTimer);
        clients.delete(res);
        scheduleIdleCheck();
      };
      req.on("close", cleanup);
      res.on("close", cleanup);
    }

    function notifyQueue() {
      if (closed || clients.size === 0) return;
      stateVersion++;
      scheduleFlush();
    }

    function destroy() {
      if (closed) return;
      closed = true;
      clearTimeout(idleTimer);
      clearTimeout(flushTimer);
      clearTimeout(reconnectTimer);
      try {
        abortCtrl?.abort();
      } catch {}
      for (const res of clients) {
        try {
          res.end();
        } catch {}
      }
      clients.clear();
      watchers.delete(conversationId);
    }

    return { addClient, notifyQueue, getHydratedSnapshot, destroy };
  }

  return {
    subscribe(conversationId, req, res) {
      let watcher = watchers.get(conversationId);
      if (!watcher) {
        watcher = createWatcher(conversationId);
        watchers.set(conversationId, watcher);
      }
      watcher.addClient(req, res);
    },
    getSnapshot(conversationId) {
      return watchers.get(conversationId)?.getHydratedSnapshot() || null;
    },
    notifyQueue(conversationId) {
      watchers.get(conversationId)?.notifyQueue();
    },
    closeAll() {
      for (const watcher of [...watchers.values()]) {
        watcher.destroy();
      }
      watchers.clear();
    },
  };
}
