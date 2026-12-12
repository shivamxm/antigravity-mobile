import test from "node:test";
import assert from "node:assert/strict";
import { createServer } from "../src/server.js";

function fakeDeps() {
  return {
    hubInfo: () => ({ pid: 42, httpPort: 59460, version: "2.34.0" }),
    pairingInfo: () => ({
      token: "secret",
      urls: ["http://192.168.1.5:8787"],
      primaryUrl: "http://192.168.1.5:8787",
      pairingUri: "agy://pair?url=http%3A%2F%2F192.168.1.5%3A8787&token=secret",
    }),
    listTasks: async () => [{ id: "a", title: "Task A" }],
    getTask: async (id) => (id === "a" ? { id: "a", title: "Task A" } : null),
    getTaskMetadata: async (id) => ({ conversationId: id, status: "idle" }),
    listArtifacts: async () => [{ name: "plan.md", size: 3 }],
    readArtifact: async (id, name) => ({ name, text: `content of ${id}` }),
    startTask: async (body) => ({ conversationId: "new", prompt: body.prompt, images: body.images }),
    sendMessage: async (id, content, images) => ({ recipientId: id, content, images }),
    submitInteraction: async (id, body) => ({ ok: true, id, ...body }),
    abortTask: async (id) => ({ ok: true, conversationId: id }),
    enqueueMessage: (id, body) => ({ id: "q1", taskId: id, content: body.content }),
    sendQueuedNow: async (id, msgId) => ({ ok: true, id: msgId, taskId: id }),
    updateQueuedMessage: (id, msgId, content) => ({ id: msgId, taskId: id, content }),
    deleteQueuedMessage: (id, msgId) => msgId === "q1",
    getModels: async () => ({ defaultModel: "", models: [] }),
  };
}

async function withServer(fn, overrides = {}) {
  const server = createServer({ token: "secret", deps: { ...fakeDeps(), ...overrides } });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  try {
    await fn(`http://127.0.0.1:${port}`);
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }
}

const auth = { authorization: "Bearer secret" };

test("health is public and reports the hub", async () => {
  await withServer(async (base) => {
    const response = await fetch(`${base}/health`);
    assert.equal(response.status, 200);
    const body = await response.json();
    assert.equal(body.ok, true);
    assert.equal(body.hub.pid, 42);
  });
});

test("task routes require the bearer token", async () => {
  await withServer(async (base) => {
    const denied = await fetch(`${base}/tasks`);
    assert.equal(denied.status, 401);

    const allowed = await fetch(`${base}/tasks`, { headers: auth });
    assert.equal(allowed.status, 200);
    const body = await allowed.json();
    assert.equal(body.tasks[0].id, "a");
  });
});

test("starts a task and sends a message", async () => {
  await withServer(async (base) => {
    const created = await fetch(`${base}/tasks`, {
      method: "POST",
      headers: { ...auth, "content-type": "application/json" },
      body: JSON.stringify({ prompt: "do it" }),
    });
    assert.equal(created.status, 201);
    assert.equal((await created.json()).conversationId, "new");

    const sent = await fetch(`${base}/tasks/a/messages`, {
      method: "POST",
      headers: { ...auth, "content-type": "application/json" },
      body: JSON.stringify({ content: "more" }),
    });
    assert.equal(sent.status, 201);
    assert.equal((await sent.json()).content, "more");
  });
});

test("task detail returns transcript and artifacts; unknown task is 404", async () => {
  await withServer(async (base) => {
    const found = await fetch(`${base}/tasks/a`, { headers: auth });
    assert.equal(found.status, 200);
    assert.equal((await found.json()).title, "Task A");

    const missing = await fetch(`${base}/tasks/zzz`, { headers: auth });
    assert.equal(missing.status, 404);
  });
});

test("invalid JSON body returns 400", async () => {
  await withServer(async (base) => {
    const res = await fetch(`${base}/tasks`, {
      method: "POST",
      headers: { ...auth, "content-type": "application/json" },
      body: "{bad json",
    });
    assert.equal(res.status, 400);
    const body = await res.json();
    assert.match(body.error, /invalid JSON/i);
  });
});

test("serves PWA shell assets publicly", async () => {
  await withServer(async (base) => {
    const html = await fetch(`${base}/`);
    assert.equal(html.status, 200);
    assert.match(html.headers.get("content-type"), /text\/html/);
    assert.match(await html.text(), /Antigravity Remote/);

    const js = await fetch(`${base}/app.js`);
    assert.equal(js.status, 200);
    assert.match(js.headers.get("content-type"), /javascript/);

    const manifest = await fetch(`${base}/manifest.webmanifest`);
    assert.equal(manifest.status, 200);
    assert.equal((await manifest.json()).short_name, "AGY Remote");
  });
});

test("metadata route returns conversation metadata and surfaces 503 IDE_OFFLINE", async () => {
  await withServer(async (base) => {
    const res = await fetch(`${base}/tasks/a/metadata`, { headers: auth });
    assert.equal(res.status, 200);
    assert.equal((await res.json()).metadata.conversationId, "a");
  });

  const server = createServer({
    token: "secret",
    deps: {
      ...fakeDeps(),
      startTask: async () => {
        throw Object.assign(new Error("Antigravity IDE is not running"), {
          statusCode: 503,
          code: "IDE_OFFLINE",
        });
      },
    },
  });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const { port } = server.address();
  try {
    const res = await fetch(`http://127.0.0.1:${port}/tasks`, {
      method: "POST",
      headers: { ...auth, "content-type": "application/json" },
      body: JSON.stringify({ prompt: "hi" }),
    });
    assert.equal(res.status, 503);
    const body = await res.json();
    assert.equal(body.code, "IDE_OFFLINE");
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }
});

test("POST /tasks/:id/interactions forwards interaction payload", async () => {
  await withServer(async (base) => {
    const res = await fetch(`${base}/tasks/a/interactions`, {
      method: "POST",
      headers: { ...auth, "content-type": "application/json" },
      body: JSON.stringify({ allow: true, scope: "PERMISSION_SCOPE_ONCE" }),
    });
    assert.equal(res.status, 200);
    const body = await res.json();
    assert.equal(body.ok, true);
    assert.equal(body.allow, true);
  });
});

test("GET /pairing requires auth and returns LAN pairing info", async () => {
  await withServer(async (base) => {
    const denied = await fetch(`${base}/pairing`);
    assert.equal(denied.status, 401);
    const res = await fetch(`${base}/pairing`, { headers: auth });
    assert.equal(res.status, 200);
    const body = await res.json();
    assert.equal(body.primaryUrl, "http://192.168.1.5:8787");
    assert.match(body.pairingUri, /^agy:\/\/pair\?/);
  });
});

test("POST /tasks/:id/messages and POST /tasks forward images without requiring text", async () => {
  await withServer(async (base) => {
    const msgRes = await fetch(`${base}/tasks/a/messages`, {
      method: "POST",
      headers: { ...auth, "content-type": "application/json" },
      body: JSON.stringify({
        content: "",
        images: [{ mimeType: "image/jpeg", dataBase64: "abc" }],
      }),
    });
    assert.equal(msgRes.status, 201);
    const msgBody = await msgRes.json();
    assert.equal(msgBody.images.length, 1);

    const taskRes = await fetch(`${base}/tasks`, {
      method: "POST",
      headers: { ...auth, "content-type": "application/json" },
      body: JSON.stringify({
        prompt: "",
        images: [{ mimeType: "image/png", dataBase64: "def" }],
      }),
    });
    assert.equal(taskRes.status, 201);
    const taskBody = await taskRes.json();
    assert.equal(taskBody.images.length, 1);
  });
});

test("POST /tasks/:id/abort and queue routes forward operations cleanly", async () => {
  await withServer(async (base) => {
    const abortRes = await fetch(`${base}/tasks/a/abort`, { method: "POST", headers: auth });
    assert.equal(abortRes.status, 200);
    assert.equal((await abortRes.json()).ok, true);

    const qRes = await fetch(`${base}/tasks/a/queue`, {
      method: "POST",
      headers: { ...auth, "content-type": "application/json" },
      body: JSON.stringify({ content: "follow up" }),
    });
    assert.equal(qRes.status, 201);

    const patchRes = await fetch(`${base}/tasks/a/queue/q1`, {
      method: "PATCH",
      headers: { ...auth, "content-type": "application/json" },
      body: JSON.stringify({ content: "edited" }),
    });
    assert.equal(patchRes.status, 200);
    assert.equal((await patchRes.json()).content, "edited");

    const sendNowRes = await fetch(`${base}/tasks/a/queue/q1/send`, {
      method: "POST",
      headers: auth,
    });
    assert.equal(sendNowRes.status, 200);

    const delRes = await fetch(`${base}/tasks/a/queue/q1`, {
      method: "DELETE",
      headers: auth,
    });
    assert.equal(delRes.status, 200);
  });
});

test("GET /models returns live model list with auth", async () => {
  await withServer(
    async (base) => {
      const res = await fetch(`${base}/models`, { headers: auth });
      assert.equal(res.status, 200);
      const body = await res.json();
      assert.equal(body.models.length, 1);
      assert.equal(body.models[0].id, "gemini-4-hydrogen-high");
    },
    {
      getModels: async () => ({
        defaultModel: "MODEL_PLACEHOLDER_M525",
        models: [{ id: "gemini-4-hydrogen-high", label: "Gemini 4 Hydrogen (High)", disabled: false }],
      }),
    }
  );
});

test("GET /tasks/:id/revert-preview and POST /tasks/:id/revert forward cleanly", async () => {
  const seen = [];
  await withServer(
    async (base) => {
      const p = await fetch(`${base}/tasks/c1/revert-preview?stepIndex=5`, { headers: auth });
      assert.equal(p.status, 200);
      const pj = await p.json();
      assert.equal(pj.files[0].name, "a.kt");

      const r = await fetch(`${base}/tasks/c1/revert`, {
        method: "POST",
        headers: { ...auth, "content-type": "application/json" },
        body: JSON.stringify({ stepIndex: 5, conversationOnly: false }),
      });
      assert.equal(r.status, 200);
      assert.deepEqual(seen, [
        { op: "preview", id: "c1", stepIndex: "5" },
        { op: "revert", id: "c1", stepIndex: 5, conversationOnly: false },
      ]);
    },
    {
      getRevertPreview: async (id, stepIndex) => {
        seen.push({ op: "preview", id, stepIndex });
        return { ok: true, stepIndex: Number(stepIndex), files: [{ name: "a.kt", added: 1, removed: 1 }] };
      },
      revertTask: async (id, body) => {
        seen.push({ op: "revert", id, stepIndex: body.stepIndex, conversationOnly: body.conversationOnly });
        return { ok: true, stepIndex: body.stepIndex };
      },
    }
  );
});

test("GET /tasks/search routes before /tasks/:id and returns results", async () => {
  await withServer(
    async (base) => {
      const res = await fetch(`${base}/tasks/search?q=voice`, { headers: auth });
      assert.equal(res.status, 200);
      const body = await res.json();
      assert.equal(body.query, "voice");
      assert.equal(body.results.length, 1);
      assert.equal(body.results[0].id, "c-voice");

      const empty = await fetch(`${base}/tasks/search?q=`, { headers: auth });
      assert.equal(empty.status, 200);
      const emptyBody = await empty.json();
      assert.deepEqual(emptyBody, { query: "", results: [] });
    },
    {
      searchTasks: async (q) => [
        {
          id: "c-voice",
          title: "Voice Mode",
          snippet: `matched ${q}`,
          lastModifiedTime: "2026-12-12T09:56:30Z",
          matchSource: "MATCH_SOURCE_USER",
          matchedStepIndex: 12,
        },
      ],
      getTask: async () => {
        throw new Error("should not route /tasks/search to getTask");
      },
    }
  );
});

test("terminal routes list, create, read, send input, and close", async () => {
  const calls = [];
  await withServer(
    async (base) => {
      const created = await fetch(`${base}/terminals`, {
        method: "POST",
        headers: { ...auth, "content-type": "application/json" },
        body: JSON.stringify({ title: "Shell", cwd: "C:\\proj" }),
      });
      assert.equal(created.status, 201);
      const createdJson = await created.json();
      assert.equal(createdJson.terminal.id, "t1");

      const listRes = await fetch(`${base}/terminals`, { headers: auth });
      assert.equal(listRes.status, 200);
      assert.equal((await listRes.json()).terminals.length, 1);

      const getRes = await fetch(`${base}/terminals/t1?since=5`, { headers: auth });
      assert.equal(getRes.status, 200);
      assert.equal((await getRes.json()).output, "ok\n");

      const inputRes = await fetch(`${base}/terminals/t1/input`, {
        method: "POST",
        headers: { ...auth, "content-type": "application/json" },
        body: JSON.stringify({ input: "git status" }),
      });
      assert.equal(inputRes.status, 200);

      const delRes = await fetch(`${base}/terminals/t1`, { method: "DELETE", headers: auth });
      assert.equal(delRes.status, 200);
      assert.deepEqual(calls, ["create", "list", "get:5", "input:git status", "close:t1"]);
    },
    {
      createTerminal: (b) => {
        calls.push("create");
        return { id: "t1", title: b.title, cwd: b.cwd, running: true };
      },
      listTerminals: () => {
        calls.push("list");
        return [{ id: "t1", title: "Shell", running: true }];
      },
      getTerminal: (_id, opts) => {
        calls.push(`get:${opts.since}`);
        return { terminal: { id: "t1", running: true }, output: "ok\n", offset: 8 };
      },
      sendTerminalInput: (_id, b) => {
        calls.push(`input:${b.input}`);
        return { ok: true };
      },
      closeTerminal: (id) => {
        calls.push(`close:${id}`);
        return true;
      },
    }
  );
});

test("POST /projects creates project with auth", async () => {
  await withServer(
    async (base) => {
      const res = await fetch(`${base}/projects`, {
        method: "POST",
        headers: { ...auth, "content-type": "application/json" },
        body: JSON.stringify({ name: "my-app" }),
      });
      assert.equal(res.status, 201);
      const body = await res.json();
      assert.equal(body.project.name, "my-app");
    },
    {
      createProject: async (b) => ({ name: b.name, path: b.name, absolutePath: `C:\\projects\\${b.name}` }),
    }
  );
});
