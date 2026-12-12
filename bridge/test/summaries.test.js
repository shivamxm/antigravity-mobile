import test from "node:test";
import assert from "node:assert/strict";
import { mkdtemp, rm, writeFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DatabaseSync } from "node:sqlite";
import { openSummaries, listTasks, getTask, mapStatus, readPinnedIdsFromAnnotations, writePinnedInAnnotation } from "../src/summaries.js";

test("mapStatus normalizes cascade statuses", () => {
  assert.equal(mapStatus("CASCADE_RUN_STATUS_IDLE"), "idle");
  assert.equal(mapStatus("CASCADE_RUN_STATUS_RUNNING"), "running");
  assert.equal(mapStatus("CASCADE_RUN_STATUS_ERROR"), "error");
  assert.equal(mapStatus(""), "unknown");
});

test("listTasks returns newest first and getTask finds one", async () => {
  const dir = await mkdtemp(join(tmpdir(), "agy-sum-"));
  const file = join(dir, "conversation_summaries.db");
  try {
    const setup = new DatabaseSync(file);
    setup.exec(`CREATE TABLE conversation_summaries (
      conversation_id TEXT, title TEXT, preview TEXT, step_count INTEGER,
      status TEXT, not_fully_idle NUMERIC, killed NUMERIC,
      last_modified_time TEXT, last_user_input_time TEXT, workspace_uris TEXT
    )`);
    const insert = setup.prepare(
      "INSERT INTO conversation_summaries VALUES (?,?,?,?,?,?,?,?,?,?)"
    );
    insert.run("a", "Older", "old prompt", 2, "CASCADE_RUN_STATUS_IDLE", 0, 0, "2026-01-01", "2026-01-01", "");
    insert.run("b", "Newer", "new prompt", 5, "CASCADE_RUN_STATUS_RUNNING", 1, 0, "2026-02-01", "2026-02-01", "[\"file:///C:/Users/demo/Projects/test\"]");
    setup.close();

    const db = openSummaries(file);
    try {
      const tasks = listTasks(db, 10);
      assert.equal(tasks.length, 2);
      assert.equal(tasks[0].id, "b");
      assert.equal(tasks[0].status, "running");
      assert.equal(tasks[0].needsAttention, false);
      assert.equal(tasks[0].workspaceName, "test");

      const one = getTask(db, "a");
      assert.equal(one.title, "Older");
      assert.equal(one.status, "idle");
      assert.equal(getTask(db, "missing"), null);
    } finally {
      db.close();
    }
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});

test("readPinnedIdsFromAnnotations reads pinned:true from .pbtxt files", async () => {
  const dir = await mkdtemp(join(tmpdir(), "agy-ann-"));
  try {
    await writeFile(
      join(dir, "2301edd1-dded-469e-acdb-b40fcb33fb5e.pbtxt"),
      "last_user_view_time:{seconds:1792734493 nanos:402000000} pinned:true\n"
    );
    await writeFile(
      join(dir, "047ad7f6-5d16-4ccf-9f34-683c5da6ef57.pbtxt"),
      "last_user_view_time:{seconds:1792734493 nanos:402000000}\n"
    );
    await writeFile(join(dir, "ignored.txt"), "pinned:true\n");

    const pinned = await readPinnedIdsFromAnnotations(dir);
    assert.deepEqual([...pinned], ["2301edd1-dded-469e-acdb-b40fcb33fb5e"]);
    assert.equal((await readPinnedIdsFromAnnotations(join(dir, "missing"))).size, 0);

    await writePinnedInAnnotation(dir, "047ad7f6-5d16-4ccf-9f34-683c5da6ef57", true);
    assert.equal((await readPinnedIdsFromAnnotations(dir)).has("047ad7f6-5d16-4ccf-9f34-683c5da6ef57"), true);

    await writePinnedInAnnotation(dir, "047ad7f6-5d16-4ccf-9f34-683c5da6ef57", false);
    assert.equal((await readPinnedIdsFromAnnotations(dir)).has("047ad7f6-5d16-4ccf-9f34-683c5da6ef57"), false);
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});
