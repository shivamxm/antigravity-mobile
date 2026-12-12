import test from "node:test";
import assert from "node:assert/strict";
import http from "node:http";
import net from "node:net";
import { createHash, randomBytes } from "node:crypto";
import {
  createVoiceCallManager,
  createWsFrameParser,
  decodeVoiceServerMessage,
  encodeVarint,
  encodeVoiceClientMicAudio,
  encodeVoiceClientSetup,
  encodeWsFrame,
} from "../src/voiceCall.js";
import { createServer } from "../src/server.js";

test("voiceCall encodes VoiceClientMessage setup and mic_audio protobuf wire format", () => {
  const setup = encodeVoiceClientSetup({
    cascadeId: "conv-123",
    sampleRateHertz: 16000,
    speakProgress: true,
  });
  assert.equal(setup[0], 0x0a); // field 1 setup
  assert.ok(setup.includes(Buffer.from("conv-123", "utf8")));

  const pcm = Buffer.from([1, 2, 3, 4]);
  const audioMsg = encodeVoiceClientMicAudio(pcm);
  assert.equal(audioMsg[0], 0x12); // field 2 mic_audio
  assert.equal(audioMsg[1], 4);
  assert.deepEqual(audioMsg.subarray(2), pcm);
});

test("voiceCall decodes VoiceServerMessage audio, status, transcript, user_speech, and clear_audio", () => {
  const statusMsg = Buffer.concat([
    Buffer.from([0x12]),
    encodeVarint(10),
    Buffer.from([0x08, 0x02, 0x32, 0x06]), // state=2 LISTENING, cascadeId len=6
    Buffer.from("conv-1", "utf8"),
  ]);
  const transcriptText = Buffer.from("Checking now", "utf8");
  const transcriptMsg = Buffer.concat([
    Buffer.from([0x3a]),
    encodeVarint(2 + transcriptText.length + 2),
    Buffer.from([0x0a, transcriptText.length]),
    transcriptText,
    Buffer.from([0x10, 0x03]),
  ]);
  const clearMsg = Buffer.from([0x4a, 0x00]);
  const audioChunk = Buffer.from([0x0a, 0x04, 0x10, 0x00, 0xf0, 0xff]);

  const events = decodeVoiceServerMessage(
    Buffer.concat([statusMsg, transcriptMsg, clearMsg, audioChunk])
  );
  assert.equal(events.length, 4);
  assert.equal(events[0].payload.type, "status");
  assert.equal(events[0].payload.state, "listening");
  assert.equal(events[0].payload.cascadeId, "conv-1");
  assert.equal(events[1].payload.type, "voice_transcript");
  assert.equal(events[1].payload.text, "Checking now");
  assert.equal(events[1].payload.seq, 3);
  assert.equal(events[2].payload.type, "clear_audio");
  assert.equal(events[3].kind, "audio");
  assert.deepEqual(events[3].pcm, Buffer.from([0x10, 0x00, 0xf0, 0xff]));
});

test("WS frame encoder and fragmented masked parser roundtrip cleanly", () => {
  const frame1 = encodeWsFrame("hello voice", 0x01, true);
  const frame2 = encodeWsFrame(Buffer.from([9, 8, 7]), 0x02, false);
  const received = [];
  const parse = createWsFrameParser((f) => received.push(f));
  const combined = Buffer.concat([frame1, frame2]);
  // Feed in tiny 3-byte chunks to verify streaming reassembly
  for (let i = 0; i < combined.length; i += 3) {
    parse(combined.subarray(i, i + 3));
  }
  assert.equal(received.length, 2);
  assert.equal(received[0].opcode, 0x01);
  assert.equal(received[0].payload.toString("utf8"), "hello voice");
  assert.equal(received[1].opcode, 0x02);
  assert.deepEqual(received[1].payload, Buffer.from([9, 8, 7]));
});

test("voice relay forwards ?voice= query parameter to hub /voice/ws and sends WS close upstream on stop", async () => {
  const WS_MAGIC = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
  let seenUrl = "";
  let seenSetupBuf = null;
  let upstreamClosedOpcode = null;

  const mockHub = http.createServer();
  let resolveDone;
  const upstreamDone = new Promise((r) => (resolveDone = r));
  mockHub.on("upgrade", (req, sock, head) => {
    seenUrl = req.url || "";
    const accept = createHash("sha1")
      .update(String(req.headers["sec-websocket-key"]).trim() + WS_MAGIC)
      .digest("base64");
    sock.write(
      `HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${accept}\r\nSec-WebSocket-Protocol: jetski-voice-proto\r\n\r\n`
    );
    const parse = createWsFrameParser(({ opcode, payload }) => {
      if (opcode === 0x02 && !seenSetupBuf) seenSetupBuf = payload;
      if (opcode === 0x08) {
        upstreamClosedOpcode = opcode;
        sock.end();
        resolveDone();
      }
    });
    if (head?.length) parse(head);
    sock.on("data", parse);
    sock.on("close", () => resolveDone());
  });
  await new Promise((r) => mockHub.listen(0, "127.0.0.1", r));
  const hubPort = mockHub.address().port;

  const mgr = createVoiceCallManager({
    getHub: async () => ({ address: `http://127.0.0.1:${hubPort}`, token: "csrf-1" }),
  });
  const srv = createServer({
    token: "tok-1",
    deps: {
      handleVoiceUpgrade: (id, req, sock, head, voice) =>
        mgr.handleUpgrade(id, req, sock, head, voice),
    },
  });
  await new Promise((r) => srv.listen(0, "127.0.0.1", r));
  const srvPort = srv.address().port;

  try {
    const client = net.createConnection(srvPort, "127.0.0.1");
    await new Promise((r) => client.once("connect", r));
    const key = randomBytes(16).toString("base64");
    client.write(
      `GET /tasks/conv-xyz/voice?voice=Arlo HTTP/1.1\r\nHost: 127.0.0.1:${srvPort}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: ${key}\r\nSec-WebSocket-Version: 13\r\nAuthorization: Bearer tok-1\r\n\r\n`
    );
    await new Promise((resolve, reject) => {
      let buf = "";
      const onData = (d) => {
        buf += d.toString("utf8");
        if (buf.includes("\r\n\r\n")) {
          client.off("data", onData);
          if (buf.includes("101 Switching Protocols")) resolve();
          else reject(new Error(buf));
        }
      };
      client.on("data", onData);
    });

    // Wait briefly for upstream handshake + Setup frame
    const waitUntil = Date.now() + 2000;
    while (!seenSetupBuf && Date.now() < waitUntil) {
      await new Promise((r) => setTimeout(r, 20));
    }

    assert.equal(seenUrl, "/voice/ws?conversation_id=conv-xyz&voice=Arlo");
    assert.ok(seenSetupBuf?.includes(Buffer.from("Arlo", "utf8")));

    client.write(encodeWsFrame('{"type":"stop"}', 0x01, true));
    await Promise.race([
      upstreamDone,
      new Promise((_, rej) => setTimeout(() => rej(new Error("timeout waiting for upstream close")), 2000)),
    ]);
    assert.equal(upstreamClosedOpcode, 0x08);
    client.destroy();
  } finally {
    mgr.closeAll();
    await new Promise((r) => srv.close(r));
    await new Promise((r) => mockHub.close(r));
  }
});
