import test from "node:test";
import assert from "node:assert/strict";
import { createAudioManager } from "../src/audio.js";
import { encodeConnectEnvelope } from "../src/liveStream.js";

test("createAudioManager buffers pre-ready chunks, flushes in order, emits transcriptions, and completes", async () => {
  const sentChunks = [];
  const endedCalls = [];
  let controllerRef;

  const mockFetch = async (url, opts) => {
    if (url.endsWith("/StreamAudioTranscription")) {
      const stream = new ReadableStream({
        start(controller) {
          controllerRef = controller;
          setTimeout(() => {
            controller.enqueue(encodeConnectEnvelope({ ready: { sessionId: "ls-sess-1" } }));
          }, 25);
        },
      });
      return new Response(stream, {
        status: 200,
        headers: { "content-type": "application/connect+json" },
      });
    }
    if (url.endsWith("/SendAudioChunk")) {
      const body = JSON.parse(opts.body);
      sentChunks.push(body);
      return new Response("{}", { status: 200 });
    }
    if (url.endsWith("/EndAudioSession")) {
      const body = JSON.parse(opts.body);
      endedCalls.push(body);
      controllerRef.enqueue(
        encodeConnectEnvelope({ transcription: { text: "hello world", isFinal: true } })
      );
      controllerRef.enqueue(encodeConnectEnvelope({ complete: {} }));
      controllerRef.close();
      return new Response("{}", { status: 200 });
    }
    throw new Error(`unexpected URL ${url}`);
  };

  const mgr = createAudioManager({
    getHub: async () => ({ address: "http://127.0.0.1:9999", token: "tok" }),
    fetchFn: mockFetch,
  });

  const { ok, id } = mgr.createSession({ cascadeId: "c1" });
  assert.equal(ok, true);

  // Push chunk 2 and chunk 1 before LS ready arrives; buffer must flush sorted 1 then 2.
  mgr.pushChunk(id, { dataBase64: Buffer.from([3, 4]).toString("base64"), sequenceNumber: 2 });
  mgr.pushChunk(id, { dataBase64: Buffer.from([1, 2]).toString("base64"), sequenceNumber: 1 });

  const written = [];
  const fakeReq = { on() {} };
  const fakeRes = {
    writableEnded: false,
    destroyed: false,
    on() {},
    writeHead() {},
    flushHeaders() {},
    write(chunk) {
      written.push(chunk);
    },
    end() {
      this.writableEnded = true;
    },
  };
  mgr.subscribe(id, fakeReq, fakeRes);

  await mgr.endSession(id, { lastSequenceNumber: 2 });
  assert.deepEqual(
    sentChunks.map((c) => c.sequenceNumber),
    [1, 2]
  );
  assert.equal(endedCalls.length, 1);
  assert.equal(endedCalls[0].sessionId, "ls-sess-1");
  assert.equal(endedCalls[0].lastSequenceNumber, 2);

  const sseText = written.join("");
  assert.match(sseText, /event: ready/);
  assert.match(sseText, /event: transcription/);
  assert.match(sseText, /hello world/);
  assert.match(sseText, /event: complete/);
  mgr.closeAll();
});
