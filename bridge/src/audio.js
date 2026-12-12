import { randomUUID } from "node:crypto";
import { consumeConnectFrames, encodeConnectEnvelope } from "./liveStream.js";

const LS_SERVICE = "exa.language_server_pb.LanguageServerService";

function writeSse(res, event, data) {
  if (!res || res.writableEnded || res.destroyed) return;
  res.write(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`);
}

export function createAudioManager({
  getHub,
  fetchFn = fetch,
  sessionTimeoutMs = 120000,
  readyTimeoutMs = 12000,
  completeTimeoutMs = 8000,
} = {}) {
  const sessions = new Map();

  function getSessionOrThrow(id) {
    const s = sessions.get(id);
    if (!s) {
      throw Object.assign(new Error("Audio session not found"), {
        statusCode: 404,
        code: "AUDIO_SESSION_NOT_FOUND",
      });
    }
    return s;
  }

  function createSession({
    cascadeId = "",
    preCursorText = "",
    postCursorText = "",
    mimeType = "audio/pcm;rate=16000",
    languageCodes = ["en-US"],
    continuous = false,
  } = {}) {
    const id = randomUUID();
    const clients = new Set();
    const eventLog = [];
    const pendingChunks = [];
    let lsSessionId = "";
    let flushing = false;
    let ended = false;
    let completed = false;
    let closed = false;
    let errorMsg = "";
    let hubRef = null;
    const abortCtrl = new AbortController();

    let resolveReady;
    let rejectReady;
    const readyPromise = new Promise((res, rej) => {
      resolveReady = res;
      rejectReady = rej;
    });
    readyPromise.catch(() => {});

    let resolveComplete;
    const completePromise = new Promise((res) => {
      resolveComplete = res;
    });

    const expiryTimer = setTimeout(() => {
      destroy();
    }, sessionTimeoutMs);
    expiryTimer.unref?.();

    function emit(event, data) {
      eventLog.push({ event, data });
      for (const res of clients) {
        writeSse(res, event, data);
      }
    }

    function finishAll(errText = "") {
      if (completed || closed) return;
      completed = true;
      if (errText && !errorMsg) {
        errorMsg = errText;
        emit("error", { error: errText });
        rejectReady?.(new Error(errText));
      } else {
        emit("complete", { ok: true });
      }
      resolveComplete();
      for (const res of clients) {
        try {
          if (!res.writableEnded) res.end();
        } catch {}
      }
      clients.clear();
      setTimeout(() => {
        sessions.delete(id);
      }, 15000).unref?.();
    }

    async function flushQueue() {
      if (flushing || closed || !lsSessionId || !hubRef) return;
      flushing = true;
      try {
        while (pendingChunks.length > 0 && !closed && lsSessionId) {
          pendingChunks.sort((a, b) => a.sequenceNumber - b.sequenceNumber);
          const next = pendingChunks.shift();
          const res = await fetchFn(`${hubRef.address}/${LS_SERVICE}/SendAudioChunk`, {
            method: "POST",
            headers: {
              "content-type": "application/json",
              "x-codeium-csrf-token": hubRef.token,
            },
            body: JSON.stringify({
              sessionId: lsSessionId,
              data: next.dataBase64,
              sequenceNumber: next.sequenceNumber,
            }),
            signal: abortCtrl.signal,
          });
          if (!res.ok) {
            const text = await res.text().catch(() => "");
            throw new Error(text || `SendAudioChunk HTTP ${res.status}`);
          }
        }
      } catch (err) {
        if (!closed && err?.name !== "AbortError") {
          finishAll(err?.message || "Audio chunk upload failed");
        }
      } finally {
        flushing = false;
      }
    }

    async function startUpstream() {
      let reader = null;
      try {
        const activeHub = await getHub?.();
        if (!activeHub?.address || !activeHub?.token) {
          throw new Error("Antigravity IDE is not running");
        }
        hubRef = activeHub;
        const bodyObj = {
          mimeType: String(mimeType || "audio/pcm;rate=16000"),
          continuous: Boolean(continuous),
        };
        if (cascadeId) bodyObj.cascadeId = String(cascadeId);
        if (preCursorText) bodyObj.preCursorText = String(preCursorText);
        if (postCursorText) bodyObj.postCursorText = String(postCursorText);
        if (Array.isArray(languageCodes) && languageCodes.length > 0) {
          bodyObj.languageCodes = languageCodes.map(String);
        }

        const res = await fetchFn(`${activeHub.address}/${LS_SERVICE}/StreamAudioTranscription`, {
          method: "POST",
          headers: {
            "content-type": "application/connect+json",
            "connect-protocol-version": "1",
            "x-codeium-csrf-token": activeHub.token,
          },
          body: encodeConnectEnvelope(bodyObj),
          signal: abortCtrl.signal,
        });
        if (!res.ok || !res.body) {
          const text = await res.text().catch(() => "");
          throw new Error(text || `StreamAudioTranscription HTTP ${res.status}`);
        }
        reader = res.body.getReader();
        let buf = Buffer.alloc(0);
        while (!closed) {
          const { value, done } = await reader.read();
          if (done) break;
          buf = Buffer.concat([buf, Buffer.from(value)]);
          buf = consumeConnectFrames(buf, ({ flags, data }) => {
            if (flags === 2) {
              if (data?.error) {
                finishAll(data.error.message || "Audio transcription stream error");
              }
              return;
            }
            if (!data || flags !== 0) return;
            if (data.ready?.sessionId) {
              lsSessionId = String(data.ready.sessionId);
              emit("ready", { sessionId: lsSessionId });
              resolveReady?.(lsSessionId);
              flushQueue();
            } else if (data.transcription) {
              emit("transcription", {
                text: String(data.transcription.text || ""),
                isFinal: Boolean(data.transcription.isFinal),
              });
            } else if (data.complete !== undefined) {
              finishAll();
            }
          });
        }
        if (!completed && !closed) {
          finishAll();
        }
      } catch (err) {
        if (!closed && err?.name !== "AbortError") {
          finishAll(err?.message || "Audio transcription failed");
        }
      } finally {
        reader?.cancel?.().catch(() => {});
      }
    }

    function pushChunk({ dataBase64, sequenceNumber }) {
      if (closed || completed || ended) return { ok: false };
      if (!dataBase64 || typeof dataBase64 !== "string") {
        throw Object.assign(new Error("dataBase64 required"), { statusCode: 400 });
      }
      const seq = Number(sequenceNumber);
      if (!Number.isInteger(seq) || seq < 1) {
        throw Object.assign(new Error("valid sequenceNumber >= 1 required"), { statusCode: 400 });
      }
      pendingChunks.push({ dataBase64, sequenceNumber: seq });
      flushQueue();
      return { ok: true, queued: !lsSessionId };
    }

    async function end({ lastSequenceNumber } = {}) {
      if (closed) return { ok: true };
      ended = true;
      const timer = (ms) => new Promise((res) => setTimeout(res, ms));
      if (!lsSessionId && !errorMsg) {
        await Promise.race([readyPromise.catch(() => ""), timer(readyTimeoutMs)]);
      }
      if (lsSessionId && hubRef && !errorMsg) {
        await flushQueue();
        while (flushing || pendingChunks.length > 0) {
          await timer(25);
          await flushQueue();
        }
        const seqNum = Number.isInteger(Number(lastSequenceNumber)) ? Number(lastSequenceNumber) : 0;
        try {
          const res = await fetchFn(`${hubRef.address}/${LS_SERVICE}/EndAudioSession`, {
            method: "POST",
            headers: {
              "content-type": "application/json",
              "x-codeium-csrf-token": hubRef.token,
            },
            body: JSON.stringify({
              sessionId: lsSessionId,
              lastSequenceNumber: seqNum,
            }),
          });
          if (!res.ok) {
            const text = await res.text().catch(() => "");
            throw new Error(text || `EndAudioSession HTTP ${res.status}`);
          }
          await Promise.race([completePromise, timer(completeTimeoutMs)]);
        } catch (err) {
          finishAll(err?.message || "Failed to end audio session");
          throw err;
        }
      }
      if (!completed && !closed) {
        finishAll();
      }
      return { ok: true };
    }

    function addClient(req, res) {
      res.writeHead(200, {
        "content-type": "text/event-stream; charset=utf-8",
        "cache-control": "no-cache, no-transform",
        connection: "keep-alive",
        "x-accel-buffering": "no",
      });
      res.flushHeaders?.();
      res.write(": connected\n\n");
      for (const item of eventLog) {
        writeSse(res, item.event, item.data);
      }
      if (completed || closed) {
        res.end();
        return;
      }
      clients.add(res);
      const ping = setInterval(() => {
        if (!res.writableEnded && !res.destroyed) res.write(": ping\n\n");
      }, 15000);
      ping.unref?.();
      const cleanup = () => {
        clearInterval(ping);
        clients.delete(res);
      };
      req.on?.("close", cleanup);
      res.on?.("close", cleanup);
    }

    function destroy() {
      if (closed) return;
      closed = true;
      clearTimeout(expiryTimer);
      try {
        abortCtrl.abort();
      } catch {}
      resolveReady?.("");
      resolveComplete?.();
      for (const res of clients) {
        try {
          if (!res.writableEnded) res.end();
        } catch {}
      }
      clients.clear();
      sessions.delete(id);
    }

    const session = {
      id,
      pushChunk,
      end,
      addClient,
      destroy,
    };
    sessions.set(id, session);
    startUpstream();
    return { ok: true, id };
  }

  return {
    createSession,
    pushChunk(id, body) {
      return getSessionOrThrow(id).pushChunk(body);
    },
    endSession(id, body) {
      return getSessionOrThrow(id).end(body);
    },
    subscribe(id, req, res) {
      return getSessionOrThrow(id).addClient(req, res);
    },
    cancelSession(id) {
      const s = sessions.get(id);
      if (s) s.destroy();
      return { ok: true };
    },
    closeAll() {
      for (const s of [...sessions.values()]) s.destroy();
      sessions.clear();
    },
  };
}
