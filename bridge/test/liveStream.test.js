import test from "node:test";
import assert from "node:assert/strict";
import { normalizeLsStep } from "../src/transcript.js";
import {
  consumeConnectFrames,
  createLiveStreamManager,
  encodeConnectEnvelope,
  mapRunStatus,
} from "../src/liveStream.js";
import { createServer } from "../src/server.js";

test("encodeConnectEnvelope and consumeConnectFrames roundtrip streamed updates", () => {
  const f1 = encodeConnectEnvelope({ update: { status: "CASCADE_RUN_STATUS_RUNNING" } });
  const f2 = encodeConnectEnvelope({ error: { code: "unknown" } });
  f2[0] = 2;
  const combined = Buffer.concat([f1, f2]);

  const seen = [];
  const rest = consumeConnectFrames(Buffer.concat([combined, Buffer.from([0, 0, 0])]), (frame) =>
    seen.push(frame)
  );
  assert.equal(rest.length, 3);
  assert.equal(seen.length, 2);
  assert.equal(seen[0].flags, 0);
  assert.equal(seen[0].data.update.status, "CASCADE_RUN_STATUS_RUNNING");
  assert.equal(seen[1].flags, 2);
});

test("normalizeLsStep normalizes USER_INPUT, PLANNER_RESPONSE, RUN_COMMAND, and ERROR_MESSAGE", () => {
  const userRes = normalizeLsStep(
    {
      type: "CORTEX_STEP_TYPE_USER_INPUT",
      status: "CORTEX_STEP_STATUS_DONE",
      metadata: { createdAt: "2026-12-12T05:00:00Z" },
      userInput: { items: [{ text: "<USER_REQUEST>\nhello live\n</USER_REQUEST>" }] },
    },
    0
  );
  assert.equal(userRes.step.type, "USER_INPUT");
  assert.equal(userRes.step.text, "hello live");

  const planRes = normalizeLsStep(
    {
      type: "CORTEX_STEP_TYPE_PLANNER_RESPONSE",
      status: "CORTEX_STEP_STATUS_GENERATING",
      metadata: { createdAt: "2026-12-12T05:00:01Z", modelUsage: { model: "MODEL_X" } },
      plannerResponse: {
        response: "Streaming token chunk",
        toolCalls: [{ name: "update_focus", args: { focus: "Testing stream" } }],
      },
    },
    1
  );
  assert.equal(planRes.stepFocus, "Testing stream");
  assert.equal(planRes.step.text, "Streaming token chunk");
  assert.equal(planRes.step.status, "GENERATING");

  const cmdRes = normalizeLsStep(
    {
      type: "CORTEX_STEP_TYPE_RUN_COMMAND",
      status: "CORTEX_STEP_STATUS_RUNNING",
      metadata: {},
      runCommand: { combinedOutput: { full: "line 1\nline 2" } },
    },
    2
  );
  assert.equal(cmdRes.step.type, "GENERIC");
  assert.match(cmdRes.step.text, /line 2/);

  const errRes = normalizeLsStep(
    {
      type: "CORTEX_STEP_TYPE_ERROR_MESSAGE",
      status: "CORTEX_STEP_STATUS_DONE",
      errorMessage: {
        shouldShowUser: true,
        error: {
          userErrorMessage: "Your AI credits balance is too low to continue.",
          errorId: "err-1",
          errorCode: 429,
          rpcErrorDetails: [JSON.stringify({ reason: "INSUFFICIENT_G1_CREDITS_BALANCE" })],
        },
      },
    },
    3
  );
  assert.equal(errRes.step.type, "ERROR_MESSAGE");
  assert.equal(errRes.step.isInsufficientCredits, true);
  assert.equal(errRes.step.errorId, "err-1");
});

test("liveStream emits initial snapshot then incremental SSE patch from StreamAgentStateUpdates", async () => {
  const frame1 = encodeConnectEnvelope({
    update: {
      conversationId: "c-live",
      status: "CASCADE_RUN_STATUS_RUNNING",
      mainTrajectoryUpdate: {
        stepsUpdate: {
          totalLength: 1,
          indices: [0],
          steps: [
            {
              type: "CORTEX_STEP_TYPE_USER_INPUT",
              status: "CORTEX_STEP_STATUS_DONE",
              userInput: { items: [{ text: "start" }] },
            },
          ],
        },
      },
    },
  });
  const frame2 = encodeConnectEnvelope({
    update: {
      conversationId: "c-live",
      status: "CASCADE_RUN_STATUS_IDLE",
      mainTrajectoryUpdate: {
        stepsUpdate: {
          totalLength: 2,
          indices: [1],
          steps: [
            {
              type: "CORTEX_STEP_TYPE_PLANNER_RESPONSE",
              status: "CORTEX_STEP_STATUS_DONE",
              plannerResponse: { response: "live answer!" },
            },
          ],
        },
      },
    },
  });

  const streamBody = new ReadableStream({
    start(controller) {
      controller.enqueue(frame1);
      setTimeout(() => controller.enqueue(frame2), 60);
    },
  });

  const manager = createLiveStreamManager({
    getHub: async () => ({ address: "http://127.0.0.1:9999", token: "tok" }),
    getTaskSummary: async (id) => ({
      id,
      title: "Live",
      preview: "",
      steps: 1,
      status: "running",
      needsAttention: false,
      killed: false,
      modifiedAt: "2026-12-12T00:00:00Z",
    }),
    getFallbackTask: async (id) => ({
      id,
      title: "Live",
      preview: "",
      steps: 1,
      status: "running",
      needsAttention: false,
      killed: false,
      modifiedAt: "2026-12-12T00:00:00Z",
      transcript: { heuristic: false, source: "jsonl", focus: "", planSteps: [], steps: [] },
      artifacts: [],
      pendingInteractions: [],
      runningTasks: [],
      latestError: null,
      queuedMessages: [],
    }),
    listArtifacts: async () => [],
    getQueuedMessages: () => [],
    fetchFn: async () =>
      new Response(streamBody, {
        status: 200,
        headers: { "content-type": "application/connect+json" },
      }),
    coalesceMs: 10,
    idleCloseMs: 100,
  });

  const server = createServer({
    token: "secret-tok",
    deps: {
      listTasks: async () => [],
      getTask: async () => null,
      listArtifacts: async () => [],
      readArtifact: async () => null,
      startTask: async () => ({}),
      sendMessage: async () => ({}),
      subscribeTaskEvents: (id, req, res) => manager.subscribe(id, req, res),
    },
  });

  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  try {
    const res = await fetch(`http://127.0.0.1:${port}/tasks/c-live/events`, {
      headers: { authorization: "Bearer secret-tok" },
    });
    assert.equal(res.status, 200);
    const reader = res.body.getReader();
    let collected = "";
    const deadline = Date.now() + 2000;
    while (Date.now() < deadline && !collected.includes("live answer!")) {
      const { value, done } = await reader.read();
      if (done) break;
      collected += Buffer.from(value).toString("utf8");
    }
    reader.cancel().catch(() => {});
    assert.match(collected, /event: snapshot/);
    assert.match(collected, /event: patch/);
    assert.match(collected, /live answer!/);
    assert.equal(mapRunStatus("CASCADE_RUN_STATUS_IDLE"), "idle");
  } finally {
    manager.closeAll();
    server.close();
  }
});
