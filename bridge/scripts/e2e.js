import { loadConfig } from "../src/config.js";
import { findHub } from "../src/discovery.js";
import { newConversation } from "../src/agentapi.js";
import { openSummaries, getTask } from "../src/summaries.js";
import { readTranscript } from "../src/transcript.js";
import { listArtifacts } from "../src/artifacts.js";
import { join } from "node:path";

const config = loadConfig();
const hub = await findHub({ daemonDir: config.daemonDir });
if (!hub) {
  console.error("No live Antigravity hub found. Start Antigravity first.");
  process.exit(1);
}
console.log(`attached: pid ${hub.pid} at ${hub.address} (${hub.version})`);

const created = await newConversation(
  "Reply with exactly one word: pong",
  { hub, exePath: config.exePath }
);
console.log(`conversation: ${created.conversationId}`);

const summaries = openSummaries(config.summariesDb);
const deadline = Date.now() + 90_000;
let task = null;
while (Date.now() < deadline) {
  task = getTask(summaries, created.conversationId);
  if (task && task.status === "idle" && task.steps >= 2) break;
  await new Promise((resolve) => setTimeout(resolve, 3000));
}

console.log("summary:", JSON.stringify(task, null, 2));

if (task) {
  try {
    const transcript = readTranscript(
      join(config.conversationsDir, `${created.conversationId}.db`),
      {
        jsonlPath: join(
          config.brainDir,
          created.conversationId,
          ".system_generated",
          "logs",
          "transcript.jsonl"
        ),
      }
    );
    console.log("transcript steps:");
    for (const step of transcript.steps.slice(0, 5)) {
      console.log(`  [${step.index}] ${step.text.slice(0, 300)}`);
    }
    const artifacts = await listArtifacts(config.brainDir, created.conversationId);
    console.log(`artifacts: ${artifacts.length}`);
    for (const artifact of artifacts.slice(0, 10)) {
      console.log(`  ${artifact.name} (${artifact.size}b)`);
    }
  } catch (error) {
    console.error("read-back failed:", error.message);
  }
}
