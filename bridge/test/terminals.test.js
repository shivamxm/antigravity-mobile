import test from "node:test";
import assert from "node:assert/strict";
import { createTerminalManager, inferProjectDirFromSteps } from "../src/terminals.js";

test("createTerminalManager creates, writes, streams incremental output, and closes", async () => {
  const manager = createTerminalManager({ defaultCwd: process.cwd() });
  const term = manager.create({ title: "Test Shell" });
  assert.ok(term.id);
  assert.equal(term.title, "Test Shell");
  assert.equal(term.running, true);

  const initial = manager.get(term.id, { since: 0 });
  assert.ok(initial.output.includes(term.cwd));
  const offset1 = initial.offset;

  manager.sendInput(term.id, { input: "Write-Output 'PING_TERM_OK'" });

  let collected = "";
  const deadline = Date.now() + 4000;
  while (Date.now() < deadline) {
    const snap = manager.get(term.id, { since: offset1 });
    if (snap.output.includes("PING_TERM_OK")) {
      collected = snap.output;
      break;
    }
    await new Promise((r) => setTimeout(r, 80));
  }

  assert.ok(collected.includes("PS> Write-Output 'PING_TERM_OK'"));
  assert.ok(collected.includes("PING_TERM_OK"));
  assert.equal(manager.list().length, 1);

  assert.equal(manager.close(term.id), true);
  assert.equal(manager.list().length, 0);
  manager.closeAll();
});

test("inferProjectDirFromSteps extracts project root from recent tool path", () => {
  const cwd = process.cwd();
  const parent = cwd.split(/[\\/]/).slice(0, -1).join("\\");
  const projName = cwd.split(/[\\/]/).pop();
  const inferred = inferProjectDirFromSteps(
    [{ tools: [{ path: `${cwd}\\src\\terminals.js` }] }],
    parent
  );
  assert.equal(inferred.toLowerCase(), `${parent}\\${projName}`.toLowerCase());
});
