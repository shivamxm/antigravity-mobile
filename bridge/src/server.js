import http from "node:http";
import { readFile } from "node:fs/promises";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

const defaultPublicDir = fileURLToPath(new URL("../public", import.meta.url));

const STATIC_ASSETS = new Map([
  ["/", { file: "index.html", type: "text/html; charset=utf-8" }],
  ["/index.html", { file: "index.html", type: "text/html; charset=utf-8" }],
  ["/styles.css", { file: "styles.css", type: "text/css; charset=utf-8" }],
  ["/app.js", { file: "app.js", type: "text/javascript; charset=utf-8" }],
  [
    "/manifest.webmanifest",
    { file: "manifest.webmanifest", type: "application/manifest+json; charset=utf-8" },
  ],
  ["/sw.js", { file: "sw.js", type: "text/javascript; charset=utf-8" }],
  ["/icon.svg", { file: "icon.svg", type: "image/svg+xml" }],
]);

function readBody(req, { limit = 20 * 1024 * 1024 } = {}) {
  return new Promise((resolvePromise, reject) => {
    let size = 0;
    const chunks = [];
    req.on("data", (chunk) => {
      size += chunk.length;
      if (size > limit) {
        reject(new Error("request body too large"));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on("end", () => resolvePromise(Buffer.concat(chunks).toString("utf8")));
    req.on("error", reject);
  });
}

async function readJsonBody(req) {
  const raw = await readBody(req);
  if (!raw) return {};
  try {
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
      throw Object.assign(new Error("JSON body must be an object"), { statusCode: 400 });
    }
    return parsed;
  } catch (error) {
    if (error.statusCode) throw error;
    throw Object.assign(new Error("invalid JSON body"), { statusCode: 400 });
  }
}

export function createServer({
  token,
  deps,
  publicDir = defaultPublicDir,
  logger = () => {},
}) {
  const server = http.createServer(async (req, res) => {
    const send = (status, payload) => {
      res.writeHead(status, { "content-type": "application/json" });
      res.end(JSON.stringify(payload));
    };

    try {
      const url = new URL(req.url, "http://localhost");

      if (req.method === "GET" && STATIC_ASSETS.has(url.pathname)) {
        const asset = STATIC_ASSETS.get(url.pathname);
        const body = await readFile(join(publicDir, asset.file));
        res.writeHead(200, { "content-type": asset.type });
        res.end(body);
        return;
      }

      if (req.method === "GET" && url.pathname === "/health") {
        const hub = deps.hubInfo ? await deps.hubInfo() : null;
        return send(200, { ok: true, hub });
      }

      const authorization = req.headers.authorization || "";
      const supplied = authorization.startsWith("Bearer ")
        ? authorization.slice(7)
        : req.headers["x-agy-token"];
      if (supplied !== token) return send(401, { error: "unauthorized" });

      if (req.method === "GET" && url.pathname === "/pairing" && deps.pairingInfo) {
        return send(200, await deps.pairingInfo());
      }

      if (req.method === "GET" && url.pathname === "/models" && deps.getModels) {
        return send(200, await deps.getModels());
      }

      if (req.method === "GET" && url.pathname === "/context" && deps.getContext) {
        const q = url.searchParams.get("q") || "";
        return send(200, await deps.getContext(q));
      }

      if (req.method === "POST" && url.pathname === "/projects" && deps.createProject) {
        const body = await readJsonBody(req);
        return send(201, { project: await deps.createProject(body) });
      }

      if (req.method === "GET" && url.pathname === "/tasks") {
        const limit = Number(url.searchParams.get("limit") || 20);
        return send(200, { tasks: await deps.listTasks(limit) });
      }

      if (req.method === "GET" && url.pathname === "/tasks/search") {
        const q = String(url.searchParams.get("q") || "").trim();
        const results = q && deps.searchTasks ? await deps.searchTasks(q) : [];
        return send(200, { query: q, results });
      }

      const taskMatch = url.pathname.match(/^\/tasks\/([^/]+)$/);
      if (req.method === "GET" && taskMatch) {
        const task = await deps.getTask(decodeURIComponent(taskMatch[1]));
        if (!task) return send(404, { error: "task not found" });
        return send(200, task);
      }

      const eventsMatch = url.pathname.match(/^\/tasks\/([^/]+)\/events$/);
      if (req.method === "GET" && eventsMatch && deps.subscribeTaskEvents) {
        deps.subscribeTaskEvents(decodeURIComponent(eventsMatch[1]), req, res);
        return;
      }

      const metaMatch = url.pathname.match(/^\/tasks\/([^/]+)\/metadata$/);
      if (req.method === "GET" && metaMatch && deps.getTaskMetadata) {
        const metadata = await deps.getTaskMetadata(decodeURIComponent(metaMatch[1]));
        return send(200, { metadata });
      }

      const artifactListMatch = url.pathname.match(/^\/tasks\/([^/]+)\/artifacts$/);
      if (req.method === "GET" && artifactListMatch) {
        const artifacts = await deps.listArtifacts(
          decodeURIComponent(artifactListMatch[1])
        );
        return send(200, { artifacts });
      }

      const artifactMatch = url.pathname.match(/^\/tasks\/([^/]+)\/artifacts\/(.+)$/);
      if (req.method === "GET" && artifactMatch) {
        const artifact = await deps.readArtifact(
          decodeURIComponent(artifactMatch[1]),
          decodeURIComponent(artifactMatch[2])
        );
        if (!artifact) return send(404, { error: "artifact not found" });
        return send(200, artifact);
      }

      const mediaMatch = url.pathname.match(/^\/tasks\/([^/]+)\/media\/(.+)$/);
      if (req.method === "GET" && mediaMatch && deps.readMedia) {
        const mediaFile = await deps.readMedia(
          decodeURIComponent(mediaMatch[1]),
          decodeURIComponent(mediaMatch[2])
        );
        if (!mediaFile) return send(404, { error: "media not found" });
        res.writeHead(200, {
          "content-type": mediaFile.mimeType || "application/octet-stream",
          "content-length": mediaFile.bytes.length,
          "cache-control": "private, max-age=3600",
        });
        res.end(mediaFile.bytes);
        return;
      }

      if (req.method === "POST" && url.pathname === "/tasks") {
        const body = await readJsonBody(req);
        const hasImages = Array.isArray(body.images) && body.images.length > 0;
        if (!body.prompt && !hasImages) return send(400, { error: "prompt required" });
        return send(201, await deps.startTask(body));
      }

      const messageMatch = url.pathname.match(/^\/tasks\/([^/]+)\/messages$/);
      if (req.method === "POST" && messageMatch) {
        const body = await readJsonBody(req);
        const hasImages = Array.isArray(body.images) && body.images.length > 0;
        if (!body.content && !hasImages) return send(400, { error: "content required" });
        const result = await deps.sendMessage(
          decodeURIComponent(messageMatch[1]),
          body.content || "",
          body.images,
          body.model || "",
          body.permissionMode || ""
        );
        return send(201, result);
      }

      const interactionMatch = url.pathname.match(/^\/tasks\/([^/]+)\/interactions$/);
      if (req.method === "POST" && interactionMatch && deps.submitInteraction) {
        const body = await readJsonBody(req);
        const result = await deps.submitInteraction(
          decodeURIComponent(interactionMatch[1]),
          body
        );
        return send(200, result);
      }

      const abortMatch = url.pathname.match(/^\/tasks\/([^/]+)\/abort$/);
      if (req.method === "POST" && abortMatch && deps.abortTask) {
        const result = await deps.abortTask(decodeURIComponent(abortMatch[1]));
        return send(200, result);
      }

      const revertPreviewMatch = url.pathname.match(/^\/tasks\/([^/]+)\/revert-preview$/);
      if (req.method === "GET" && revertPreviewMatch && deps.getRevertPreview) {
        const stepIndex = url.searchParams.get("stepIndex");
        const result = await deps.getRevertPreview(
          decodeURIComponent(revertPreviewMatch[1]),
          stepIndex
        );
        return send(200, result);
      }

      const revertMatch = url.pathname.match(/^\/tasks\/([^/]+)\/revert$/);
      if (req.method === "POST" && revertMatch && deps.revertTask) {
        const body = await readJsonBody(req);
        const result = await deps.revertTask(decodeURIComponent(revertMatch[1]), body);
        return send(200, result);
      }

      const pinMatch = url.pathname.match(/^\/tasks\/([^/]+)\/pin$/);
      if (req.method === "POST" && pinMatch && deps.setTaskPinned) {
        const body = await readJsonBody(req);
        return send(200, await deps.setTaskPinned(decodeURIComponent(pinMatch[1]), body.pinned));
      }

      const queueMatch = url.pathname.match(/^\/tasks\/([^/]+)\/queue$/);
      if (req.method === "POST" && queueMatch && deps.enqueueMessage) {
        const body = await readJsonBody(req);
        const result = await deps.enqueueMessage(decodeURIComponent(queueMatch[1]), body);
        return send(201, result);
      }

      const queueSendMatch = url.pathname.match(/^\/tasks\/([^/]+)\/queue\/([^/]+)\/send$/);
      if (req.method === "POST" && queueSendMatch && deps.sendQueuedNow) {
        const result = await deps.sendQueuedNow(
          decodeURIComponent(queueSendMatch[1]),
          decodeURIComponent(queueSendMatch[2])
        );
        if (!result) return send(404, { error: "queued message not found" });
        return send(200, result);
      }

      const queueItemMatch = url.pathname.match(/^\/tasks\/([^/]+)\/queue\/([^/]+)$/);
      if ((req.method === "PATCH" || req.method === "PUT") && queueItemMatch && deps.updateQueuedMessage) {
        const body = await readJsonBody(req);
        const result = await deps.updateQueuedMessage(
          decodeURIComponent(queueItemMatch[1]),
          decodeURIComponent(queueItemMatch[2]),
          body.content
        );
        if (!result) return send(404, { error: "queued message not found" });
        return send(200, result);
      }
      if (req.method === "DELETE" && queueItemMatch && deps.deleteQueuedMessage) {
        const deleted = await deps.deleteQueuedMessage(
          decodeURIComponent(queueItemMatch[1]),
          decodeURIComponent(queueItemMatch[2])
        );
        if (!deleted) return send(404, { error: "queued message not found" });
        return send(200, { ok: true });
      }

      if (req.method === "POST" && url.pathname === "/audio/sessions" && deps.createAudioSession) {
        const body = await readJsonBody(req);
        return send(201, deps.createAudioSession(body));
      }

      const audioEventsMatch = url.pathname.match(/^\/audio\/sessions\/([^/]+)\/events$/);
      if (req.method === "GET" && audioEventsMatch && deps.subscribeAudioEvents) {
        deps.subscribeAudioEvents(decodeURIComponent(audioEventsMatch[1]), req, res);
        return;
      }

      const audioChunksMatch = url.pathname.match(/^\/audio\/sessions\/([^/]+)\/chunks$/);
      if (req.method === "POST" && audioChunksMatch && deps.pushAudioChunk) {
        const body = await readJsonBody(req);
        return send(200, deps.pushAudioChunk(decodeURIComponent(audioChunksMatch[1]), body));
      }

      const audioEndMatch = url.pathname.match(/^\/audio\/sessions\/([^/]+)\/end$/);
      if (req.method === "POST" && audioEndMatch && deps.endAudioSession) {
        const body = await readJsonBody(req);
        return send(200, await deps.endAudioSession(decodeURIComponent(audioEndMatch[1]), body));
      }

      const audioCancelMatch = url.pathname.match(/^\/audio\/sessions\/([^/]+)$/);
      if (req.method === "DELETE" && audioCancelMatch && deps.cancelAudioSession) {
        return send(200, deps.cancelAudioSession(decodeURIComponent(audioCancelMatch[1])));
      }

      if (req.method === "GET" && url.pathname === "/terminals" && deps.listTerminals) {
        const [terms, hostProcesses] = await Promise.all([
          Promise.resolve(deps.listTerminals()),
          deps.listHostProcesses ? Promise.resolve(deps.listHostProcesses()).catch(() => []) : Promise.resolve([]),
        ]);
        return send(200, { terminals: terms, hostProcesses });
      }

      if (req.method === "POST" && url.pathname === "/terminals" && deps.createTerminal) {
        const body = await readJsonBody(req);
        return send(201, { terminal: await deps.createTerminal(body) });
      }

      const hostProcMatch = url.pathname.match(/^\/terminals\/process\/(\d+)$/);
      if (req.method === "DELETE" && hostProcMatch && deps.killHostProcess) {
        const ok = deps.killHostProcess(Number(hostProcMatch[1]));
        if (!ok) return send(400, { error: "cannot stop process" });
        return send(200, { ok: true });
      }

      if (req.method === "GET" && url.pathname === "/terminals/logs/bridge" && deps.getBridgeLogs) {
        return send(200, deps.getBridgeLogs());
      }

      const terminalInputMatch = url.pathname.match(/^\/terminals\/([^/]+)\/input$/);
      if (req.method === "POST" && terminalInputMatch && deps.sendTerminalInput) {
        const body = await readJsonBody(req);
        return send(200, deps.sendTerminalInput(decodeURIComponent(terminalInputMatch[1]), body));
      }

      const terminalMatch = url.pathname.match(/^\/terminals\/([^/]+)$/);
      if (req.method === "GET" && terminalMatch && deps.getTerminal) {
        const since = Number(url.searchParams.get("since") || 0);
        const snap = deps.getTerminal(decodeURIComponent(terminalMatch[1]), { since });
        if (!snap) return send(404, { error: "terminal not found" });
        return send(200, snap);
      }
      if (req.method === "DELETE" && terminalMatch && deps.closeTerminal) {
        const closed = deps.closeTerminal(decodeURIComponent(terminalMatch[1]));
        if (!closed) return send(404, { error: "terminal not found" });
        return send(200, { ok: true });
      }

      return send(404, { error: "not found" });
    } catch (error) {
      logger(error);
      const body = error.code ? { error: error.message, code: error.code } : { error: error.message };
      return send(error.statusCode || 500, body);
    }
  });

  server.on("upgrade", (req, socket, head) => {
    try {
      const url = new URL(req.url || "/", "http://127.0.0.1");
      const auth = req.headers.authorization || "";
      const queryTok = url.searchParams.get("token") || "";
      const okAuth = !token || auth === `Bearer ${token}` || queryTok === token;
      if (!okAuth) {
        socket.write("HTTP/1.1 401 Unauthorized\r\nConnection: close\r\n\r\n");
        socket.destroy();
        return;
      }
      const voiceMatch = url.pathname.match(/^\/tasks\/([^/]+)\/voice$/);
      if (voiceMatch && deps.handleVoiceUpgrade) {
        const voice = url.searchParams.get("voice") || "";
        deps.handleVoiceUpgrade(decodeURIComponent(voiceMatch[1]), req, socket, head, voice);
        return;
      }
      socket.write("HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n");
      socket.destroy();
    } catch {
      try {
        socket.destroy();
      } catch {}
    }
  });

  return server;
}
