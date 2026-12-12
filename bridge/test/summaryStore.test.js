import test from "node:test";
import assert from "node:assert/strict";
import { mkdtemp, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DatabaseSync } from "node:sqlite";
import { createSummaryStore } from "../src/summaryStore.js";

test("serves empty results when the summaries DB does not exist yet", async () => {
  const dir = await mkdtemp(join(tmpdir(), "agy-store-"));
  try {
    const store = createSummaryStore({ dbPath: join(dir, "missing.db") });
    assert.deepEqual(store.listTasks(10), []);
    assert.equal(store.getTask("x"), null);
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});

test("retries after a failed open and then serves rows", async () => {
  const dir = await mkdtemp(join(tmpdir(), "agy-store-"));
  const file = join(dir, "conversation_summaries.db");
  try {
    const setup = new DatabaseSync(file);
    setup.exec(`CREATE TABLE conversation_summaries (
      conversation_id TEXT, title TEXT, preview TEXT, step_count INTEGER,
      status TEXT, not_fully_idle NUMERIC, killed NUMERIC,
      last_modified_time TEXT, last_user_input_time TEXT, workspace_uris TEXT
    )`);
    setup
      .prepare("INSERT INTO conversation_summaries VALUES (?,?,?,?,?,?,?,?,?,?)")
      .run("a", "Title", "preview", 1, "CASCADE_RUN_STATUS_IDLE", 0, 0, "2026-01-01", "2026-01-01", "");
    setup.close();

    let attempts = 0;
    const open = (dbPath) => {
      attempts += 1;
      if (attempts === 1) throw new Error("SQLITE_BUSY");
      return new DatabaseSync(dbPath, { readOnly: true });
    };
    const store = createSummaryStore({ dbPath: file, open });

    assert.deepEqual(store.listTasks(10), []);
    const task = store.getTask("a");
    assert.equal(task.id, "a");
    assert.equal(attempts, 2);
    store.close();
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});
