import test from "node:test";
import assert from "node:assert/strict";
import { mkdtemp, readdir, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import {
  cancelCascade,
  getAvailableModels,
  getCascadeLiveState,
  getPendingInteractions,
  getRevertPreview,
  revertCascadeToStep,
  sendCascadeMediaMessage,
  sendCascadeMessage,
  startCascadeWithMedia,
  submitInteraction,
} from "../src/interactions.js";

const hub = { address: "http://127.0.0.1:59460", token: "csrf-123" };

test("getPendingInteractions extracts waiting askQuestion and permission steps", async () => {
  const fetchFn = async (url, init) => {
    assert.match(url, /GetCascadeTrajectorySteps$/);
    assert.equal(init.headers["x-codeium-csrf-token"], "csrf-123");
    return new Response(
      JSON.stringify({
        steps: [
          { status: "CORTEX_STEP_STATUS_DONE", requestedInteraction: { askQuestion: {} } },
          {
            status: "CORTEX_STEP_STATUS_WAITING",
            metadata: {
              sourceTrajectoryStepInfo: { trajectoryId: "traj-1", stepIndex: 1 },
            },
            requestedInteraction: {
              askQuestion: {
                questions: [
                  {
                    question: "Pick one?",
                    isMultiSelect: false,
                    options: [{ id: "1", text: "Alpha" }, { id: "2", text: "Beta" }],
                  },
                ],
              },
            },
          },
          {
            status: "CORTEX_STEP_STATUS_WAITING",
            metadata: {
              sourceTrajectoryStepInfo: { trajectoryId: "traj-1", stepIndex: 2 },
            },
            requestedInteraction: {
              permission: {
                actionDescription: "Run npm test",
                resource: { action: "command", target: "npm test" },
                shellName: "powershell",
              },
            },
          },
        ],
      }),
      { status: 200 }
    );
  };

  const list = await getPendingInteractions(hub, "conv-1", { fetchFn });
  assert.equal(list.length, 2);
  assert.equal(list[0].kind, "askQuestion");
  assert.equal(list[0].trajectoryId, "traj-1");
  assert.equal(list[0].questions[0].options[1].text, "Beta");
  assert.equal(list[1].kind, "permission");
  assert.equal(list[1].target, "npm test");
});

test("submitInteraction sends HandleCascadeUserInteraction for askQuestion and permission", async () => {
  const calls = [];
  const waitingStep = {
    status: "CORTEX_STEP_STATUS_WAITING",
    metadata: {
      sourceTrajectoryStepInfo: { trajectoryId: "traj-9", stepIndex: 4 },
    },
    requestedInteraction: {
      askQuestion: {
        questions: [
          {
            question: "Deploy?",
            options: [{ id: "1", text: "Yes" }, { id: "2", text: "No" }],
          },
        ],
      },
    },
  };

  const fetchFn = async (url, init) => {
    const body = JSON.parse(init.body);
    calls.push({ url, body });
    if (url.endsWith("GetCascadeTrajectorySteps")) {
      return new Response(JSON.stringify({ steps: [waitingStep] }), { status: 200 });
    }
    return new Response("{}", { status: 200 });
  };

  const res = await submitInteraction(
    hub,
    "conv-9",
    { selectedOptionIds: ["1"], writeInResponse: "go ahead" },
    { fetchFn }
  );
  assert.equal(res.ok, true);
  assert.equal(res.kind, "askQuestion");
  assert.equal(calls[1].body.cascadeId, "conv-9");
  assert.deepEqual(calls[1].body.interaction, {
    trajectoryId: "traj-9",
    stepIndex: 4,
    askQuestion: {
      responses: [
        {
          question: "Deploy?",
          options: [{ id: "1", text: "Yes" }, { id: "2", text: "No" }],
          selectedOptionIds: ["1"],
          writeInResponse: "go ahead",
        },
      ],
    },
  });
});

test("submitInteraction throws 409 when nothing is waiting", async () => {
  const fetchFn = async () =>
    new Response(JSON.stringify({ steps: [{ status: "CORTEX_STEP_STATUS_DONE" }] }), {
      status: 200,
    });
  await assert.rejects(
    () => submitInteraction(hub, "conv-1", { allow: true }, { fetchFn }),
    (err) => err.statusCode === 409 && err.code === "NO_PENDING_INTERACTION"
  );
});

test("sendCascadeMediaMessage persists uploads and sends SendUserCascadeMessage", async () => {
  const brainDir = await mkdtemp(join(tmpdir(), "agy-media-"));
  const calls = [];
  const fetchFn = async (url, init) => {
    calls.push({ url, body: JSON.parse(init.body) });
    return new Response("{}", { status: 200 });
  };
  try {
    const res = await sendCascadeMediaMessage(
      hub,
      "conv-m",
      "check this shot",
      [{ mimeType: "image/png", dataBase64: "data:image/png;base64,iVBORw0KGgo=" }],
      { brainDir, fetchFn }
    );
    assert.equal(res.ok, true);
    assert.equal(res.attached, 1);
    assert.match(calls[0].url, /SendUserCascadeMessage$/);
    assert.equal(calls[0].body.cascadeId, "conv-m");
    assert.equal(calls[0].body.items[0].text, "check this shot");
    assert.equal(calls[0].body.media[0].mimeType, "image/png");
    assert.equal(calls[0].body.media[0].inlineData, "iVBORw0KGgo=");
    const files = await readdir(join(brainDir, "conv-m", ".user_uploaded"));
    assert.equal(files.length, 1);
    assert.match(files[0], /\.png$/);
  } finally {
    await rm(brainDir, { recursive: true, force: true });
  }
});

test("startCascadeWithMedia starts cascade then sends media message", async () => {
  const calls = [];
  const fetchFn = async (url, init) => {
    calls.push({ url, body: JSON.parse(init.body) });
    if (url.endsWith("StartCascade")) {
      return new Response(JSON.stringify({ cascadeId: "conv-new" }), { status: 200 });
    }
    return new Response("{}", { status: 200 });
  };
  const created = await startCascadeWithMedia(
    hub,
    "hello photo",
    [{ mimeType: "image/jpeg", dataBase64: "/9j/4AAQ" }],
    { fetchFn }
  );
  assert.equal(created.conversationId, "conv-new");
  assert.match(calls[0].url, /StartCascade$/);
  assert.equal(calls[0].body.source, "CORTEX_TRAJECTORY_SOURCE_AGENT_API");
  assert.match(calls[1].url, /SendUserCascadeMessage$/);
  assert.equal(calls[1].body.cascadeId, "conv-new");
});

test("cancelCascade calls CancelCascadeInvocation with cascadeId", async () => {
  const calls = [];
  const fetchFn = async (url, init) => {
    calls.push({ url, body: JSON.parse(init.body) });
    return new Response("{}", { status: 200 });
  };
  const res = await cancelCascade(hub, "conv-stop", { fetchFn });
  assert.equal(res.ok, true);
  assert.match(calls[0].url, /CancelCascadeInvocation$/);
  assert.equal(calls[0].body.cascadeId, "conv-stop");
});

test("getCascadeLiveState returns active runningTasks and skips DONE/CANCELED tasks", async () => {
  const fetchFn = async () =>
    new Response(
      JSON.stringify({
        steps: [
          {
            status: "CORTEX_STEP_STATUS_CANCELED",
            taskDetails: { id: "c/task-1", title: "Old canceled" },
          },
          {
            status: "CORTEX_STEP_STATUS_DONE",
            taskDetails: { id: "c/task-2", title: "Finished task" },
          },
          {
            status: "CORTEX_STEP_STATUS_RUNNING",
            taskDetails: {
              id: "c/task-3",
              title: "Bridge daemon",
              description: "node src/index.js --lan",
              isDaemon: true,
              movedToBackgroundAt: "2026-12-11T16:27:22Z",
            },
          },
          {
            status: "CORTEX_STEP_STATUS_RUNNING",
            taskDetails: {
              id: "c/task-3",
              title: "Bridge daemon",
              isDaemon: true,
            },
          },
        ],
      }),
      { status: 200 }
    );

  const live = await getCascadeLiveState(hub, "conv-bg", { fetchFn });
  assert.equal(live.pendingInteractions.length, 0);
  assert.equal(live.runningTasks.length, 1);
  assert.equal(live.runningTasks[0].id, "c/task-3");
  assert.equal(live.runningTasks[0].title, "Bridge daemon");
  assert.equal(live.runningTasks[0].isDaemon, true);
});

test("getAvailableModels parses enabled/disabled LS models, groupedModels, usage, and sendCascadeMessage applies requestedModel", async () => {
  const calls = [];
  const fetchFn = async (url, init) => {
    const body = JSON.parse(init.body || "{}");
    calls.push({ url, body });
    if (url.endsWith("RetrieveUserQuotaSummary")) {
      return new Response(
        JSON.stringify({
          response: {
            groups: [
              {
                displayName: "Gemini Models",
                buckets: [
                  {
                    bucketId: "gemini-weekly",
                    window: "weekly",
                    displayName: "Weekly Limit Remaining",
                    remainingFraction: 0.85,
                    resetTime: "2026-12-18T16:30:43Z",
                  },
                  {
                    bucketId: "gemini-5h",
                    window: "5h",
                    displayName: "Five Hour Limit Remaining",
                    remainingFraction: 0.41,
                    resetTime: "2026-12-11T21:30:43Z",
                  },
                ],
              },
            ],
          },
        }),
        { status: 200 }
      );
    }
    if (url.endsWith("GetCascadeModelConfigData")) {
      return new Response(
        JSON.stringify({
          defaultOverrideModelConfig: { modelOrAlias: { model: "MODEL_PLACEHOLDER_M525" } },
          groupedModels: {
            "gemini-4-hydrogen": {
              displayName: "Gemini 4 Hydrogen",
              supportedThinkingLevels: [
                { thinkingSuffix: "low", thinkingDisplayName: "Low" },
                { thinkingSuffix: "high", thinkingDisplayName: "High" },
              ],
            },
          },
          clientModelConfigs: [
            {
              label: "Gemini 4 Hydrogen (High)",
              modelOrAlias: { model: "MODEL_PLACEHOLDER_M525" },
              modelId: "gemini-4-hydrogen-high",
              disabled: false,
              quotaInfo: { remainingFraction: 0.62 },
            },
            {
              label: "Gemini 4 Hydrogen (Low)",
              modelOrAlias: { model: "MODEL_PLACEHOLDER_M527" },
              modelId: "gemini-4-hydrogen-low",
              disabled: false,
              quotaInfo: { remainingFraction: 0.62 },
            },
            {
              label: "Claude Opus 5.5",
              modelOrAlias: { model: "MODEL_PLACEHOLDER_M538" },
              modelId: "claude-opus-5-5-disabled",
              disabled: true,
              tagTitle: "Paid Pro",
            },
          ],
        }),
        { status: 200 }
      );
    }
    return new Response("{}", { status: 200 });
  };

  const data = await getAvailableModels(hub, { fetchFn });
  assert.equal(data.defaultModel, "MODEL_PLACEHOLDER_M525");
  assert.equal(data.models.length, 3);
  assert.equal(data.groups.length, 2);
  assert.equal(data.groups[0].displayName, "Gemini 4 Hydrogen");
  assert.equal(data.groups[0].variants[0].thinkingDisplayName, "Low");
  assert.equal(data.groups[0].variants[1].thinkingDisplayName, "High");
  assert.equal(data.groups[1].tagTitle, "Paid Pro");
  assert.equal(data.usage.groups[0].buckets.length, 2);
  assert.equal(data.usage.groups[0].buckets[0].window, "weekly");
  assert.equal(data.models[0].isDefault, true);
  assert.equal(data.models[0].remainingFraction, 0.62);
  assert.equal(data.models[2].disabled, true);
  assert.equal(data.models[2].tagTitle, "Paid Pro");

  await sendCascadeMessage(hub, "conv-1", "hi", {
    model: "gemini-4-hydrogen-high",
    fetchFn,
  });
  const sendCall = calls.find((c) => c.url.endsWith("SendUserCascadeMessage"));
  assert.equal(
    sendCall.body.cascadeConfig.plannerConfig.requestedModel.model,
    "MODEL_PLACEHOLDER_M525"
  );
});

test("startCascadeWithMedia binds workspaceUris and AddTrackedWorkspace when workspace is provided", async () => {
  const calls = [];
  const hub = { address: "http://127.0.0.1:9", token: "t" };
  const fetchFn = async (url, init) => {
    calls.push({ url, body: JSON.parse(init.body) });
    if (url.endsWith("StartCascade")) {
      return new Response(JSON.stringify({ cascadeId: "c-ws-1" }), { status: 200 });
    }
    return new Response("{}", { status: 200 });
  };

  const result = await startCascadeWithMedia(hub, "inspect repo", [], {
    workspace: "antigravity-remote",
    projectsDir: "C:\\Users\\demo\\Projects",
    fetchFn,
  });
  assert.equal(result.conversationId, "c-ws-1");
  const track = calls.find((c) => c.url.endsWith("AddTrackedWorkspace"));
  assert.match(track.body.workspace, /antigravity-remote$/);
  const start = calls.find((c) => c.url.endsWith("StartCascade"));
  assert.equal(start.body.workspaceUris.length, 1);
  assert.match(start.body.workspaceUris[0], /^file:\/\/\/.*antigravity-remote$/);
});

test("sendCascadeMessage maps permissionMode presets to Permissions V2 grants and autoExecutionPolicy", async () => {
  const sent = [];
  const hub = { address: "http://127.0.0.1:9", token: "t" };
  const fetchFn = async (_url, init) => {
    sent.push(JSON.parse(init.body));
    return new Response("{}", { status: 200 });
  };

  for (const mode of ["request_review", "default", "auto", "turbo"]) {
    await sendCascadeMessage(hub, "c1", "run check", { permissionMode: mode, fetchFn });
  }

  assert.deepEqual(
    sent.map((b) => b.cascadeConfig.plannerConfig.toolConfig.runCommand.autoCommandConfig.autoExecutionPolicy),
    [
      "CASCADE_COMMANDS_AUTO_EXECUTION_OFF",
      "CASCADE_COMMANDS_AUTO_EXECUTION_PROCEED_IN_SANDBOX",
      "CASCADE_COMMANDS_AUTO_EXECUTION_AUTO",
      "CASCADE_COMMANDS_AUTO_EXECUTION_EAGER",
    ]
  );
  assert.deepEqual(sent[0].permissionsConfig, { ask: ["command(*)", "unsandboxed(*)"] });
  assert.equal(
    sent[0].cascadeConfig.plannerConfig.toolConfig.permissionConfig.effectivePermissionPreset,
    "AGENT_PERMISSION_PRESET_REQUEST_REVIEW"
  );
  assert.deepEqual(sent[1].permissionsConfig, { ask: ["unsandboxed(*)"] });
  assert.deepEqual(sent[3].permissionsConfig, { allow: ["command(*)", "unsandboxed(*)"] });
});

test("getCascadeLiveState extracts errorSteps and sets latestError only when turn ends in error", async () => {
  const errStep = {
    type: "CORTEX_STEP_TYPE_ERROR_MESSAGE",
    status: "CORTEX_STEP_STATUS_DONE",
    metadata: {
      createdAt: "2026-12-12T03:53:38Z",
      sourceTrajectoryStepInfo: { stepIndex: 12 },
    },
    errorMessage: {
      shouldShowUser: true,
      error: {
        userErrorMessage: "Your AI credits balance is too low to continue.",
        shortError: "RESOURCE_EXHAUSTED (code 429): Resource has been exhausted",
        errorCode: 429,
        errorId: "err-2008",
        rpcErrorDetails: [
          JSON.stringify({
            "@type": "type.googleapis.com/google.rpc.ErrorInfo",
            reason: "INSUFFICIENT_G1_CREDITS_BALANCE",
          }),
        ],
      },
    },
  };

  const fetchPendingErr = async () =>
    new Response(
      JSON.stringify({
        steps: [
          { type: "CORTEX_STEP_TYPE_USER_INPUT", status: "CORTEX_STEP_STATUS_DONE" },
          errStep,
        ],
      }),
      { status: 200 }
    );

  const liveErr = await getCascadeLiveState(hub, "conv-err", { fetchFn: fetchPendingErr });
  assert.equal(liveErr.errorSteps.length, 1);
  assert.equal(liveErr.errorSteps[0].index, 12);
  assert.equal(liveErr.errorSteps[0].isInsufficientCredits, true);
  assert.equal(liveErr.latestError.isInsufficientCredits, true);
  assert.equal(liveErr.latestError.errorId, "err-2008");
  assert.match(liveErr.latestError.message, /AI credits balance is too low/);

  const fetchRecovered = async () =>
    new Response(
      JSON.stringify({
        steps: [
          { type: "CORTEX_STEP_TYPE_USER_INPUT", status: "CORTEX_STEP_STATUS_DONE" },
          errStep,
          { type: "CORTEX_STEP_TYPE_USER_INPUT", status: "CORTEX_STEP_STATUS_DONE" },
          {
            type: "CORTEX_STEP_TYPE_PLANNER_RESPONSE",
            status: "CORTEX_STEP_STATUS_DONE",
            plannerResponse: { response: "Recovered now." },
          },
        ],
      }),
      { status: 200 }
    );

  const liveRecovered = await getCascadeLiveState(hub, "conv-rec", { fetchFn: fetchRecovered });
  assert.equal(liveRecovered.errorSteps.length, 1);
  assert.equal(liveRecovered.latestError, null);
});

test("submitInteraction skips GetCascadeTrajectorySteps fast-path when kind permission has trajectoryId and stepIndex", async () => {
  const urls = [];
  const fetchFn = async (url, init) => {
    urls.push(url);
    assert.match(url, /HandleCascadeUserInteraction$/);
    const body = JSON.parse(init.body);
    assert.equal(body.interaction.trajectoryId, "traj-fast");
    assert.equal(body.interaction.stepIndex, 17);
    assert.equal(body.interaction.permission.allow, true);
    assert.equal(body.interaction.permission.scope, "PERMISSION_SCOPE_CONVERSATION");
    return new Response("{}", { status: 200 });
  };
  const res = await submitInteraction(
    hub,
    "conv-fast",
    {
      kind: "permission",
      trajectoryId: "traj-fast",
      stepIndex: 17,
      allow: true,
      scope: "PERMISSION_SCOPE_CONVERSATION",
    },
    { fetchFn }
  );
  assert.equal(urls.length, 1);
  assert.equal(res.ok, true);
  assert.equal(res.stepIndex, 17);
});

test("getRevertPreview and revertCascadeToStep forward exact GetRevertPreview and RevertToCascadeStep RPCs", async () => {
  const calls = [];
  const fetchFn = async (url, init) => {
    calls.push({ url, body: JSON.parse(init.body) });
    if (url.endsWith("GetRevertPreview")) {
      return new Response(
        JSON.stringify({
          codeEditPreviews: [
            {
              fileUri: "file:///C:/repo/src/app.js",
              actionType: "REVERT_ACTION_MODIFY",
              diff: {
                lines: [
                  { text: "const x = 2;", type: "UNIFIED_DIFF_LINE_TYPE_REMOVED" },
                  { text: "const x = 1;", type: "UNIFIED_DIFF_LINE_TYPE_ADDED" },
                ],
              },
            },
          ],
        }),
        { status: 200 }
      );
    }
    return new Response(JSON.stringify({ metadata: { reverted: true } }), { status: 200 });
  };

  const preview = await getRevertPreview(hub, "conv-r", 8, { fetchFn });
  assert.equal(preview.files.length, 1);
  assert.equal(preview.files[0].name, "app.js");
  assert.equal(preview.files[0].added, 1);
  assert.equal(preview.files[0].removed, 1);
  assert.match(preview.files[0].diff, /- const x = 2;/);
  assert.match(calls[0].url, /GetRevertPreview$/);
  assert.equal(calls[0].body.stepIndex, 8);

  const res = await revertCascadeToStep(hub, "conv-r", 8, {
    conversationOnly: true,
    fetchFn,
  });
  assert.equal(res.ok, true);
  assert.equal(res.conversationOnly, true);
  assert.match(calls[1].url, /RevertToCascadeStep$/);
  assert.equal(calls[1].body.cascadeId, "conv-r");
  assert.equal(calls[1].body.stepIndex, 8);
  assert.equal(calls[1].body.conversationOnly, true);
});
