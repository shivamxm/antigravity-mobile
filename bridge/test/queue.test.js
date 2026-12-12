import test from "node:test";
import assert from "node:assert/strict";
import { createMessageQueue } from "../src/queue.js";

test("createMessageQueue enqueues, edits, deletes, and flushes only when task is idle", async () => {
  let status = "running";
  const sent = [];
  const queue = createMessageQueue({
    getTask: () => ({ id: "c1", status }),
    onDispatch: async (id, entry) => {
      sent.push({ id, content: entry.content });
    },
  });

  const item1 = queue.enqueue("c1", { content: "first" });
  const item2 = queue.enqueue("c1", { content: "second" });
  assert.equal(queue.list("c1").length, 2);

  const edited = queue.update("c1", item1.id, "first edited");
  assert.equal(edited.content, "first edited");

  await queue.flushReady();
  assert.equal(sent.length, 0);

  status = "idle";
  await queue.flushReady();
  assert.deepEqual(sent, [{ id: "c1", content: "first edited" }]);
  assert.equal(queue.list("c1").length, 1);

  assert.equal(queue.remove("c1", item2.id), true);
  assert.equal(queue.list("c1").length, 0);
});

test("createMessageQueue sendNow dispatches a queued item immediately", async () => {
  const sent = [];
  const queue = createMessageQueue({
    getTask: () => ({ id: "c1", status: "running" }),
    onDispatch: async (id, entry) => {
      sent.push({ id, content: entry.content });
    },
  });

  const item = queue.enqueue("c1", { content: "urgent" });
  const res = await queue.sendNow("c1", item.id);
  assert.equal(res.ok, true);
  assert.deepEqual(sent, [{ id: "c1", content: "urgent" }]);
  assert.equal(queue.list("c1").length, 0);
});
