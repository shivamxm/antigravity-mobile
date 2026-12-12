import test from "node:test";
import assert from "node:assert/strict";
import { newConversation, sendMessage, runAgentapi, agentEnv } from "../src/agentapi.js";

const hub = {
  address: "http://127.0.0.1:59460",
  token: "secret-token",
  version: "2.34.0",
};

test("passes the discovery credentials through the environment", () => {
  const env = agentEnv(hub, { PATH: "x" });
  assert.equal(env.ANTIGRAVITY_LS_ADDRESS, hub.address);
  assert.equal(env.ANTIGRAVITY_CSRF_TOKEN, hub.token);
  assert.equal(env.ANTIGRAVITY_LS_VERSION, hub.version);
  assert.equal(env.PATH, "x");
});

test("newConversation forwards prompt, model and env to agentapi", async () => {
  let captured;
  const exec = async (file, args, options) => {
    captured = { file, args, options };
    return {
      stdout: JSON.stringify({
        response: { newConversation: { conversationId: "abc", prompt: "hi" } },
      }),
    };
  };

  const created = await newConversation(
    "hi",
    { hub, exePath: "ls.exe", exec },
    { model: "flash" }
  );

  assert.equal(created.conversationId, "abc");
  assert.deepEqual(captured.args, [
    "agentapi",
    "new-conversation",
    "--model=flash",
    "hi",
  ]);
  assert.equal(captured.file, "ls.exe");
  assert.equal(captured.options.env.ANTIGRAVITY_CSRF_TOKEN, "secret-token");
});

test("omits --model when no model is requested", async () => {
  let capturedArgs;
  const exec = async (_file, args) => {
    capturedArgs = args;
    return {
      stdout: JSON.stringify({
        response: { newConversation: { conversationId: "abc" } },
      }),
    };
  };
  await newConversation("hi", { hub, exePath: "ls.exe", exec });
  assert.deepEqual(capturedArgs, ["agentapi", "new-conversation", "hi"]);
});

test("surfaces agentapi error JSON as an error", async () => {
  const exec = async () => ({
    stdout: JSON.stringify({ response: {}, error: "missing CSRF token" }),
  });
  await assert.rejects(
    () => runAgentapi(["agentapi", "x"], { hub, exePath: "ls.exe", exec }),
    /missing CSRF token/
  );
});

test("sendMessage targets the conversation id", async () => {
  let capturedArgs;
  const exec = async (_file, args) => {
    capturedArgs = args;
    return {
      stdout: JSON.stringify({
        response: { sendMessage: { recipientId: "abc", content: "hello" } },
      }),
    };
  };
  const result = await sendMessage("abc", "hello", { hub, exePath: "ls.exe", exec });
  assert.deepEqual(capturedArgs, ["agentapi", "send-message", "abc", "hello"]);
  assert.equal(result.recipientId, "abc");
});
