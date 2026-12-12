import { execFile as execFileCallback } from "node:child_process";
import { promisify } from "node:util";

const defaultExec = promisify(execFileCallback);

export function agentEnv(hub, base = process.env) {
  return {
    ...base,
    ANTIGRAVITY_LS_ADDRESS: hub.address,
    ANTIGRAVITY_CSRF_TOKEN: hub.token,
    ANTIGRAVITY_LS_VERSION: hub.version || "",
  };
}

export async function runAgentapi(
  args,
  { hub, exePath, exec = defaultExec, timeout = 120000 } = {}
) {
  if (!hub) throw new Error("no Antigravity server attached");
  let stdout;
  try {
    const result = await exec(exePath, args, {
      env: agentEnv(hub),
      timeout,
      maxBuffer: 16 * 1024 * 1024,
      windowsHide: true,
    });
    stdout = result.stdout;
  } catch (error) {
    const detail = (error.stdout || "") + (error.stderr || "") || error.message;
    throw new Error(`agentapi failed: ${String(detail).trim()}`);
  }
  let parsed;
  try {
    parsed = JSON.parse(stdout);
  } catch {
    throw new Error(`agentapi returned non-JSON: ${String(stdout).slice(0, 200)}`);
  }
  if (parsed && parsed.error) throw new Error(parsed.error);
  return parsed?.response ?? parsed;
}

export async function newConversation(prompt, ctx, { model, title } = {}) {
  const args = ["agentapi", "new-conversation"];
  if (model) args.push(`--model=${model}`);
  if (title) args.push(`--title=${title}`);
  args.push(prompt);
  const response = await runAgentapi(args, ctx);
  const created = response?.newConversation ?? response;
  if (!created?.conversationId) {
    throw new Error("new-conversation returned no conversationId");
  }
  return created;
}

export async function sendMessage(conversationId, content, ctx) {
  const response = await runAgentapi(
    ["agentapi", "send-message", conversationId, content],
    ctx
  );
  return response?.sendMessage ?? response;
}

export async function getMetadata(conversationId, ctx) {
  const response = await runAgentapi(
    ["agentapi", "get-conversation-metadata", conversationId],
    ctx
  );
  return response?.conversationMetadata ?? response;
}
