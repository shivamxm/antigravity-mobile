import http from "node:http";
import { createHash, randomBytes } from "node:crypto";

const WS_MAGIC = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

const STATE_NAMES = {
  0: "unspecified",
  1: "starting",
  2: "listening",
  3: "retrying",
  4: "stopping",
  5: "failed",
};

const FAILURE_NAMES = {
  0: "",
  1: "server_unavailable",
  2: "throttled",
  3: "setup_stalled",
  4: "connection_failed",
  5: "access_denied",
  6: "timeout",
  7: "other",
  8: "voice_stalled",
  9: "conversation_gone",
};

export function encodeVarint(n) {
  let v = Number(n) >>> 0;
  const out = [];
  while (v >= 0x80) {
    out.push((v & 0x7f) | 0x80);
    v >>>= 7;
  }
  out.push(v);
  return Buffer.from(out);
}

export function readVarint(buf, pos = 0) {
  let val = 0;
  let shift = 0;
  let i = pos;
  while (i < buf.length) {
    const b = buf[i++];
    val += (b & 0x7f) * Math.pow(2, shift);
    if ((b & 0x80) === 0) return [val, i];
    shift += 7;
  }
  return [val, i];
}

function encodeFieldBytes(fieldNum, bytes) {
  const tag = encodeVarint((fieldNum << 3) | 2);
  const len = encodeVarint(bytes.length);
  return Buffer.concat([tag, len, bytes]);
}

function encodeFieldVarint(fieldNum, val) {
  return Buffer.concat([encodeVarint((fieldNum << 3) | 0), encodeVarint(val)]);
}

export function encodeVoiceClientSetup({
  cascadeId = "",
  voice = "",
  sampleRateHertz = 16000,
  sendsUserTranscript = false,
  speakProgress = true,
} = {}) {
  const parts = [];
  if (cascadeId) parts.push(encodeFieldBytes(1, Buffer.from(cascadeId, "utf8")));
  if (voice) parts.push(encodeFieldBytes(2, Buffer.from(voice, "utf8")));
  if (sampleRateHertz) parts.push(encodeFieldVarint(3, sampleRateHertz));
  if (sendsUserTranscript) parts.push(encodeFieldVarint(6, 1));
  if (speakProgress) parts.push(encodeFieldVarint(12, 1));
  return encodeFieldBytes(1, Buffer.concat(parts));
}

export function encodeVoiceClientMicAudio(pcmBuffer) {
  return encodeFieldBytes(2, Buffer.from(pcmBuffer));
}

function parseProtoFields(buf) {
  const out = [];
  let i = 0;
  while (i < buf.length) {
    const [tag, p1] = readVarint(buf, i);
    const field = Math.floor(tag / 8);
    const wire = tag & 7;
    i = p1;
    if (wire === 0) {
      const [val, p2] = readVarint(buf, i);
      out.push({ field, wire, val });
      i = p2;
    } else if (wire === 2) {
      const [len, p2] = readVarint(buf, i);
      if (p2 + len > buf.length) break;
      out.push({ field, wire, bytes: buf.subarray(p2, p2 + len) });
      i = p2 + len;
    } else if (wire === 1) {
      if (i + 8 > buf.length) break;
      out.push({ field, wire, bytes: buf.subarray(i, i + 8) });
      i += 8;
    } else if (wire === 5) {
      if (i + 4 > buf.length) break;
      out.push({ field, wire, bytes: buf.subarray(i, i + 4) });
      i += 4;
    } else {
      break;
    }
  }
  return out;
}

export function decodeVoiceServerMessage(buf) {
  const events = [];
  for (const f of parseProtoFields(buf)) {
    if (f.field === 1 && f.wire === 2) {
      events.push({ kind: "audio", pcm: f.bytes });
    } else if (f.field === 2 && f.wire === 2) {
      let state = 0;
      let failureReason = 0;
      let message = "";
      let attempt = 0;
      let maxAttempts = 0;
      let cascadeId = "";
      for (const sf of parseProtoFields(f.bytes)) {
        if (sf.field === 1 && sf.wire === 0) state = sf.val;
        else if (sf.field === 2 && sf.wire === 0) failureReason = sf.val;
        else if (sf.field === 3 && sf.wire === 2) message = sf.bytes.toString("utf8");
        else if (sf.field === 4 && sf.wire === 0) attempt = sf.val;
        else if (sf.field === 5 && sf.wire === 0) maxAttempts = sf.val;
        else if (sf.field === 6 && sf.wire === 2) cascadeId = sf.bytes.toString("utf8");
      }
      events.push({
        kind: "json",
        payload: {
          type: "status",
          state: STATE_NAMES[state] || String(state),
          failureReason: FAILURE_NAMES[failureReason] || "",
          message,
          attempt,
          maxAttempts,
          cascadeId,
        },
      });
    } else if (f.field === 4 && f.wire === 2) {
      let eventName = "";
      for (const ef of parseProtoFields(f.bytes)) {
        if (ef.field === 1 && ef.wire === 2) eventName = ef.bytes.toString("utf8");
      }
      if (eventName) {
        events.push({ kind: "json", payload: { type: "event", name: eventName } });
      }
    } else if (f.field === 7 && f.wire === 2) {
      let text = "";
      let seq = 0;
      let audioMs = 0;
      for (const tf of parseProtoFields(f.bytes)) {
        if (tf.field === 1 && tf.wire === 2) text = tf.bytes.toString("utf8");
        else if (tf.field === 2 && tf.wire === 0) seq = tf.val;
        else if (tf.field === 3 && tf.wire === 0) audioMs = tf.val;
      }
      events.push({
        kind: "json",
        payload: { type: "voice_transcript", text, seq, audioMs },
      });
    } else if (f.field === 8 && f.wire === 2) {
      let text = "";
      let seq = 0;
      let interim = false;
      for (const uf of parseProtoFields(f.bytes)) {
        if (uf.field === 1 && uf.wire === 2) text = uf.bytes.toString("utf8");
        else if (uf.field === 2 && uf.wire === 0) seq = uf.val;
        else if (uf.field === 3 && uf.wire === 0) interim = uf.val !== 0;
      }
      events.push({
        kind: "json",
        payload: { type: "user_speech", text, seq, interim },
      });
    } else if (f.field === 9 && f.wire === 2) {
      events.push({ kind: "json", payload: { type: "clear_audio" } });
    } else if (f.field === 10 && f.wire === 2) {
      let seq = 0;
      let audioMs = 0;
      for (const af of parseProtoFields(f.bytes)) {
        if (af.field === 1 && af.wire === 0) seq = af.val;
        else if (af.field === 2 && af.wire === 0) audioMs = af.val;
      }
      events.push({
        kind: "json",
        payload: { type: "audio_timing", seq, audioMs },
      });
    }
  }
  return events;
}

export function encodeWsFrame(payload, opcode = 0x02, mask = false) {
  const buf = Buffer.isBuffer(payload) ? payload : Buffer.from(String(payload), "utf8");
  const len = buf.length;
  const maskBit = mask ? 0x80 : 0;
  let hdr;
  if (len < 126) {
    hdr = Buffer.from([0x80 | (opcode & 0x0f), maskBit | len]);
  } else if (len < 65536) {
    hdr = Buffer.alloc(4);
    hdr[0] = 0x80 | (opcode & 0x0f);
    hdr[1] = maskBit | 126;
    hdr.writeUInt16BE(len, 2);
  } else {
    hdr = Buffer.alloc(10);
    hdr[0] = 0x80 | (opcode & 0x0f);
    hdr[1] = maskBit | 127;
    hdr.writeBigUInt64BE(BigInt(len), 2);
  }
  if (!mask) return Buffer.concat([hdr, buf]);
  const maskKey = randomBytes(4);
  const masked = Buffer.alloc(len);
  for (let i = 0; i < len; i++) {
    masked[i] = buf[i] ^ maskKey[i & 3];
  }
  return Buffer.concat([hdr, maskKey, masked]);
}

export function createWsFrameParser(onFrame) {
  let buf = Buffer.alloc(0);
  let fragOpcode = 0;
  let fragChunks = [];

  return function push(chunk) {
    buf = Buffer.concat([buf, chunk]);
    while (buf.length >= 2) {
      const b0 = buf[0];
      const b1 = buf[1];
      const fin = (b0 & 0x80) !== 0;
      const opcode = b0 & 0x0f;
      const masked = (b1 & 0x80) !== 0;
      let len = b1 & 0x7f;
      let offset = 2;
      if (len === 126) {
        if (buf.length < offset + 2) break;
        len = buf.readUInt16BE(offset);
        offset += 2;
      } else if (len === 127) {
        if (buf.length < offset + 8) break;
        len = Number(buf.readBigUInt64BE(offset));
        offset += 8;
      }
      if (masked) {
        if (buf.length < offset + 4) break;
      }
      if (buf.length < offset + (masked ? 4 : 0) + len) break;
      let payload;
      if (masked) {
        const maskKey = buf.subarray(offset, offset + 4);
        offset += 4;
        payload = Buffer.alloc(len);
        for (let i = 0; i < len; i++) {
          payload[i] = buf[offset + i] ^ maskKey[i & 3];
        }
      } else {
        payload = buf.subarray(offset, offset + len);
      }
      buf = buf.subarray(offset + len);

      if (opcode >= 0x8) {
        onFrame({ opcode, payload });
        continue;
      }
      if (opcode !== 0) {
        fragOpcode = opcode;
        fragChunks = [payload];
      } else {
        fragChunks.push(payload);
      }
      if (fin) {
        const full = fragChunks.length === 1 ? fragChunks[0] : Buffer.concat(fragChunks);
        const op = fragOpcode || 0x02;
        fragOpcode = 0;
        fragChunks = [];
        onFrame({ opcode: op, payload: full });
      }
    }
  };
}

function writeHttpRejection(socket, status, msg) {
  try {
    socket.write(
      `HTTP/1.1 ${status} Error\r\nContent-Type: text/plain\r\nConnection: close\r\n\r\n${msg}`
    );
  } catch {}
  try {
    socket.destroy();
  } catch {}
}

export function createVoiceCallManager({ getHub, logger = () => {} } = {}) {
  const activeSockets = new Set();

  async function handleUpgrade(conversationId, req, clientSocket, head = Buffer.alloc(0), requestedVoice = "") {
    const key = req.headers["sec-websocket-key"];
    if (!key) {
      writeHttpRejection(clientSocket, 400, "Missing Sec-WebSocket-Key");
      return;
    }

    let hub;
    try {
      hub = await getHub?.();
    } catch (err) {
      writeHttpRejection(clientSocket, 503, err?.message || "Antigravity IDE offline");
      return;
    }
    if (!hub?.address || !hub?.token) {
      writeHttpRejection(clientSocket, 503, "Antigravity IDE offline");
      return;
    }

    const accept = createHash("sha1")
      .update(String(key).trim() + WS_MAGIC)
      .digest("base64");
    const subproto = req.headers["sec-websocket-protocol"];
    const respLines = [
      "HTTP/1.1 101 Switching Protocols",
      "Upgrade: websocket",
      "Connection: Upgrade",
      `Sec-WebSocket-Accept: ${accept}`,
    ];
    if (subproto) {
      const firstProto = String(subproto).split(",")[0].trim();
      if (firstProto) respLines.push(`Sec-WebSocket-Protocol: ${firstProto}`);
    }
    clientSocket.write(respLines.join("\r\n") + "\r\n\r\n");

    let closed = false;
    let upReq = null;
    let upstreamSocket = null;
    let upstreamReady = false;
    const pendingClientAudio = [];

    activeSockets.add(clientSocket);

    const cleanup = () => {
      if (closed) return;
      closed = true;
      activeSockets.delete(clientSocket);
      try {
        if (upstreamSocket && !upstreamSocket.destroyed) {
          try {
            // Send WS Close (1000 Normal Closure) so language_server tears down RAP stream immediately.
            upstreamSocket.write(encodeWsFrame(Buffer.from([0x03, 0xe8]), 0x08, true));
            upstreamSocket.end();
          } catch {}
          setTimeout(() => {
            try {
              upstreamSocket?.destroy();
            } catch {}
          }, 50).unref?.();
        }
      } catch {}
      try {
        upReq?.destroy();
      } catch {}
      try {
        clientSocket.destroy();
      } catch {}
    };

    const sendClientJson = (obj) => {
      if (closed || clientSocket.destroyed) return;
      clientSocket.write(encodeWsFrame(JSON.stringify(obj), 0x01, false));
    };

    const sendClientAudio = (pcm) => {
      if (closed || clientSocket.destroyed || !pcm?.length) return;
      clientSocket.write(encodeWsFrame(pcm, 0x02, false));
    };

    const pushToUpstream = (pcm) => {
      if (closed || !pcm?.length) return;
      if (!upstreamReady || !upstreamSocket || upstreamSocket.destroyed) {
        if (pendingClientAudio.length < 40) pendingClientAudio.push(Buffer.from(pcm));
        return;
      }
      upstreamSocket.write(encodeWsFrame(encodeVoiceClientMicAudio(pcm), 0x02, true));
    };

    const clientParser = createWsFrameParser(({ opcode, payload }) => {
      if (opcode === 0x08) {
        cleanup();
      } else if (opcode === 0x09) {
        if (!closed) clientSocket.write(encodeWsFrame(payload, 0x0a, false));
      } else if (opcode === 0x02) {
        pushToUpstream(payload);
      } else if (opcode === 0x01) {
        try {
          const msg = JSON.parse(payload.toString("utf8"));
          if (msg?.type === "stop") cleanup();
        } catch {}
      }
    });

    if (head?.length) clientParser(head);
    clientSocket.on("data", clientParser);
    clientSocket.on("end", cleanup);
    clientSocket.on("close", cleanup);
    clientSocket.on("error", cleanup);

    const hubParams = new URLSearchParams({ conversation_id: conversationId });
    if (requestedVoice) hubParams.set("voice", requestedVoice);
    const hubUrl = new URL(`${hub.address}/voice/ws?${hubParams.toString()}`);
    const upKey = randomBytes(16).toString("base64");
    upReq = http.request({
      host: hubUrl.hostname,
      port: Number(hubUrl.port),
      path: hubUrl.pathname + hubUrl.search,
      headers: {
        Connection: "Upgrade",
        Upgrade: "websocket",
        "Sec-WebSocket-Version": "13",
        "Sec-WebSocket-Key": upKey,
        "Sec-WebSocket-Protocol": "jetski-voice-proto",
        "x-codeium-csrf-token": hub.token,
      },
    });

    upReq.on("upgrade", (_upRes, sock, upHead) => {
      if (closed) {
        sock.destroy();
        return;
      }
      upstreamSocket = sock;
      upstreamReady = true;
      const setupBytes = encodeVoiceClientSetup({
        cascadeId: conversationId,
        voice: requestedVoice,
        sampleRateHertz: 16000,
        speakProgress: true,
      });
      sock.write(encodeWsFrame(setupBytes, 0x02, true));
      while (pendingClientAudio.length > 0) {
        const pcm = pendingClientAudio.shift();
        sock.write(encodeWsFrame(encodeVoiceClientMicAudio(pcm), 0x02, true));
      }

      const upParser = createWsFrameParser(({ opcode, payload }) => {
        if (opcode === 0x08) {
          sendClientJson({ type: "closed" });
          cleanup();
        } else if (opcode === 0x09) {
          if (!closed && !sock.destroyed) sock.write(encodeWsFrame(payload, 0x0a, true));
        } else if (opcode === 0x02) {
          for (const ev of decodeVoiceServerMessage(payload)) {
            if (ev.kind === "audio") sendClientAudio(ev.pcm);
            else if (ev.kind === "json") sendClientJson(ev.payload);
          }
        }
      });

      if (upHead?.length) upParser(upHead);
      sock.on("data", upParser);
      sock.on("close", () => {
        if (!closed) {
          sendClientJson({ type: "closed" });
          cleanup();
        }
      });
      sock.on("error", (err) => {
        logger(err);
        if (!closed) {
          sendClientJson({ type: "status", state: "failed", message: err?.message || "Voice relay error" });
          cleanup();
        }
      });
    });

    upReq.on("response", (res) => {
      let body = "";
      res.on("data", (d) => (body += d));
      res.on("end", () => {
        sendClientJson({
          type: "status",
          state: "failed",
          message: body.trim() || `Voice relay HTTP ${res.statusCode}`,
        });
        cleanup();
      });
    });

    upReq.on("error", (err) => {
      logger(err);
      sendClientJson({ type: "status", state: "failed", message: err?.message || "Voice relay connect failed" });
      cleanup();
    });

    upReq.end();
  }

  return {
    handleUpgrade,
    closeAll() {
      for (const s of [...activeSockets]) {
        try {
          s.destroy();
        } catch {}
      }
      activeSockets.clear();
    },
  };
}
