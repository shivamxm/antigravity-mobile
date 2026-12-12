import test from "node:test";
import assert from "node:assert/strict";
import { mkdtemp, rm, writeFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DatabaseSync } from "node:sqlite";
import { cleanRuns, normalizeLsStep, printableRuns, readTranscript } from "../src/transcript.js";

test("cleanRuns drops ids and stack lines but keeps prose", () => {
  const runs = [
    "a48f1342-ccbe-4c1c-87eb-d0f603eee98e",
    "Reply with exactly one word: pong",
    "google3/third_party/x.go:336",
    "pong",
  ];
  const cleaned = cleanRuns(runs);
  assert.ok(cleaned.includes("Reply with exactly one word: pong"));
  assert.ok(cleaned.includes("pong"));
  assert.ok(!cleaned.some((text) => text.includes("google3/")));
  assert.ok(!cleaned.some((text) => text.startsWith("a48f1342")));
});

test("printableRuns only returns printable sequences", () => {
  const runs = printableRuns(Buffer.from("\x00\x01hello world\x02"));
  assert.deepEqual(runs, ["hello world"]);
});

test("readTranscript extracts prompt and reply from step blobs", async () => {
  const dir = await mkdtemp(join(tmpdir(), "agy-tr-"));
  const file = join(dir, "c.db");
  try {
    const db = new DatabaseSync(file);
    db.exec(
      "CREATE TABLE steps (idx INTEGER, step_type INTEGER, status INTEGER, metadata BLOB, step_payload BLOB)"
    );
    const insert = db.prepare("INSERT INTO steps VALUES (?,?,?,?,?)");
    insert.run(
      0,
      14,
      3,
      Buffer.from("$e889a4bf-a2b9-4283-be0f-ac618f9cd47e"),
      Buffer.from("Reply with exactly one word: pong")
    );
    insert.run(
      1,
      15,
      3,
      Buffer.from("$e889a4bf-a2b9-4283-be0f-ac618f9cd47e"),
      Buffer.from("pong   failed to construct executor google3/x.go:336")
    );
    db.close();

    const transcript = readTranscript(file);
    assert.equal(transcript.heuristic, true);
    assert.equal(transcript.steps.length, 2);
    const joined = transcript.steps.map((step) => step.text).join(" ");
    assert.ok(joined.includes("Reply with exactly one word: pong"));
    assert.ok(joined.includes("pong"));
    assert.ok(!joined.includes("e889a4bf"));
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});

test("readTranscript prefers the structured JSONL transcript", async () => {
  const dir = await mkdtemp(join(tmpdir(), "agy-jsonl-"));
  const jsonlPath = join(dir, "transcript.jsonl");
  try {
    const lines = [
      {
        step_index: 0,
        source: "USER_EXPLICIT",
        type: "USER_INPUT",
        status: "DONE",
        content: "<USER_REQUEST>\nReply with exactly one word: pong\n</USER_REQUEST>\n<ADDITIONAL_METADATA>\nnow\n</ADDITIONAL_METADATA>",
      },
      {
        step_index: 1,
        source: "MODEL",
        type: "PLANNER_RESPONSE",
        status: "DONE",
        model: "gemini-4-hydrogen-tiered-high",
        content: "pong",
      },
    ];
    await writeFile(jsonlPath, lines.map((line) => JSON.stringify(line)).join("\n"));
    const transcript = readTranscript(join(dir, "missing.db"), { jsonlPath });
    assert.equal(transcript.heuristic, false);
    assert.equal(transcript.source, "jsonl");
    assert.equal(transcript.steps[0].text, "Reply with exactly one word: pong");
    assert.equal(transcript.steps[1].text, "pong");
    assert.equal(transcript.steps[1].model, "gemini-4-hydrogen-tiered-high");
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});

test("readTranscript surfaces ask_question tool calls from JSONL", async () => {
  const dir = await mkdtemp(join(tmpdir(), "agy-ask-"));
  const jsonlPath = join(dir, "transcript.jsonl");
  try {
    const line = {
      step_index: 5,
      source: "MODEL",
      type: "PLANNER_RESPONSE",
      status: "DONE",
      model: "gemini-4-hydrogen-high",
      tool_calls: [
        {
          name: "ask_question",
          args: {
            questions: JSON.stringify([
              {
                question: "Pick transport?",
                options: ["Relay", "Tailscale"],
                is_multi_select: false,
              },
            ]),
          },
        },
      ],
    };
    await writeFile(jsonlPath, JSON.stringify(line) + "\n");
    const transcript = readTranscript(join(dir, "missing.db"), { jsonlPath });
    assert.equal(transcript.steps.length, 1);
    assert.equal(transcript.steps[0].questions.length, 1);
    assert.equal(transcript.steps[0].questions[0].question, "Pick transport?");
    assert.match(transcript.steps[0].text, /Pick transport\?/);
    assert.match(transcript.steps[0].text, /Relay/);
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});

test("readTranscript surfaces focus, planSteps, permissions, and tool activity", async () => {
  const dir = await mkdtemp(join(tmpdir(), "agy-tools-"));
  const jsonlPath = join(dir, "transcript.jsonl");
  try {
    const lines = [
      {
        step_index: 1,
        source: "MODEL",
        type: "PLANNER_RESPONSE",
        status: "DONE",
        created_at: "2026-12-11T14:00:00Z",
        tool_calls: [
          { name: "update_focus", args: { focus: "\"Running tests\"" } },
          {
            name: "update_steps",
            args: {
              steps: JSON.stringify([
                { title: "Edit server", status: "done" },
                { title: "Run tests", status: "in_progress" },
              ]),
            },
          },
          {
            name: "run_command",
            args: { toolSummary: "\"Execute npm test\"" },
          },
          {
            name: "read_file",
            args: { Path: "src/app.js", StartLine: 1, EndLine: 120 },
          },
          {
            name: "edit_file",
            args: {
              Path: "src/app.js",
              Target: "const a = 1;\nconst keep = true;\nconst b = 2;",
              Replacement: "const a = 10;\nconst keep = true;\nconst b = 3;\nconst c = 4;",
            },
          },
        ],
      },
      {
        step_index: 2,
        source: "USER",
        type: "USER_INPUT",
        status: "DONE",
        media: [{ mime_type: "image/jpeg", uri: "C:/brain/c1/.user_uploaded/photo.jpg" }],
        content: "<USER_REQUEST>\nlook at this\n</USER_REQUEST>",
      },
      {
        step_index: 3,
        source: "MODEL",
        type: "PLANNER_RESPONSE",
        status: "DONE",
        tool_calls: [
          {
            name: "ask_permission",
            args: { reason: "Allow deploy", command: "npm publish" },
          },
        ],
      },
    ];
    await writeFile(jsonlPath, lines.map((l) => JSON.stringify(l)).join("\n"));
    const transcript = readTranscript(join(dir, "missing.db"), { jsonlPath });
    assert.equal(transcript.focus, "Running tests");
    assert.deepEqual(transcript.planSteps, [
      { title: "Edit server", status: "done" },
      { title: "Run tests", status: "in_progress" },
    ]);
    assert.equal(transcript.steps[0].tools.length, 5);
    assert.equal(transcript.steps[0].checklist.length, 2);
    assert.equal(transcript.steps[0].createdAt, "2026-12-11T14:00:00Z");
    assert.equal(transcript.steps[0].tools[3].detail, "app.js #L1-120");
    assert.equal(transcript.steps[0].tools[3].path, "src/app.js");
    assert.equal(transcript.steps[0].tools[4].added, 3);
    assert.equal(transcript.steps[0].tools[4].removed, 2);
    assert.match(transcript.steps[0].tools[4].diff, /- const a = 1;/);
    assert.match(transcript.steps[0].tools[4].diff, /\+ const a = 10;/);
    assert.equal(transcript.steps[1].media[0].name, "photo.jpg");
    assert.equal(transcript.steps[1].media[0].path, ".user_uploaded/photo.jpg");
    assert.match(transcript.steps[0].text, /run_command: Execute npm test/);
    assert.equal(transcript.steps[2].permissions[0].title, "Allow deploy");
    assert.equal(transcript.steps[2].permissions[0].detail, "npm publish");
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});

test("fromJsonl preserves ERROR_MESSAGE steps that populate error without content", async () => {
  const dir = await mkdtemp(join(tmpdir(), "agy-err-jsonl-"));
  try {
    const jsonlPath = join(dir, "transcript.jsonl");
    await writeFile(
      jsonlPath,
      JSON.stringify({
        step_index: 9,
        source: "SYSTEM",
        type: "ERROR_MESSAGE",
        status: "DONE",
        error: "RESOURCE_EXHAUSTED (code 429): Resource has been exhausted.",
        created_at: "2026-12-12T04:00:00Z",
      })
    );
    const transcript = readTranscript(join(dir, "missing.db"), { jsonlPath });
    assert.equal(transcript.steps.length, 1);
    assert.equal(transcript.steps[0].type, "ERROR_MESSAGE");
    assert.match(transcript.steps[0].text, /RESOURCE_EXHAUSTED/);
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});

test("normalizeLsStep and fromJsonl extract thinking and thinkingDurationMs even before text/tools arrive", async () => {
  const { step: lsThinkingOnly } = normalizeLsStep(
    {
      type: "CORTEX_STEP_TYPE_PLANNER_RESPONSE",
      status: "CORTEX_STEP_STATUS_GENERATING",
      metadata: { source: "CORTEX_STEP_SOURCE_MODEL", createdAt: "2026-12-12T06:26:31Z" },
      plannerResponse: {
        thinking: "Checking why thinking blocks are missing...",
        thinkingDuration: "9.238937300s",
      },
    },
    12
  );
  assert.ok(lsThinkingOnly);
  assert.equal(lsThinkingOnly.thinking, "Checking why thinking blocks are missing...");
  assert.equal(lsThinkingOnly.thinkingDurationMs, 9239);

  const dir = await mkdtemp(join(tmpdir(), "agy-think-jsonl-"));
  try {
    const jsonlPath = join(dir, "transcript.jsonl");
    await writeFile(
      jsonlPath,
      JSON.stringify({
        step_index: 4,
        source: "MODEL",
        type: "PLANNER_RESPONSE",
        status: "DONE",
        thinking: "Reasoned through options first.",
        content: "Here is the answer.",
      })
    );
    const transcript = readTranscript(join(dir, "missing.db"), { jsonlPath });
    assert.equal(transcript.steps.length, 1);
    assert.equal(transcript.steps[0].thinking, "Reasoned through options first.");
    assert.equal(transcript.steps[0].text, "Here is the answer.");
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});

