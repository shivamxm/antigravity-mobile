import { randomUUID } from "node:crypto";

export function createMessageQueue({ getTask, onDispatch, logger = () => {} }) {
  const queues = new Map();
  const dispatching = new Set();

  function summarize(entry) {
    return {
      id: entry.id,
      content: entry.content,
      imageCount: Array.isArray(entry.images) ? entry.images.length : 0,
      createdAt: entry.createdAt,
    };
  }

  function list(conversationId) {
    return (queues.get(conversationId) || []).map(summarize);
  }

  function enqueue(conversationId, { content = "", images = [], model = "", permissionMode = "" } = {}) {
    const text = String(content || "").trim();
    const imgs = Array.isArray(images) ? images : [];
    if (!text && imgs.length === 0) {
      throw Object.assign(new Error("content or image required"), { statusCode: 400 });
    }
    const entry = {
      id: randomUUID(),
      content: text,
      images: imgs,
      model: String(model || "").trim(),
      permissionMode: String(permissionMode || "").trim(),
      createdAt: new Date().toISOString(),
    };
    const arr = queues.get(conversationId) || [];
    arr.push(entry);
    queues.set(conversationId, arr);
    return summarize(entry);
  }

  function update(conversationId, msgId, content) {
    const arr = queues.get(conversationId);
    if (!arr) return null;
    const item = arr.find((m) => m.id === msgId);
    if (!item) return null;
    const text = String(content || "").trim();
    if (!text && (!item.images || item.images.length === 0)) {
      throw Object.assign(new Error("content required"), { statusCode: 400 });
    }
    item.content = text;
    return summarize(item);
  }

  function remove(conversationId, msgId) {
    const arr = queues.get(conversationId);
    if (!arr) return false;
    const idx = arr.findIndex((m) => m.id === msgId);
    if (idx < 0) return false;
    arr.splice(idx, 1);
    if (arr.length === 0) queues.delete(conversationId);
    return true;
  }

  async function sendNow(conversationId, msgId) {
    const arr = queues.get(conversationId);
    if (!arr) return null;
    const idx = arr.findIndex((m) => m.id === msgId);
    if (idx < 0) return null;
    const [entry] = arr.splice(idx, 1);
    if (arr.length === 0) queues.delete(conversationId);
    await onDispatch(conversationId, entry);
    return { ok: true, id: entry.id };
  }

  async function flushReady() {
    for (const [conversationId, arr] of queues.entries()) {
      if (!arr.length || dispatching.has(conversationId)) continue;
      let task;
      try {
        task = getTask(conversationId);
      } catch {
        continue;
      }
      if (!task || task.status === "running" || task.status === "waiting") continue;
      const next = arr.shift();
      if (arr.length === 0) queues.delete(conversationId);
      dispatching.add(conversationId);
      try {
        await onDispatch(conversationId, next);
      } catch (error) {
        logger(error);
      } finally {
        dispatching.delete(conversationId);
      }
    }
  }

  return { list, enqueue, update, remove, sendNow, flushReady };
}
