package com.example.antigravityremote.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.antigravityremote.data.AgentNotificationHelper
import com.example.antigravityremote.data.ApiException
import com.example.antigravityremote.data.ArtifactContent
import com.example.antigravityremote.data.BridgeClient
import com.example.antigravityremote.data.ComposerDraft
import com.example.antigravityremote.data.ConnectionStore
import com.example.antigravityremote.data.ContextCatalog
import com.example.antigravityremote.data.DraftStore
import com.example.antigravityremote.data.HostProcessInfo
import com.example.antigravityremote.data.HubHealth
import com.example.antigravityremote.data.LocalImageAttachment
import com.example.antigravityremote.data.MediaEntry
import com.example.antigravityremote.data.ModelOption
import com.example.antigravityremote.data.ModelsCatalog
import com.example.antigravityremote.data.PendingInteraction
import com.example.antigravityremote.data.PermissionPreset
import com.example.antigravityremote.data.QueuedMessage
import com.example.antigravityremote.data.RevertPreviewState
import com.example.antigravityremote.data.SearchTaskHit
import com.example.antigravityremote.data.TaskCacheStore
import com.example.antigravityremote.data.TaskDetail
import com.example.antigravityremote.data.TaskSummary
import com.example.antigravityremote.data.TerminalSummary
import com.example.antigravityremote.data.TranscriptStep
import com.example.antigravityremote.data.discoverBridgeUrls
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class RemoteUiState(
  val serverUrl: String = "",
  val token: String = "",
  val configured: Boolean = false,
  val health: HubHealth? = null,
  val tasks: List<TaskSummary> = emptyList(),
  val models: List<ModelOption> = emptyList(),
  val modelsCatalog: ModelsCatalog = ModelsCatalog(),
  val contextCatalog: ContextCatalog = ContextCatalog(),
  val searchQuery: String = "",
  val searchResults: List<SearchTaskHit> = emptyList(),
  val isSearching: Boolean = false,
  val pinnedTaskIds: Set<String> = emptySet(),
  val terminals: List<TerminalSummary> = emptyList(),
  val hostProcesses: List<HostProcessInfo> = emptyList(),
  val bridgeLogs: String = "",
  val activeTerminalId: String? = null,
  val isCreatingTerminal: Boolean = false,
  val terminalOutputs: Map<String, String> = emptyMap(),
  val terminalOffsets: Map<String, Int> = emptyMap(),
  val selectedModel: String = "",
  val selectedWorkspace: String = "",
  val selectedPermissionMode: String = PermissionPreset.TURBO.id,
  val selectedVoice: String = "Fola",
  val hasChosenVoice: Boolean = false,
  val pendingNotificationTaskId: String? = null,
  val selectedTaskId: String? = null,
  val selectedTask: TaskDetail? = null,
  val activeArtifact: ArtifactContent? = null,
  val revertPreview: RevertPreviewState? = null,
  val revertedDraftText: String = "",
  val revertedDraftNonce: Int = 0,
  val isBusy: Boolean = false,
  val errorBanner: String = "",
  val scrollNonce: Int = 0,
)

internal const val OPTIMISTIC_STEP_INDEX_BASE = 1_000_000

internal data class OptimisticEcho(
  val key: String,
  val minStepIndex: Int,
  val step: TranscriptStep,
  val createdAtMs: Long,
  val expiresAtMs: Long,
)

internal data class RevertGuard(
  val maxStepIndex: Int,
  val expiresAtMs: Long,
)

private fun normalizeOptimisticText(text: String): String {
  return text.trim().replace(Regex("\\s+"), " ")
}

internal fun mergeOptimisticTaskDetail(
  detail: TaskDetail,
  echoes: MutableList<OptimisticEcho>,
  dismissedSteps: MutableMap<Int, Long>,
  nowMs: Long = System.currentTimeMillis(),
): TaskDetail {
  return mergeOptimisticTaskDetail(
    detail = detail,
    echoes = echoes,
    dismissedSteps = dismissedSteps,
    revertGuard = null,
    nowMs = nowMs,
  ).first
}

internal fun mergeOptimisticTaskDetail(
  detail: TaskDetail,
  echoes: MutableList<OptimisticEcho>,
  dismissedSteps: MutableMap<Int, Long>,
  revertGuard: RevertGuard?,
  nowMs: Long = System.currentTimeMillis(),
): Pair<TaskDetail, RevertGuard?> {
  val realSteps = detail.steps.filter { it.index < OPTIMISTIC_STEP_INDEX_BASE }

  var nextGuard = revertGuard
  val guardedSteps: List<TranscriptStep>
  val revertHoldActive: Boolean
  if (revertGuard != null) {
    val hasStaleStepsAfterRevert = realSteps.any { it.index > revertGuard.maxStepIndex }
    if (nowMs <= revertGuard.expiresAtMs && hasStaleStepsAfterRevert) {
      guardedSteps = realSteps.filter { it.index <= revertGuard.maxStepIndex }
      revertHoldActive = true
    } else {
      guardedSteps = realSteps
      nextGuard = null
      revertHoldActive = false
    }
  } else {
    guardedSteps = realSteps
    revertHoldActive = false
  }

  echoes.removeAll { echo ->
    val normEcho = normalizeOptimisticText(echo.step.text)
    nowMs > echo.expiresAtMs || guardedSteps.any { s ->
      s.index >= echo.minStepIndex &&
        (s.source.contains("USER", ignoreCase = true) ||
          (s.source.equals("SYSTEM", ignoreCase = true) && s.type.equals("USER_INPUT", ignoreCase = true))) &&
        (
          normalizeOptimisticText(s.text) == normEcho ||
            (echo.step.media.isNotEmpty() && s.media.isNotEmpty())
          )
    }
  }

  val pendingIds = detail.pendingInteractions.map { it.stepIndex }.toSet()
  dismissedSteps.entries.removeAll { (stepIdx, expMs) ->
    nowMs > expMs || !pendingIds.contains(stepIdx)
  }

  val filteredPending = if (revertHoldActive) {
    emptyList()
  } else if (dismissedSteps.isEmpty()) {
    detail.pendingInteractions
  } else {
    detail.pendingInteractions.filterNot { dismissedSteps.containsKey(it.stepIndex) }
  }

  val mergedSteps = if (echoes.isEmpty()) {
    guardedSteps
  } else {
    guardedSteps + echoes.map { it.step }
  }

  val hasFreshEcho = echoes.any { nowMs - it.createdAtMs < 5000L }
  val resolvedStatus = when {
    revertHoldActive -> "idle"
    hasFreshEcho && detail.summary.status == "idle" -> "running"
    else -> detail.summary.status
  }

  val merged = detail.copy(
    summary = detail.summary.copy(
      status = resolvedStatus,
      needsAttention = if (revertHoldActive) false else detail.summary.needsAttention,
    ),
    steps = mergedSteps,
    pendingInteractions = filteredPending,
    runningTasks = if (revertHoldActive) emptyList() else detail.runningTasks,
    latestError = if (revertHoldActive || echoes.isNotEmpty()) null else detail.latestError,
  )
  return merged to nextGuard
}

class RemoteViewModel(application: Application) : AndroidViewModel(application) {
  private val store = ConnectionStore(application)
  private val draftStore = DraftStore(application)
  private val taskCacheStore = TaskCacheStore(application)
  private val taskDetailCache = mutableMapOf<String, TaskDetail>()
  private var lastRediscoveryAttemptMs = 0L
  private val rediscoveryCooldownMs = 8000L
  private var isAppForeground = true
  private var seededNotifications = false
  private val previousTaskStates = mutableMapOf<String, Pair<String, Boolean>>()
  private val stateLock = Any()
  private val optimisticEchoes = mutableMapOf<String, MutableList<OptimisticEcho>>()
  private val dismissedInteractions = mutableMapOf<String, MutableMap<Int, Long>>()
  private val activeRevertGuards = mutableMapOf<String, RevertGuard>()
  private var optimisticSeq = 0
  private var streamJob: Job? = null
  private var searchJob: Job? = null
  private var terminalMutationSeq = 0
  private var sseActiveForTaskId: String? = null
  private val _uiState = MutableStateFlow(
    RemoteUiState(
      serverUrl = store.serverUrl,
      token = store.token,
      configured = store.serverUrl.isNotBlank() && store.token.isNotBlank(),
      selectedPermissionMode = store.permissionMode,
      selectedWorkspace = store.lastWorkspace,
      selectedVoice = store.voiceName,
      hasChosenVoice = store.voiceChosen,
      pinnedTaskIds = store.pinnedTaskIds,
    )
  )
  val uiState: StateFlow<RemoteUiState> = _uiState.asStateFlow()

  val savedLastTab: String get() = store.lastTab
  val savedLastTaskId: String get() = store.lastTaskId

  fun setLastTab(tabName: String) {
    store.lastTab = tabName
  }

  suspend fun loadDraft(key: String): ComposerDraft = withContext(Dispatchers.IO) {
    draftStore.load(key)
  }

  fun saveDraft(key: String, text: String, attachments: List<LocalImageAttachment>) {
    val snapshot = attachments.toList()
    viewModelScope.launch(Dispatchers.IO) {
      draftStore.save(key, text, snapshot)
    }
  }

  fun clearDraft(key: String) {
    viewModelScope.launch(Dispatchers.IO) {
      draftStore.clear(key)
    }
  }

  init {
    viewModelScope.launch {
      if (_uiState.value.configured) {
        if (store.lastTaskId.isNotBlank()) {
          selectTask(store.lastTaskId)
        }
        refreshAll()
      }
      var tick = 0
      while (isActive) {
        val currentState = _uiState.value
        val curId = currentState.selectedTaskId
        val sseConnected = curId != null && sseActiveForTaskId == curId
        val hasLocalPending = curId != null && synchronized(stateLock) {
          !optimisticEchoes[curId].isNullOrEmpty() || !dismissedInteractions[curId].isNullOrEmpty()
        }
        val selectedActive =
          !sseConnected &&
            currentState.selectedTask != null &&
            (currentState.selectedTask.summary.status != "idle" ||
              currentState.selectedTask.pendingInteractions.isNotEmpty() ||
              hasLocalPending)
        val pollDelayMs = if (curId != null && selectedActive) 700L else 2000L
        delay(pollDelayMs)
        tick++
        val state = _uiState.value
        if (!state.configured) continue
        val taskId = state.selectedTaskId
        val taskStreaming = taskId != null && sseActiveForTaskId == taskId
        val taskLocalPending = taskId != null && synchronized(stateLock) {
          !optimisticEchoes[taskId].isNullOrEmpty() || !dismissedInteractions[taskId].isNullOrEmpty()
        }
        val taskActive =
          state.selectedTask != null &&
            (state.selectedTask.summary.status != "idle" ||
              state.selectedTask.pendingInteractions.isNotEmpty() ||
              taskLocalPending)
        if (taskId != null && ((!taskStreaming && taskActive) || (!taskStreaming && tick % 4 == 0) || (taskStreaming && tick % 8 == 0))) {
          refreshSelected(silent = true)
        }
        val anyTaskActive = state.tasks.any { it.status == "running" || it.status == "waiting" }
        val refreshGlobalInterval = 3
        if ((anyTaskActive && tick % refreshGlobalInterval == 0) || tick % 4 == 0) {
          refreshHealth(silent = true)
          refreshTasks(silent = true)
        }
        if (tick % 15 == 0 || state.models.isEmpty()) {
          refreshModels()
        }
      }
    }
  }

  fun setSearchQuery(query: String) {
    _uiState.update { it.copy(searchQuery = query) }
    searchJob?.cancel()
    val trimmed = query.trim()
    if (trimmed.isEmpty()) {
      _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
      return
    }
    val state = _uiState.value
    if (!state.configured) return
    _uiState.update { it.copy(isSearching = true) }
    searchJob = viewModelScope.launch {
      delay(220L)
      try {
        val hits = BridgeClient.searchTasks(state.serverUrl, state.token, trimmed)
        _uiState.update { cur ->
          if (cur.searchQuery.trim() == trimmed) {
            cur.copy(searchResults = hits, isSearching = false)
          } else {
            cur
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        _uiState.update { cur ->
          if (cur.searchQuery.trim() == trimmed) {
            cur.copy(isSearching = false)
          } else {
            cur
          }
        }
      }
    }
  }

  fun togglePinTask(taskId: String) {
    if (taskId.isBlank()) return
    val state = _uiState.value
    val currentlyPinned = state.pinnedTaskIds.contains(taskId) ||
      (state.tasks.firstOrNull { it.id == taskId }?.pinned == true)
    val nextPinned = !currentlyPinned
    val nextSet = state.pinnedTaskIds.toMutableSet()
    if (nextPinned) nextSet.add(taskId) else nextSet.remove(taskId)
    store.pinnedTaskIds = nextSet
    _uiState.update { cur ->
      cur.copy(
        pinnedTaskIds = nextSet,
        tasks = cur.tasks.map { if (it.id == taskId) it.copy(pinned = nextPinned) else it },
      )
    }
    if (state.configured) {
      viewModelScope.launch {
        runCatching { BridgeClient.setTaskPinned(state.serverUrl, state.token, taskId, nextPinned) }
      }
    }
  }

  fun setSelectedModel(model: String) {
    _uiState.update { it.copy(selectedModel = model) }
  }

  fun setSelectedWorkspace(workspace: String) {
    store.lastWorkspace = workspace
    _uiState.update { it.copy(selectedWorkspace = workspace) }
  }

  fun createProject(name: String, onCreated: (String) -> Unit = {}) {
    val clean = name.trim()
    val state = _uiState.value
    if (clean.isEmpty() || !state.configured) return
    viewModelScope.launch {
      try {
        val created = BridgeClient.createProject(state.serverUrl, state.token, clean)
        store.lastWorkspace = created.path
        _uiState.update { it.copy(selectedWorkspace = created.path, errorBanner = "") }
        refreshContext()
        onCreated(created.path)
      } catch (e: Exception) {
        _uiState.update { it.copy(errorBanner = e.message ?: "Failed to create project") }
      }
    }
  }

  fun setPermissionMode(mode: String) {
    val clean = PermissionPreset.fromId(mode).id
    store.permissionMode = clean
    _uiState.update { it.copy(selectedPermissionMode = clean) }
  }

  fun setSelectedVoice(voice: String) {
    val clean = voice.trim().ifBlank { "Fola" }
    store.voiceName = clean
    store.voiceChosen = true
    _uiState.update { it.copy(selectedVoice = clean, hasChosenVoice = true) }
  }

  fun setAppForeground(foreground: Boolean) {
    isAppForeground = foreground
  }

  fun openTaskFromNotification(taskId: String) {
    if (taskId.isBlank()) return
    selectTask(taskId)
    _uiState.update { it.copy(pendingNotificationTaskId = taskId) }
  }

  fun consumePendingNotificationTask() {
    _uiState.update { it.copy(pendingNotificationTaskId = null) }
  }

  fun clearError() {
    _uiState.update { it.copy(errorBanner = "") }
  }

  fun applyPairingInput(raw: String): Pair<String, String>? {
    val parsed = BridgeClient.parsePairingInput(raw) ?: return null
    return parsed
  }

  private fun isNetworkFailure(error: Exception): Boolean {
    return error !is ApiException || error.statusCode !in 400..499
  }

  private suspend fun tryAutoRediscover(
    failedUrl: String,
    token: String,
    error: Exception,
    force: Boolean = false,
  ): Boolean {
    if (token.isBlank() || !isNetworkFailure(error)) return false
    val now = System.currentTimeMillis()
    if (!force && now - lastRediscoveryAttemptMs < rediscoveryCooldownMs) return false
    lastRediscoveryAttemptMs = now

    val candidates = runCatching { discoverBridgeUrls(token = token) }.getOrNull().orEmpty()
    for (candidate in candidates) {
      if (candidate == failedUrl.trimEnd('/')) continue
      try {
        val health = BridgeClient.health(candidate)
        val tasks = BridgeClient.listTasks(candidate, token)
        store.serverUrl = candidate
        store.token = token
        _uiState.update {
          it.copy(
            serverUrl = candidate,
            token = token,
            configured = true,
            health = health,
            tasks = tasks,
            isBusy = false,
            errorBanner = "",
          )
        }
        return true
      } catch (_: Exception) {
      }
    }
    return false
  }

  fun findLanBridge(onFound: (String) -> Unit, onNotFound: () -> Unit = {}) {
    viewModelScope.launch {
      val token = _uiState.value.token.ifBlank { store.token }
      val candidates = runCatching { discoverBridgeUrls(token = token) }.getOrNull().orEmpty()
      for (candidate in candidates) {
        if (candidate.startsWith("http://127.0.0.1")) continue
        val ok = runCatching { BridgeClient.health(candidate).ok }.getOrDefault(false)
        if (ok) {
          onFound(candidate)
          return@launch
        }
      }
      onNotFound()
    }
  }

  fun connect(url: String, token: String, onSuccess: () -> Unit = {}) {
    val cleanUrl = url.trim().trimEnd('/')
    val cleanToken = token.trim()
    if (cleanUrl.isBlank() || cleanToken.isBlank()) {
      _uiState.update { it.copy(errorBanner = "Server URL and Bearer token are required") }
      return
    }
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorBanner = "") }
      try {
        val health = BridgeClient.health(cleanUrl)
        val tasks = BridgeClient.listTasks(cleanUrl, cleanToken)
        store.serverUrl = cleanUrl
        store.token = cleanToken
        _uiState.update {
          it.copy(
            serverUrl = cleanUrl,
            token = cleanToken,
            configured = true,
            health = health,
            tasks = tasks,
            isBusy = false,
            errorBanner = "",
          )
        }
        onSuccess()
      } catch (e: Exception) {
        if (tryAutoRediscover(cleanUrl, cleanToken, e, force = true)) {
          onSuccess()
        } else {
          _uiState.update {
            it.copy(isBusy = false, errorBanner = e.message ?: "Connection failed")
          }
        }
      }
    }
  }

  fun disconnect() {
    stopTaskStream()
    store.clear()
    _uiState.update {
      RemoteUiState(serverUrl = it.serverUrl)
    }
  }

  fun refreshAll() {
    viewModelScope.launch {
      refreshHealth()
      refreshTasks()
      refreshModels()
      refreshContext()
      if (_uiState.value.selectedTaskId != null) {
        refreshSelected()
      }
    }
  }

  private suspend fun refreshModels() {
    val state = _uiState.value
    if (!state.configured) return
    val catalog = runCatching { BridgeClient.listModels(state.serverUrl, state.token) }.getOrNull()
    if (catalog != null && (catalog.models.isNotEmpty() || catalog.usageGroups.isNotEmpty())) {
      _uiState.update { it.copy(models = catalog.models, modelsCatalog = catalog) }
    }
  }

  private suspend fun refreshContext() {
    val state = _uiState.value
    if (!state.configured) return
    val ctx = runCatching { BridgeClient.listContext(state.serverUrl, state.token) }.getOrNull()
    if (ctx != null) {
      _uiState.update { it.copy(contextCatalog = ctx) }
    }
  }

  private suspend fun refreshHealth(silent: Boolean = false) {
    val url = _uiState.value.serverUrl
    if (url.isBlank()) return
    try {
      val health = BridgeClient.health(url)
      _uiState.update { it.copy(health = health) }
    } catch (e: Exception) {
      if (!silent) {
        _uiState.update { it.copy(health = null, errorBanner = e.message ?: "Bridge unreachable") }
      } else {
        _uiState.update { it.copy(health = null) }
      }
    }
  }

  private suspend fun refreshTasks(silent: Boolean = false) {
    val state = _uiState.value
    if (!state.configured) return
    try {
      val tasks = BridgeClient.listTasks(state.serverUrl, state.token)
      processTaskNotifications(tasks, state.selectedTaskId)
      _uiState.update { it.copy(tasks = tasks, errorBanner = if (silent) it.errorBanner else "") }
    } catch (e: Exception) {
      if (tryAutoRediscover(state.serverUrl, state.token, e, force = !silent)) {
        return
      }
      if (!silent || (e is ApiException && e.statusCode == 401)) {
        _uiState.update { it.copy(errorBanner = e.message ?: "Failed to load tasks") }
      }
    }
  }

  fun selectTask(id: String) {
    store.lastTaskId = id
    val memCached = taskDetailCache[id]?.let { applyOptimisticLocked(id, it) }
    _uiState.update {
      it.copy(
        selectedTaskId = id,
        selectedTask = memCached ?: if (it.selectedTask?.summary?.id == id) it.selectedTask else null,
        scrollNonce = it.scrollNonce + 1,
      )
    }
    if (memCached == null) {
      viewModelScope.launch(Dispatchers.IO) {
        val raw = taskCacheStore.loadRaw(id) ?: return@launch
        val parsed = BridgeClient.parseTaskDetailJson(raw) ?: return@launch
        taskDetailCache[id] = parsed
        val merged = applyOptimisticLocked(id, parsed)
        _uiState.update { cur ->
          if (cur.selectedTaskId == id && cur.selectedTask == null) {
            cur.copy(selectedTask = merged)
          } else {
            cur
          }
        }
      }
    }
    startTaskStream(id)
    viewModelScope.launch {
      refreshSelected()
    }
  }

  fun clearSelection() {
    store.lastTaskId = ""
    stopTaskStream()
    _uiState.update { it.copy(selectedTaskId = null, selectedTask = null, activeArtifact = null) }
  }

  private fun stopTaskStream() {
    streamJob?.cancel()
    streamJob = null
    sseActiveForTaskId = null
  }

  private fun applyOptimisticLocked(id: String, rawDetail: TaskDetail, nowMs: Long = System.currentTimeMillis()): TaskDetail {
    return synchronized(stateLock) {
      val echoes = optimisticEchoes.getOrPut(id) { mutableListOf() }
      val dismissed = dismissedInteractions.getOrPut(id) { mutableMapOf() }
      val guard = activeRevertGuards[id]
      val (merged, nextGuard) = mergeOptimisticTaskDetail(
        detail = rawDetail,
        echoes = echoes,
        dismissedSteps = dismissed,
        revertGuard = guard,
        nowMs = nowMs,
      )
      if (nextGuard == null) {
        activeRevertGuards.remove(id)
      } else {
        activeRevertGuards[id] = nextGuard
      }
      merged
    }
  }

  private fun startTaskStream(id: String) {
    stopTaskStream()
    val state = _uiState.value
    if (!state.configured || id.isBlank()) return
    streamJob = viewModelScope.launch {
      var attempt = 0
      while (isActive && _uiState.value.selectedTaskId == id) {
        val cur = _uiState.value
        if (!cur.configured || cur.selectedTaskId != id) break
        try {
          BridgeClient.streamTaskEvents(
            baseUrl = cur.serverUrl,
            token = cur.token,
            id = id,
            onConnected = {
              attempt = 0
              sseActiveForTaskId = id
            },
            onSnapshot = { rawDetail ->
              taskDetailCache[id] = rawDetail
              val merged = applyOptimisticLocked(id, rawDetail)
              _uiState.update { s ->
                if (s.selectedTaskId != id) return@update s
                val clearStale =
                  merged.pendingInteractions.isEmpty() &&
                    s.errorBanner.contains("no pending interaction", ignoreCase = true)
                s.copy(
                  selectedTask = merged,
                  tasks = s.tasks.map { t -> if (t.id == id) merged.summary else t },
                  errorBanner = if (clearStale) "" else s.errorBanner,
                )
              }
            },
            onPatch = { patchJson ->
              _uiState.update { s ->
                if (s.selectedTaskId != id) return@update s
                val base = s.selectedTask ?: return@update s
                val patched = BridgeClient.applyTaskPatch(base, patchJson)
                val merged = applyOptimisticLocked(id, patched)
                val updatedTasks = s.tasks.map { t -> if (t.id == id) merged.summary else t }
                s.copy(
                  selectedTask = merged,
                  tasks = updatedTasks,
                )
              }
            },
          )
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
        } finally {
          if (sseActiveForTaskId == id) sseActiveForTaskId = null
        }
        if (!isActive || _uiState.value.selectedTaskId != id) break
        val waitMs = minOf(4000L, 500L shl attempt.coerceAtMost(3))
        attempt++
        delay(waitMs)
      }
    }
  }

  override fun onCleared() {
    stopTaskStream()
    super.onCleared()
  }

  private fun processTaskNotifications(tasks: List<TaskSummary>, viewingTaskId: String?) {
    val ctx = getApplication<Application>()
    if (!seededNotifications) {
      seededNotifications = true
      for (t in tasks) {
        previousTaskStates[t.id] = t.status to t.needsAttention
      }
      return
    }
    for (t in tasks) {
      val prev = previousTaskStates[t.id]
      previousTaskStates[t.id] = t.status to t.needsAttention
      if (prev == null) continue
      val (prevStatus, prevAttn) = prev
      val userWatchingHere = isAppForeground && viewingTaskId == t.id
      if (userWatchingHere) continue
      if (!prevAttn && t.needsAttention) {
        AgentNotificationHelper.notifyNeedsAttention(ctx, t.id, t.title)
      } else if (prevStatus == "running" && t.status == "idle") {
        AgentNotificationHelper.notifyTaskFinished(ctx, t.id, t.title, t.preview)
      }
    }
  }

  private suspend fun refreshSelected(silent: Boolean = false) {
    val state = _uiState.value
    val id = state.selectedTaskId ?: return
    if (!state.configured) return
    try {
      val (rawDetail, rawJson) = BridgeClient.getTaskRawJson(state.serverUrl, state.token, id)
      taskDetailCache[id] = rawDetail
      viewModelScope.launch(Dispatchers.IO) {
        taskCacheStore.saveRaw(id, rawJson)
      }
      val merged = applyOptimisticLocked(id, rawDetail)
      _uiState.update {
        val clearStalePendingErr =
          merged.pendingInteractions.isEmpty() &&
            it.errorBanner.contains("no pending interaction", ignoreCase = true)
        it.copy(
          selectedTask = merged,
          errorBanner = if (clearStalePendingErr) "" else it.errorBanner,
        )
      }
    } catch (e: Exception) {
      if (!silent) {
        _uiState.update { it.copy(errorBanner = e.message ?: "Failed to load conversation") }
      }
    }
  }

  private fun nowIsoUtc(): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
    fmt.timeZone = TimeZone.getTimeZone("UTC")
    return fmt.format(Date())
  }

  fun createTask(
    prompt: String,
    title: String,
    model: String,
    images: List<com.example.antigravityremote.data.LocalImageAttachment> = emptyList(),
    onCreated: (String) -> Unit,
  ) {
    val state = _uiState.value
    if ((prompt.isBlank() && images.isEmpty()) || !state.configured) return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorBanner = "") }
      try {
        val id = BridgeClient.startTask(
          state.serverUrl,
          state.token,
          prompt.trim(),
          title.trim(),
          model.trim(),
          images,
          state.selectedWorkspace,
          "",
        )
        if (id.isNotBlank()) {
          val nowMs = System.currentTimeMillis()
          val display = prompt.trim().ifBlank { "${images.size} attached image(s)" }
          val seq = synchronized(stateLock) { ++optimisticSeq }
          val echo = OptimisticEcho(
            key = "opt-$seq",
            minStepIndex = 0,
            step = TranscriptStep(
              index = OPTIMISTIC_STEP_INDEX_BASE + seq,
              type = "USER_INPUT",
              status = "DONE",
              source = "USER_EXPLICIT",
              model = model.trim(),
              text = display,
              createdAt = nowIsoUtc(),
              media = images.map { MediaEntry(mimeType = it.mimeType, name = it.name) },
            ),
            createdAtMs = nowMs,
            expiresAtMs = nowMs + 25000L,
          )
          synchronized(stateLock) {
            optimisticEchoes.getOrPut(id) { mutableListOf() }.add(echo)
          }
          val seedDetail = TaskDetail(
            summary = TaskSummary(
              id = id,
              title = title.trim().ifBlank { display.take(60) },
              preview = display.take(120),
              steps = 1,
              status = "running",
              needsAttention = false,
              killed = false,
              modifiedAt = nowIsoUtc(),
            ),
            steps = listOf(echo.step),
          )
          _uiState.update {
            it.copy(
              isBusy = false,
              selectedTaskId = id,
              selectedTask = seedDetail,
            )
          }
          selectTask(id)
          onCreated(id)
        } else {
          _uiState.update { it.copy(isBusy = false) }
        }
        refreshTasks(silent = true)
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorBanner = e.message ?: "Failed to start task") }
      }
    }
  }

  fun sendReply(
    content: String,
    images: List<com.example.antigravityremote.data.LocalImageAttachment> = emptyList(),
    onSent: () -> Unit = {},
  ) {
    val state = _uiState.value
    val id = state.selectedTaskId ?: return
    val text = content.trim()
    if ((text.isBlank() && images.isEmpty()) || !state.configured) return

    val currentTask = state.selectedTask
    val waitingAsk = currentTask?.pendingInteractions?.firstOrNull { it.kind == "askQuestion" }
    val taskStatus = currentTask?.summary?.status
    val isRunning = taskStatus == "running" || taskStatus == "waiting"

    if (waitingAsk != null && images.isEmpty()) {
      onSent()
      val payload = JSONObject()
        .put("trajectoryId", waitingAsk.trajectoryId)
        .put("stepIndex", waitingAsk.stepIndex)
        .put("writeInResponse", text)
      submitInteraction(payload, waitingAsk.stepIndex, marksRunning = true)
      return
    }

    if (isRunning) {
      val seq = synchronized(stateLock) { ++optimisticSeq }
      val tempId = "local-$seq"
      val display = text.ifBlank { "${images.size} attached image(s)" }
      onSent()
      _uiState.update { cur ->
        val t = cur.selectedTask
        val updatedTask = if (t != null && t.summary.id == id) {
          t.copy(
            queuedMessages = t.queuedMessages + QueuedMessage(
              id = tempId,
              content = display,
              imageCount = images.size,
              createdAt = nowIsoUtc(),
            )
          )
        } else {
          t
        }
        cur.copy(errorBanner = "", selectedTask = updatedTask)
      }
      viewModelScope.launch {
        try {
          BridgeClient.enqueueMessage(
            state.serverUrl,
            state.token,
            id,
            text,
            images,
            state.selectedModel,
            "",
          )
          refreshSelected(silent = true)
        } catch (e: Exception) {
          _uiState.update { cur ->
            val t = cur.selectedTask
            val rolledBack = if (t != null && t.summary.id == id) {
              t.copy(queuedMessages = t.queuedMessages.filterNot { it.id == tempId })
            } else {
              t
            }
            cur.copy(selectedTask = rolledBack, errorBanner = e.message ?: "Queue failed")
          }
        }
      }
      return
    }

    val nowMs = System.currentTimeMillis()
    val seq = synchronized(stateLock) { ++optimisticSeq }
    val display = text.ifBlank { "${images.size} attached image(s)" }
    val lastRealIdx = currentTask?.steps?.lastOrNull { it.index < OPTIMISTIC_STEP_INDEX_BASE }?.index ?: -1
    val echo = OptimisticEcho(
      key = "opt-$seq",
      minStepIndex = lastRealIdx + 1,
      step = TranscriptStep(
        index = OPTIMISTIC_STEP_INDEX_BASE + seq,
        type = "USER_INPUT",
        status = "DONE",
        source = "USER_EXPLICIT",
        model = state.selectedModel,
        text = display,
        createdAt = nowIsoUtc(),
        media = images.map { MediaEntry(mimeType = it.mimeType, name = it.name) },
      ),
      createdAtMs = nowMs,
      expiresAtMs = nowMs + 25000L,
    )
    synchronized(stateLock) {
      activeRevertGuards.remove(id)
      optimisticEchoes.getOrPut(id) { mutableListOf() }.add(echo)
    }
    onSent()

    _uiState.update { cur ->
      val t = cur.selectedTask
      val merged = if (t != null && t.summary.id == id) {
        applyOptimisticLocked(id, t, nowMs)
      } else {
        t
      }
      cur.copy(
        errorBanner = "",
        selectedTask = merged,
        scrollNonce = cur.scrollNonce + 1,
      )
    }

    viewModelScope.launch {
      try {
        BridgeClient.sendMessage(
          state.serverUrl,
          state.token,
          id,
          text,
          images,
          state.selectedModel,
          "",
        )
        if (sseActiveForTaskId != id) {
          refreshSelected(silent = true)
        }
        refreshTasks(silent = true)
        delay(500)
        val needsFallbackSync = synchronized(stateLock) {
          !optimisticEchoes[id].isNullOrEmpty()
        }
        if (sseActiveForTaskId != id || needsFallbackSync) {
          refreshSelected(silent = true)
        }
      } catch (e: Exception) {
        synchronized(stateLock) {
          optimisticEchoes[id]?.removeAll { it.key == echo.key }
        }
        _uiState.update { it.copy(errorBanner = e.message ?: "Send failed") }
        refreshSelected(silent = true)
      }
    }
  }

  fun abortCurrentTask() {
    val state = _uiState.value
    val id = state.selectedTaskId ?: return
    if (!state.configured) return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorBanner = "") }
      try {
        BridgeClient.abortTask(state.serverUrl, state.token, id)
        _uiState.update { it.copy(isBusy = false) }
        refreshSelected(silent = true)
        delay(250)
        refreshSelected(silent = true)
        refreshTasks(silent = true)
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorBanner = e.message ?: "Abort failed") }
      }
    }
  }

  fun sendQueuedNow(msgId: String) {
    val state = _uiState.value
    val id = state.selectedTaskId ?: return
    if (!state.configured) return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorBanner = "") }
      try {
        BridgeClient.sendQueuedNow(state.serverUrl, state.token, id, msgId)
        _uiState.update { it.copy(isBusy = false) }
        refreshSelected()
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorBanner = e.message ?: "Failed to send queued message") }
      }
    }
  }

  fun editQueuedMessage(msgId: String, content: String) {
    val state = _uiState.value
    val id = state.selectedTaskId ?: return
    if (!state.configured || content.isBlank()) return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorBanner = "") }
      try {
        BridgeClient.updateQueuedMessage(state.serverUrl, state.token, id, msgId, content.trim())
        _uiState.update { it.copy(isBusy = false) }
        refreshSelected()
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorBanner = e.message ?: "Failed to edit queued message") }
      }
    }
  }

  fun deleteQueuedMessage(msgId: String) {
    val state = _uiState.value
    val id = state.selectedTaskId ?: return
    if (!state.configured) return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorBanner = "") }
      try {
        BridgeClient.deleteQueuedMessage(state.serverUrl, state.token, id, msgId)
        _uiState.update { it.copy(isBusy = false) }
        refreshSelected()
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorBanner = e.message ?: "Failed to delete queued message") }
      }
    }
  }

  fun submitOption(interaction: PendingInteraction, optionId: String) {
    val payload = JSONObject()
      .put("kind", interaction.kind)
      .put("trajectoryId", interaction.trajectoryId)
      .put("stepIndex", interaction.stepIndex)
      .put("selectedOptionIds", JSONArray().put(optionId))
    submitInteraction(payload, interaction.stepIndex, marksRunning = true)
  }

  fun submitMultiResponses(interaction: PendingInteraction, selections: List<List<String>>) {
    val arr = JSONArray()
    for (sel in selections) {
      arr.put(JSONObject().put("selectedOptionIds", JSONArray(sel)))
    }
    val payload = JSONObject()
      .put("kind", interaction.kind)
      .put("trajectoryId", interaction.trajectoryId)
      .put("stepIndex", interaction.stepIndex)
      .put("responses", arr)
    submitInteraction(payload, interaction.stepIndex, marksRunning = true)
  }

  fun skipInteraction(interaction: PendingInteraction) {
    val payload = JSONObject()
      .put("kind", interaction.kind)
      .put("trajectoryId", interaction.trajectoryId)
      .put("stepIndex", interaction.stepIndex)
      .put("skipped", true)
    submitInteraction(payload, interaction.stepIndex, marksRunning = true)
  }

  fun submitPermission(interaction: PendingInteraction, allow: Boolean, scope: String = "PERMISSION_SCOPE_ONCE") {
    val payload = JSONObject()
      .put("kind", "permission")
      .put("trajectoryId", interaction.trajectoryId)
      .put("stepIndex", interaction.stepIndex)
      .put("allow", allow)
      .put("scope", scope)
    submitInteraction(payload, interaction.stepIndex, marksRunning = allow)
  }

  fun submitRunCommand(interaction: PendingInteraction, confirm: Boolean) {
    val payload = JSONObject()
      .put("kind", "runCommand")
      .put("trajectoryId", interaction.trajectoryId)
      .put("stepIndex", interaction.stepIndex)
      .put("proposedCommandLine", interaction.proposedCommandLine)
      .put("confirm", confirm)
    submitInteraction(payload, interaction.stepIndex, marksRunning = confirm)
  }

  private fun submitInteraction(
    payload: JSONObject,
    stepIndex: Int,
    marksRunning: Boolean = true,
  ) {
    val state = _uiState.value
    val id = state.selectedTaskId ?: return
    val nowMs = System.currentTimeMillis()
    synchronized(stateLock) {
      val dismissed = dismissedInteractions.getOrPut(id) { mutableMapOf() }
      dismissed[stepIndex] = nowMs + 5000L
    }

    _uiState.update { cur ->
      val t = cur.selectedTask
      val updatedTask = if (t != null && t.summary.id == id) {
        t.copy(
          summary = if (marksRunning) t.summary.copy(status = "running") else t.summary,
          pendingInteractions = t.pendingInteractions.filterNot { it.stepIndex == stepIndex },
        )
      } else {
        t
      }
      cur.copy(
        errorBanner = "",
        selectedTask = updatedTask,
        scrollNonce = cur.scrollNonce + 1,
      )
    }

    viewModelScope.launch {
      try {
        BridgeClient.submitInteraction(state.serverUrl, state.token, id, payload)
        if (sseActiveForTaskId != id) {
          refreshSelected(silent = true)
        }
        refreshTasks(silent = true)
        delay(400)
        val stillDismissed = synchronized(stateLock) {
          dismissedInteractions[id]?.containsKey(stepIndex) == true
        }
        if (sseActiveForTaskId != id || stillDismissed) {
          refreshSelected(silent = true)
        }
      } catch (e: Exception) {
        if (e is ApiException && e.statusCode == 409) {
          refreshSelected(silent = true)
          refreshTasks(silent = true)
        } else {
          synchronized(stateLock) {
            dismissedInteractions[id]?.remove(stepIndex)
          }
          _uiState.update { it.copy(errorBanner = e.message ?: "Interaction failed") }
          refreshSelected(silent = true)
        }
      }
    }
  }

  fun openArtifact(name: String) {
    val state = _uiState.value
    val id = state.selectedTaskId ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isBusy = true, errorBanner = "") }
      try {
        val art = BridgeClient.readArtifact(state.serverUrl, state.token, id, name)
        _uiState.update { it.copy(isBusy = false, activeArtifact = art) }
      } catch (e: Exception) {
        _uiState.update { it.copy(isBusy = false, errorBanner = e.message ?: "Failed to read artifact") }
      }
    }
  }

  fun closeArtifact() {
    _uiState.update { it.copy(activeArtifact = null) }
  }

  fun openRevertPreview(step: TranscriptStep) {
    val state = _uiState.value
    val id = state.selectedTaskId ?: return
    if (!state.configured || step.index < 0 || step.index >= 1_000_000) return
    val targetIndex = if (step.index > 0) step.index - 1 else 0
    val restoreDraft = step.index > 0
    _uiState.update {
      it.copy(
        revertPreview = RevertPreviewState(
          stepIndex = targetIndex,
          displayStepIndex = step.index,
          promptPreview = step.text,
          restoreDraftOnConfirm = restoreDraft,
          loading = true,
        )
      )
    }
    viewModelScope.launch {
      try {
        val files = BridgeClient.getRevertPreview(state.serverUrl, state.token, id, targetIndex)
        _uiState.update { cur ->
          val preview = cur.revertPreview
          if (preview?.stepIndex == targetIndex) {
            cur.copy(revertPreview = preview.copy(files = files, loading = false))
          } else {
            cur
          }
        }
      } catch (e: Exception) {
        _uiState.update { cur ->
          val preview = cur.revertPreview
          if (preview?.stepIndex == targetIndex) {
            cur.copy(
              revertPreview = preview.copy(
                loading = false,
                error = e.message ?: "Could not preview reverted files",
              )
            )
          } else {
            cur
          }
        }
      }
    }
  }

  fun dismissRevertPreview() {
    _uiState.update { it.copy(revertPreview = null) }
  }

  fun confirmRevert(stepIndex: Int, conversationOnly: Boolean) {
    val state = _uiState.value
    val id = state.selectedTaskId ?: return
    if (!state.configured || stepIndex < 0) return
    val activePreview = state.revertPreview?.takeIf { it.stepIndex == stepIndex }
    val restoredPrompt = if (activePreview?.restoreDraftOnConfirm == true) {
      activePreview.promptPreview.trim()
    } else {
      ""
    }
    val rollbackTask = state.selectedTask
    val nowMs = System.currentTimeMillis()
    synchronized(stateLock) {
      optimisticEchoes[id]?.clear()
      dismissedInteractions[id]?.clear()
      activeRevertGuards[id] = RevertGuard(maxStepIndex = stepIndex, expiresAtMs = nowMs + 5000L)
    }
    _uiState.update { cur ->
      val t = cur.selectedTask
      val truncated = if (t != null && t.summary.id == id) {
        t.copy(
          summary = t.summary.copy(status = "idle", needsAttention = false),
          steps = t.steps.filter { it.index <= stepIndex && it.index < OPTIMISTIC_STEP_INDEX_BASE },
          pendingInteractions = emptyList(),
          runningTasks = emptyList(),
          latestError = null,
        )
      } else {
        t
      }
      cur.copy(
        revertPreview = null,
        isBusy = false,
        errorBanner = "",
        selectedTask = truncated,
        tasks = cur.tasks.map { item ->
          if (item.id == id) item.copy(status = "idle", needsAttention = false) else item
        },
        revertedDraftText = if (restoredPrompt.isNotBlank()) restoredPrompt else cur.revertedDraftText,
        revertedDraftNonce = if (restoredPrompt.isNotBlank()) cur.revertedDraftNonce + 1 else cur.revertedDraftNonce,
      )
    }
    viewModelScope.launch {
      try {
        BridgeClient.revertToStep(state.serverUrl, state.token, id, stepIndex, conversationOnly)
        synchronized(stateLock) {
          val curGuard = activeRevertGuards[id]
          if (curGuard != null && curGuard.maxStepIndex == stepIndex) {
            activeRevertGuards[id] = curGuard.copy(
              expiresAtMs = minOf(curGuard.expiresAtMs, System.currentTimeMillis() + 1500L),
            )
          }
        }
        if (sseActiveForTaskId != id) {
          refreshSelected(silent = true)
        }
        refreshTasks(silent = true)
      } catch (e: Exception) {
        synchronized(stateLock) {
          activeRevertGuards.remove(id)
        }
        _uiState.update { cur ->
          cur.copy(
            isBusy = false,
            selectedTask = if (cur.selectedTaskId == id && rollbackTask != null) rollbackTask else cur.selectedTask,
            errorBanner = e.message ?: "Revert failed",
          )
        }
      }
    }
  }

  fun refreshTerminals(silent: Boolean = false) {
    val state = _uiState.value
    if (!state.configured) return
    val seqAtStart = terminalMutationSeq
    viewModelScope.launch {
      try {
        val payload = BridgeClient.listTerminals(state.serverUrl, state.token)
        if (terminalMutationSeq != seqAtStart) return@launch
        val list = payload.terminals
        _uiState.update { cur ->
          if (cur.isCreatingTerminal || terminalMutationSeq != seqAtStart) {
            cur.copy(hostProcesses = payload.hostProcesses)
          } else {
            val nextActive = when {
              cur.activeTerminalId != null && list.any { it.id == cur.activeTerminalId } -> cur.activeTerminalId
              else -> list.firstOrNull()?.id
            }
            cur.copy(
              terminals = list,
              hostProcesses = payload.hostProcesses,
              activeTerminalId = nextActive,
            )
          }
        }
      } catch (e: Exception) {
        if (!silent) {
          _uiState.update { it.copy(errorBanner = e.message ?: "Failed to load terminals") }
        }
      }
    }
  }

  fun createTerminal(
    title: String = "",
    cwd: String = "",
    shell: String = "",
    conversationId: String = "",
  ) {
    val state = _uiState.value
    if (!state.configured) return
    terminalMutationSeq++
    _uiState.update { it.copy(isCreatingTerminal = true, errorBanner = "") }
    viewModelScope.launch {
      try {
        val created = BridgeClient.createTerminal(state.serverUrl, state.token, title, cwd, shell, conversationId)
        _uiState.update { cur ->
          cur.copy(
            terminals = listOf(created) + cur.terminals.filterNot { it.id == created.id },
            activeTerminalId = created.id,
            isCreatingTerminal = false,
            errorBanner = "",
          )
        }
        pollActiveTerminal()
      } catch (e: Exception) {
        _uiState.update {
          it.copy(
            isCreatingTerminal = false,
            errorBanner = e.message ?: "Failed to create terminal",
          )
        }
      }
    }
  }

  fun selectTerminal(id: String) {
    _uiState.update { it.copy(activeTerminalId = id) }
    pollActiveTerminal()
  }

  fun pollActiveTerminal() {
    val state = _uiState.value
    val id = state.activeTerminalId ?: return
    if (!state.configured) return
    val since = state.terminalOffsets[id] ?: 0
    viewModelScope.launch {
      try {
        val snap = BridgeClient.getTerminal(state.serverUrl, state.token, id, since)
        _uiState.update { cur ->
          val prev = cur.terminalOutputs[id] ?: ""
          val nextOut = if (snap.reset || since == 0) {
            snap.output
          } else {
            val combined = prev + snap.output
            if (combined.length > 100_000) combined.takeLast(100_000) else combined
          }
          cur.copy(
            terminals = cur.terminals.map { if (it.id == id) snap.terminal else it },
            terminalOutputs = cur.terminalOutputs + (id to nextOut),
            terminalOffsets = cur.terminalOffsets + (id to snap.offset),
          )
        }
      } catch (_: Exception) {
      }
    }
  }

  fun sendTerminalInput(id: String, input: String, appendNewline: Boolean = true, signal: String = "") {
    val state = _uiState.value
    if (!state.configured || id.isBlank()) return
    viewModelScope.launch {
      try {
        BridgeClient.sendTerminalInput(state.serverUrl, state.token, id, input, appendNewline, signal)
        delay(80L)
        pollActiveTerminal()
      } catch (e: Exception) {
        _uiState.update { it.copy(errorBanner = e.message ?: "Failed to send terminal input") }
      }
    }
  }

  fun closeTerminal(id: String) {
    val state = _uiState.value
    if (!state.configured || id.isBlank()) return
    viewModelScope.launch {
      try {
        BridgeClient.closeTerminal(state.serverUrl, state.token, id)
        _uiState.update { cur ->
          val remaining = cur.terminals.filterNot { it.id == id }
          val nextActive = if (cur.activeTerminalId == id) remaining.firstOrNull()?.id else cur.activeTerminalId
          cur.copy(
            terminals = remaining,
            activeTerminalId = nextActive,
            terminalOutputs = cur.terminalOutputs - id,
            terminalOffsets = cur.terminalOffsets - id,
          )
        }
      } catch (e: Exception) {
        _uiState.update { it.copy(errorBanner = e.message ?: "Failed to close terminal") }
      }
    }
  }

  fun clearTerminalOutput(id: String) {
    _uiState.update { cur ->
      cur.copy(terminalOutputs = cur.terminalOutputs + (id to ""))
    }
  }

  fun killHostProcess(pid: Int) {
    val state = _uiState.value
    if (!state.configured || pid <= 0) return
    viewModelScope.launch {
      try {
        BridgeClient.killHostProcess(state.serverUrl, state.token, pid)
        delay(250L)
        refreshTerminals(silent = true)
      } catch (e: Exception) {
        _uiState.update { it.copy(errorBanner = e.message ?: "Failed to stop process") }
      }
    }
  }

  fun refreshBridgeLogs() {
    val state = _uiState.value
    if (!state.configured) return
    viewModelScope.launch {
      try {
        val text = BridgeClient.getBridgeLogs(state.serverUrl, state.token)
        _uiState.update { it.copy(bridgeLogs = text) }
      } catch (_: Exception) {
      }
    }
  }
}
