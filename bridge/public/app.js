const TOKEN_KEY = "agy_remote_token";

const els = {
  hubStatus: document.getElementById("hubStatus"),
  banner: document.getElementById("banner"),
  refreshBtn: document.getElementById("refreshBtn"),
  tokenBtn: document.getElementById("tokenBtn"),
  newTaskBtn: document.getElementById("newTaskBtn"),
  searchInput: document.getElementById("searchInput"),
  taskList: document.getElementById("taskList"),
  emptyState: document.getElementById("emptyState"),
  detailContent: document.getElementById("detailContent"),
  backBtn: document.getElementById("backBtn"),
  detailTitle: document.getElementById("detailTitle"),
  detailSub: document.getElementById("detailSub"),
  detailBadge: document.getElementById("detailBadge"),
  artifactCount: document.getElementById("artifactCount"),
  liveBar: document.getElementById("liveBar"),
  focusText: document.getElementById("focusText"),
  planChecklist: document.getElementById("planChecklist"),
  transcriptView: document.getElementById("transcriptView"),
  artifactsView: document.getElementById("artifactsView"),
  pendingBox: document.getElementById("pendingBox"),
  replyForm: document.getElementById("replyForm"),
  replyInput: document.getElementById("replyInput"),
  sendBtn: document.getElementById("sendBtn"),
  tokenDialog: document.getElementById("tokenDialog"),
  tokenForm: document.getElementById("tokenForm"),
  tokenInput: document.getElementById("tokenInput"),
  pairSection: document.getElementById("pairSection"),
  pairQr: document.getElementById("pairQr"),
  pairUrlText: document.getElementById("pairUrlText"),
  clearTokenBtn: document.getElementById("clearTokenBtn"),
  cancelTokenBtn: document.getElementById("cancelTokenBtn"),
  newTaskDialog: document.getElementById("newTaskDialog"),
  newTaskForm: document.getElementById("newTaskForm"),
  newPromptInput: document.getElementById("newPromptInput"),
  newTitleInput: document.getElementById("newTitleInput"),
  newModelInput: document.getElementById("newModelInput"),
  cancelNewTaskBtn: document.getElementById("cancelNewTaskBtn"),
  createTaskBtn: document.getElementById("createTaskBtn"),
  artifactDialog: document.getElementById("artifactDialog"),
  artifactName: document.getElementById("artifactName"),
  artifactBody: document.getElementById("artifactBody"),
  closeArtifactBtn: document.getElementById("closeArtifactBtn"),
};

const state = {
  token: localStorage.getItem(TOKEN_KEY) || "",
  tasks: [],
  selectedId: null,
  selectedTask: null,
  activeTab: "transcript",
  filter: "",
  lastRenderedId: null,
  lastTranscriptSig: "",
  lastPendingSig: "",
  forceScrollBottom: false,
};

function showBanner(msg) {
  if (!msg) {
    els.banner.classList.add("hidden");
    els.banner.textContent = "";
    return;
  }
  els.banner.textContent = msg;
  els.banner.classList.remove("hidden");
}

async function api(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (state.token) headers.authorization = `Bearer ${state.token}`;
  if (options.body && !headers["content-type"]) {
    headers["content-type"] = "application/json";
  }
  const res = await fetch(path, { ...options, headers });
  const data = await res.json().catch(() => ({}));
  if (res.status === 401) {
    showBanner("Unauthorized — tap Token and paste your .agy-remote-token.");
    throw new Error("unauthorized");
  }
  if (!res.ok) {
    throw new Error(data.error || `HTTP ${res.status}`);
  }
  return data;
}

function formatTime(iso) {
  if (!iso) return "";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return d.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
}

function badgeClass(task) {
  if (task.needsAttention) return "attention";
  if (task.status === "idle") return "idle";
  if (task.status === "running" || task.status === "waiting") return "running";
  return "";
}

function badgeLabel(task) {
  if (task.needsAttention) return "attention";
  return task.status || "unknown";
}

async function refreshHealth() {
  try {
    const data = await api("/health");
    if (data.hub) {
      const mode = data.hub.headless ? "Headless" : "IDE";
      els.hubStatus.textContent = `Connected (${mode}) • PID ${data.hub.pid} • v${data.hub.version || "?"}`;
      els.hubStatus.className = "hub-status ok";
    } else {
      els.hubStatus.textContent = "Bridge up • Offline (open Antigravity or run npm run login)";
      els.hubStatus.className = "hub-status warn";
    }
  } catch {
    els.hubStatus.textContent = "Bridge unreachable";
    els.hubStatus.className = "hub-status warn";
  }
}

function renderTaskList() {
  const q = state.filter.trim().toLowerCase();
  const filtered = q
    ? state.tasks.filter(
        (t) =>
          (t.title || "").toLowerCase().includes(q) ||
          (t.preview || "").toLowerCase().includes(q) ||
          t.id.toLowerCase().includes(q)
      )
    : state.tasks;

  els.taskList.replaceChildren();
  if (!filtered.length) {
    const empty = document.createElement("div");
    empty.className = "empty-state";
    empty.textContent = state.token ? "No tasks found." : "Tap Token to connect.";
    els.taskList.append(empty);
    return;
  }

  for (const task of filtered) {
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = `task-card${task.id === state.selectedId ? " active" : ""}`;
    btn.addEventListener("click", () => selectTask(task.id));

    const row = document.createElement("div");
    row.className = "task-row";

    const title = document.createElement("div");
    title.className = "task-title";
    title.textContent = task.title || task.id;

    const badge = document.createElement("span");
    badge.className = `badge ${badgeClass(task)}`;
    badge.textContent = badgeLabel(task);

    row.append(title, badge);

    const preview = document.createElement("div");
    preview.className = "task-preview";
    preview.textContent = task.preview || "";

    const foot = document.createElement("div");
    foot.className = "task-foot";
    const steps = document.createElement("span");
    steps.textContent = `${task.steps ?? 0} steps`;
    const time = document.createElement("span");
    time.textContent = formatTime(task.modifiedAt);
    foot.append(steps, time);

    btn.append(row, preview, foot);
    els.taskList.append(btn);
  }
}

function cleanSystemText(text) {
  const match = text.match(/content=([^\n<]+)/);
  return match ? `Follow-up: ${match[1]}` : text;
}

function renderPendingBox(task) {
  const pending = task.pendingInteractions || [];
  const sig = `${task.id}:${JSON.stringify(pending)}`;
  if (sig === state.lastPendingSig) return;
  state.lastPendingSig = sig;
  els.pendingBox.replaceChildren();
  if (!pending.length) {
    els.pendingBox.classList.add("hidden");
    els.replyInput.placeholder = "Send a follow-up message…";
    return;
  }

  els.pendingBox.classList.remove("hidden");
  const first = pending[0];
  if (first.kind === "askQuestion") {
    els.replyInput.placeholder = "Type a custom answer to resolve the prompt…";
  }

  for (const item of pending) {
    const card = document.createElement("div");
    card.className = "pending-card";

    const head = document.createElement("div");
    head.className = "pending-head";
    head.textContent =
      item.kind === "askQuestion"
        ? "Action Required • Answer Prompt"
        : item.kind === "permission"
        ? "Permission Required"
        : item.kind === "runCommand"
        ? "Confirm Command"
        : `Action Required (${item.kind})`;
    card.append(head);

    if (item.kind === "askQuestion") {
      const qs = item.questions || [];
      const selections = qs.map(() => new Set());
      const singleTapMode = qs.length === 1 && !qs[0].multiSelect;

      qs.forEach((q, qIdx) => {
        const qWrap = document.createElement("div");
        qWrap.className = "question-block";

        const qTitle = document.createElement("div");
        qTitle.className = "question-title";
        qTitle.textContent = q.question;
        qWrap.append(qTitle);

        for (const opt of q.options || []) {
          const btn = document.createElement("button");
          btn.type = "button";
          btn.className = "question-opt";
          btn.textContent = opt.text;
          btn.addEventListener("click", async () => {
            if (singleTapMode) {
              btn.disabled = true;
              try {
                await submitInteraction(task.id, {
                  trajectoryId: item.trajectoryId,
                  stepIndex: item.stepIndex,
                  selectedOptionIds: [opt.id],
                });
              } finally {
                btn.disabled = false;
              }
              return;
            }
            if (q.multiSelect) {
              if (selections[qIdx].has(opt.id)) selections[qIdx].delete(opt.id);
              else selections[qIdx].add(opt.id);
            } else {
              selections[qIdx].clear();
              selections[qIdx].add(opt.id);
            }
            qWrap.querySelectorAll(".question-opt").forEach((el, i) => {
              const id = q.options[i]?.id;
              el.classList.toggle("selected", selections[qIdx].has(id));
            });
          });
          qWrap.append(btn);
        }
        card.append(qWrap);
      });

      const actions = document.createElement("div");
      actions.className = "pending-actions";
      if (!singleTapMode) {
        const submitBtn = document.createElement("button");
        submitBtn.type = "button";
        submitBtn.className = "btn btn-primary";
        submitBtn.textContent = "Submit";
        submitBtn.addEventListener("click", () =>
          submitInteraction(task.id, {
            trajectoryId: item.trajectoryId,
            stepIndex: item.stepIndex,
            responses: qs.map((_, i) => ({
              selectedOptionIds: [...selections[i]],
            })),
          })
        );
        actions.append(submitBtn);
      }
      const skipBtn = document.createElement("button");
      skipBtn.type = "button";
      skipBtn.className = "btn btn-ghost";
      skipBtn.textContent = "Skip";
      skipBtn.addEventListener("click", () =>
        submitInteraction(task.id, {
          trajectoryId: item.trajectoryId,
          stepIndex: item.stepIndex,
          skipped: true,
        })
      );
      actions.append(skipBtn);
      card.append(actions);
    } else if (item.kind === "permission") {
      const desc = document.createElement("div");
      desc.className = "question-title";
      desc.textContent = item.actionDescription || "Permission requested";
      card.append(desc);

      if (item.target) {
        const code = document.createElement("pre");
        code.className = "pending-code";
        code.textContent = item.target;
        card.append(code);
      }

      const actions = document.createElement("div");
      actions.className = "pending-actions";
      for (const [label, cls, payload] of [
        ["Allow Once", "btn btn-primary", { allow: true, scope: "PERMISSION_SCOPE_ONCE" }],
        ["Allow Chat", "btn", { allow: true, scope: "PERMISSION_SCOPE_CONVERSATION" }],
        ["Deny", "btn btn-ghost", { allow: false }],
      ]) {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = cls;
        btn.textContent = label;
        btn.addEventListener("click", () =>
          submitInteraction(task.id, {
            trajectoryId: item.trajectoryId,
            stepIndex: item.stepIndex,
            ...payload,
          })
        );
        actions.append(btn);
      }
      card.append(actions);
    } else if (item.kind === "runCommand") {
      const code = document.createElement("pre");
      code.className = "pending-code";
      code.textContent = item.proposedCommandLine || "";
      card.append(code);

      const actions = document.createElement("div");
      actions.className = "pending-actions";
      for (const [label, cls, confirm] of [
        ["Run", "btn btn-primary", true],
        ["Reject", "btn btn-ghost", false],
      ]) {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = cls;
        btn.textContent = label;
        btn.addEventListener("click", () =>
          submitInteraction(task.id, {
            trajectoryId: item.trajectoryId,
            stepIndex: item.stepIndex,
            confirm,
          })
        );
        actions.append(btn);
      }
      card.append(actions);
    }

    els.pendingBox.append(card);
  }
}

async function submitInteraction(taskId, payload) {
  try {
    await api(`/tasks/${encodeURIComponent(taskId)}/interactions`, {
      method: "POST",
      body: JSON.stringify(payload),
    });
    showBanner("");
    state.forceScrollBottom = true;
    await Promise.all([refreshSelected(), refreshTasks()]);
  } catch (err) {
    showBanner(err.message);
  }
}

function renderDetail(task) {
  state.selectedTask = task;
  els.emptyState.classList.add("hidden");
  els.detailContent.classList.remove("hidden");

  els.detailTitle.textContent = task.title || task.id;
  els.detailSub.textContent = `${task.id.slice(0, 8)} • ${task.steps ?? 0} steps • ${task.transcript?.source || "none"}`;
  els.detailBadge.className = `badge ${badgeClass(task)}`;
  els.detailBadge.textContent = badgeLabel(task);
  renderPendingBox(task);

  const focus = task.transcript?.focus || "";
  const planSteps = task.transcript?.planSteps || [];
  if (focus || planSteps.length) {
    els.liveBar.classList.remove("hidden");
    if (focus) {
      els.focusText.textContent = focus;
      els.focusText.classList.remove("hidden");
    } else {
      els.focusText.classList.add("hidden");
    }
    els.planChecklist.replaceChildren();
    if (planSteps.length) {
      for (const ps of planSteps) {
        const item = document.createElement("span");
        item.className = `plan-chip ${ps.status}`;
        const mark = ps.status === "done" ? "✓" : ps.status === "in_progress" ? "▸" : "•";
        item.textContent = `${mark} ${ps.title}`;
        els.planChecklist.append(item);
      }
      els.planChecklist.classList.remove("hidden");
    } else {
      els.planChecklist.classList.add("hidden");
    }
  } else {
    els.liveBar.classList.add("hidden");
  }

  const steps = task.transcript?.steps || [];
  const lastStep = steps[steps.length - 1];
  const transcriptSig = `${task.id}:${steps.length}:${lastStep?.index ?? ""}:${lastStep?.text || ""}`;
  const isNewTask = state.lastRenderedId !== task.id;
  if (isNewTask || transcriptSig !== state.lastTranscriptSig) {
    const prevScrollTop = els.transcriptView.scrollTop;
    const wasAtBottom =
      els.transcriptView.scrollHeight -
        els.transcriptView.scrollTop -
        els.transcriptView.clientHeight <
      80;

    state.lastRenderedId = task.id;
    state.lastTranscriptSig = transcriptSig;

    els.transcriptView.replaceChildren();
    if (!steps.length) {
      const empty = document.createElement("div");
      empty.className = "empty-state";
      empty.textContent = "Waiting for transcript steps…";
      els.transcriptView.append(empty);
    } else {
      for (const step of steps) {
        const card = document.createElement("div");
        const src = (step.source || "").toUpperCase();
        const role = src.includes("USER") ? "user" : src === "SYSTEM" ? "system" : "model";
        card.className = `msg ${role}`;

        const head = document.createElement("div");
        head.className = "msg-head";
        const left = document.createElement("span");
        left.textContent = `#${step.index} ${step.source || step.type || ""}`;
        const right = document.createElement("span");
        right.textContent = step.model || "";
        head.append(left, right);

        const body = document.createElement("div");
        const hasInteractive =
          (Array.isArray(step.questions) && step.questions.length) ||
          (Array.isArray(step.permissions) && step.permissions.length);
        if (hasInteractive) {
          if (step.questions?.length) {
            for (const q of step.questions) {
              const qWrap = document.createElement("div");
              qWrap.className = "question-history";

              const qTitle = document.createElement("div");
              qTitle.className = "question-title";
              qTitle.textContent = `Prompt: ${q.question}`;
              qWrap.append(qTitle);

              if (q.options?.length) {
                const opts = document.createElement("div");
                opts.className = "history-opts";
                for (const opt of q.options) {
                  const pill = document.createElement("span");
                  pill.className = "tool-chip";
                  pill.textContent = opt;
                  opts.append(pill);
                }
                qWrap.append(opts);
              }
              body.append(qWrap);
            }
          }
          if (step.permissions?.length) {
            for (const p of step.permissions) {
              const pDiv = document.createElement("div");
              pDiv.className = "question-history";
              pDiv.textContent = p.detail
                ? `Permission: ${p.title} (${p.detail})`
                : `Permission: ${p.title}`;
              body.append(pDiv);
            }
          }
        } else if (step.tools?.length && !step.text?.includes("\n")) {
          const chips = document.createElement("div");
          chips.className = "tool-chips";
          for (const t of step.tools) {
            const chip = document.createElement("span");
            chip.className = "tool-chip";
            chip.textContent = t.detail ? `${t.name}: ${t.detail}` : t.name;
            chips.append(chip);
          }
          body.append(chips);
        } else {
          body.textContent = role === "system" ? cleanSystemText(step.text || "") : step.text || "";
        }

        card.append(head, body);
        els.transcriptView.append(card);
      }
    }

    if (isNewTask || state.forceScrollBottom || wasAtBottom) {
      state.forceScrollBottom = false;
      requestAnimationFrame(() => {
        els.transcriptView.scrollTop = els.transcriptView.scrollHeight;
      });
    } else {
      els.transcriptView.scrollTop = prevScrollTop;
    }
  } else if (state.forceScrollBottom) {
    state.forceScrollBottom = false;
    requestAnimationFrame(() => {
      els.transcriptView.scrollTop = els.transcriptView.scrollHeight;
    });
  }

  const artifacts = task.artifacts || [];
  els.artifactCount.textContent = String(artifacts.length);
  els.artifactsView.replaceChildren();
  if (!artifacts.length) {
    const empty = document.createElement("div");
    empty.className = "empty-state";
    empty.textContent = "No artifacts yet.";
    els.artifactsView.append(empty);
  } else {
    for (const art of artifacts) {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "artifact-item";
      btn.addEventListener("click", () => openArtifact(task.id, art.name));

      const name = document.createElement("span");
      name.className = "artifact-name";
      name.textContent = art.name;

      const size = document.createElement("span");
      size.className = "artifact-size";
      size.textContent = `${art.size} B`;

      btn.append(name, size);
      els.artifactsView.append(btn);
    }
  }
}

async function refreshTasks() {
  if (!state.token) {
    renderTaskList();
    return;
  }
  try {
    const data = await api("/tasks?limit=40");
    state.tasks = data.tasks || [];
    showBanner("");
    renderTaskList();
  } catch (err) {
    if (err.message !== "unauthorized") showBanner(err.message);
  }
}

async function refreshSelected() {
  if (!state.token || !state.selectedId) return;
  try {
    const task = await api(`/tasks/${encodeURIComponent(state.selectedId)}`);
    renderDetail(task);
  } catch (err) {
    if (err.message !== "unauthorized") showBanner(err.message);
  }
}

async function selectTask(id) {
  state.selectedId = id;
  state.forceScrollBottom = true;
  document.body.classList.add("viewing-detail");
  renderTaskList();
  await refreshSelected();
}

async function openArtifact(taskId, name) {
  try {
    const encodedPath = name.split("/").map(encodeURIComponent).join("/");
    const data = await api(`/tasks/${encodeURIComponent(taskId)}/artifacts/${encodedPath}`);
    els.artifactName.textContent = data.name || name;
    els.artifactBody.textContent = data.tooLarge
      ? `File is ${data.size} bytes (exceeds 1 MB preview limit).`
      : data.text || "";
    els.artifactDialog.showModal();
  } catch (err) {
    showBanner(err.message);
  }
}

function setTab(tab) {
  state.activeTab = tab;
  document.querySelectorAll(".tab").forEach((el) => {
    el.classList.toggle("active", el.dataset.tab === tab);
  });
  els.transcriptView.classList.toggle("hidden", tab !== "transcript");
  els.artifactsView.classList.toggle("hidden", tab !== "artifacts");
}

els.searchInput.addEventListener("input", () => {
  state.filter = els.searchInput.value;
  renderTaskList();
});

els.backBtn.addEventListener("click", () => {
  document.body.classList.remove("viewing-detail");
});

document.querySelectorAll(".tab").forEach((el) => {
  el.addEventListener("click", () => setTab(el.dataset.tab));
});

els.refreshBtn.addEventListener("click", async () => {
  await Promise.all([refreshHealth(), refreshTasks(), refreshSelected()]);
});

els.tokenBtn.addEventListener("click", async () => {
  els.tokenInput.value = state.token;
  els.pairSection.classList.add("hidden");
  els.tokenDialog.showModal();
  if (state.token) {
    try {
      const pair = await api("/pairing");
      if (pair.qrSvg) {
        els.pairQr.src = `data:image/svg+xml;charset=utf-8,${encodeURIComponent(pair.qrSvg)}`;
        els.pairUrlText.textContent = pair.primaryUrl || "";
        els.pairSection.classList.remove("hidden");
      }
    } catch {}
  }
});

els.cancelTokenBtn.addEventListener("click", () => els.tokenDialog.close());

els.clearTokenBtn.addEventListener("click", () => {
  state.token = "";
  localStorage.removeItem(TOKEN_KEY);
  els.tokenInput.value = "";
  els.tokenDialog.close();
  renderTaskList();
});

els.tokenForm.addEventListener("submit", async (e) => {
  e.preventDefault();
  state.token = els.tokenInput.value.trim();
  if (state.token) localStorage.setItem(TOKEN_KEY, state.token);
  else localStorage.removeItem(TOKEN_KEY);
  els.tokenDialog.close();
  await Promise.all([refreshTasks(), refreshSelected()]);
});

els.newTaskBtn.addEventListener("click", () => {
  els.newPromptInput.value = "";
  els.newTitleInput.value = "";
  els.newModelInput.value = "";
  els.newTaskDialog.showModal();
});

els.cancelNewTaskBtn.addEventListener("click", () => els.newTaskDialog.close());

els.newTaskForm.addEventListener("submit", async (e) => {
  e.preventDefault();
  const prompt = els.newPromptInput.value.trim();
  const title = els.newTitleInput.value.trim();
  const model = els.newModelInput.value.trim();
  if (!prompt) return;
  els.createTaskBtn.disabled = true;
  try {
    const body = { prompt };
    if (title) body.title = title;
    if (model) body.model = model;
    const created = await api("/tasks", { method: "POST", body: JSON.stringify(body) });
    els.newTaskDialog.close();
    await refreshTasks();
    if (created.conversationId) {
      await selectTask(created.conversationId);
    }
  } catch (err) {
    showBanner(err.message);
  } finally {
    els.createTaskBtn.disabled = false;
  }
});

els.replyForm.addEventListener("submit", async (e) => {
  e.preventDefault();
  const content = els.replyInput.value.trim();
  if (!content || !state.selectedId) return;
  els.sendBtn.disabled = true;
  try {
    const waitingAsk = (state.selectedTask?.pendingInteractions || []).find(
      (p) => p.kind === "askQuestion"
    );
    if (waitingAsk) {
      await api(`/tasks/${encodeURIComponent(state.selectedId)}/interactions`, {
        method: "POST",
        body: JSON.stringify({
          trajectoryId: waitingAsk.trajectoryId,
          stepIndex: waitingAsk.stepIndex,
          writeInResponse: content,
        }),
      });
    } else {
      await api(`/tasks/${encodeURIComponent(state.selectedId)}/messages`, {
        method: "POST",
        body: JSON.stringify({ content }),
      });
    }
    els.replyInput.value = "";
    state.forceScrollBottom = true;
    await refreshSelected();
  } catch (err) {
    showBanner(err.message);
  } finally {
    els.sendBtn.disabled = false;
  }
});

els.closeArtifactBtn.addEventListener("click", () => els.artifactDialog.close());

if ("serviceWorker" in navigator) {
  navigator.serviceWorker.register("/sw.js").catch(() => {});
}

await refreshHealth();
if (!state.token) {
  els.tokenDialog.showModal();
} else {
  await refreshTasks();
}

setInterval(() => {
  refreshHealth();
  refreshTasks();
  if (
    state.selectedId &&
    state.selectedTask?.status === "idle" &&
    !(state.selectedTask?.pendingInteractions?.length)
  ) {
    refreshSelected();
  }
}, 6000);

setInterval(() => {
  if (
    state.selectedId &&
    (state.selectedTask?.status !== "idle" ||
      state.selectedTask?.pendingInteractions?.length)
  ) {
    refreshSelected();
  }
}, 2000);
