package com.example.antigravityremote.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder

class ApiException(
  val statusCode: Int,
  val code: String = "",
  override val message: String,
) : Exception(message)

object BridgeClient {
  private val mediaBitmapCache = object : LruCache<String, Bitmap>(64) {}

  fun cachedMediaBitmap(baseUrl: String, taskId: String, mediaPath: String, maxDimension: Int = 512): Bitmap? {
    if (baseUrl.isBlank() || taskId.isBlank() || mediaPath.isBlank()) return null
    val key = "${baseUrl.trim().trimEnd('/')}|$taskId|$mediaPath|$maxDimension"
    return mediaBitmapCache.get(key)
  }

  private fun encodeMediaPath(path: String): String {
    return path.split("/").filter { it.isNotEmpty() }.joinToString("/") { seg ->
      URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
    }
  }

  suspend fun fetchMediaBitmap(
    baseUrl: String,
    token: String,
    taskId: String,
    mediaPath: String,
    maxDimension: Int = 512,
  ): Bitmap? {
    if (baseUrl.isBlank() || taskId.isBlank() || mediaPath.isBlank()) return null
    val cleanBase = baseUrl.trim().trimEnd('/')
    val cacheKey = "$cleanBase|$taskId|$mediaPath|$maxDimension"
    mediaBitmapCache.get(cacheKey)?.let { return it }

    return withContext(Dispatchers.IO) {
      val encodedId = URLEncoder.encode(taskId, "UTF-8").replace("+", "%20")
      val encodedPath = encodeMediaPath(mediaPath)
      val url = URL("$cleanBase/tasks/$encodedId/media/$encodedPath")
      val conn = (url.openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 8000
        readTimeout = 20000
        if (token.isNotBlank()) {
          setRequestProperty("Authorization", "Bearer ${token.trim()}")
        }
      }
      try {
        if (conn.responseCode !in 200..299) return@withContext null
        val bytes = conn.inputStream.use { it.readBytes() }
        if (bytes.isEmpty()) return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return@withContext null
        var sample = 1
        while (rawW / sample > maxDimension * 2 || rawH / sample > maxDimension * 2) {
          sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return@withContext null
        if (maxDimension <= 640) {
          mediaBitmapCache.put(cacheKey, bmp)
        }
        bmp
      } catch (_: Exception) {
        null
      } finally {
        conn.disconnect()
      }
    }
  }

  fun parsePairingInput(raw: String): Pair<String, String>? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith("{")) {
      val urlMatch = Regex(""""(?:primaryUrl|url)"\s*:\s*"([^"]+)"""").find(trimmed)
      val tokenMatch = Regex(""""token"\s*:\s*"([^"]+)"""").find(trimmed)
      val url = urlMatch?.groupValues?.get(1)?.trim()?.trimEnd('/') ?: return null
      val token = tokenMatch?.groupValues?.get(1)?.trim() ?: return null
      return if (url.isNotEmpty() && token.isNotEmpty()) url to token else null
    }
    if (trimmed.startsWith("agy://")) {
      val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
      val query = uri.rawQuery ?: return null
      val params = query.split("&").mapNotNull { part ->
        val idx = part.indexOf('=')
        if (idx <= 0) null
        else URLDecoder.decode(part.substring(0, idx), "UTF-8") to
          URLDecoder.decode(part.substring(idx + 1), "UTF-8")
      }.toMap()
      val url = params["url"]?.trim()?.trimEnd('/') ?: return null
      val token = params["token"]?.trim() ?: return null
      return if (url.isNotEmpty() && token.isNotEmpty()) url to token else null
    }
    return null
  }

  private suspend fun request(
    baseUrl: String,
    path: String,
    method: String = "GET",
    token: String = "",
    body: JSONObject? = null,
  ): JSONObject = withContext(Dispatchers.IO) {
    val cleanBase = baseUrl.trim().trimEnd('/')
    val url = URL("$cleanBase$path")
    val conn = (url.openConnection() as HttpURLConnection).apply {
      requestMethod = method
      connectTimeout = 8000
      readTimeout = 30000
      setRequestProperty("Accept", "application/json")
      if (token.isNotBlank()) {
        setRequestProperty("Authorization", "Bearer ${token.trim()}")
      }
      if (body != null) {
        doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
      }
    }

    try {
      if (body != null) {
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
          writer.write(body.toString())
        }
      }
      val status = conn.responseCode
      val stream = if (status in 200..299) conn.inputStream else conn.errorStream
      val text = stream?.let {
        BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
      } ?: "{}"
      val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
      if (status !in 200..299) {
        val msg = json.optString("error", "HTTP $status")
        val code = json.optString("code", "")
        throw ApiException(status, code, msg)
      }
      json
    } finally {
      conn.disconnect()
    }
  }

  suspend fun health(baseUrl: String): HubHealth {
    val json = request(baseUrl, "/health")
    val hub = json.optJSONObject("hub")
    return HubHealth(
      ok = json.optBoolean("ok", false),
      pid = hub?.takeIf { it.has("pid") }?.optInt("pid"),
      httpPort = hub?.takeIf { it.has("httpPort") }?.optInt("httpPort"),
      version = hub?.optString("version", "") ?: "",
      headless = hub?.optBoolean("headless", false) ?: false,
      userName = hub?.optString("userName", "") ?: "",
    )
  }

  suspend fun listTasks(baseUrl: String, token: String, limit: Int = 250): List<TaskSummary> {
    val json = request(baseUrl, "/tasks?limit=$limit", token = token)
    val arr = json.optJSONArray("tasks") ?: JSONArray()
    return List(arr.length()) { i -> parseSummary(arr.getJSONObject(i)) }
  }

  internal fun parseSearchResults(json: JSONObject): List<SearchTaskHit> {
    val arr = json.optJSONArray("results") ?: JSONArray()
    return List(arr.length()) { i ->
      val o = arr.getJSONObject(i)
      SearchTaskHit(
        id = o.optString("id", ""),
        title = o.optString("title", "Untitled conversation"),
        snippet = o.optString("snippet", ""),
        lastModifiedTime = o.optString("lastModifiedTime", ""),
        matchSource = o.optString("matchSource", ""),
      )
    }.filter { it.id.isNotBlank() }
  }

  suspend fun searchTasks(baseUrl: String, token: String, query: String): List<SearchTaskHit> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    val encoded = URLEncoder.encode(q, "UTF-8").replace("+", "%20")
    val json = request(baseUrl, "/tasks/search?q=$encoded", token = token)
    return parseSearchResults(json)
  }

  suspend fun setTaskPinned(baseUrl: String, token: String, id: String, pinned: Boolean) {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    val body = JSONObject().put("pinned", pinned)
    request(baseUrl, "/tasks/$encodedId/pin", method = "POST", token = token, body = body)
  }

  suspend fun listModels(baseUrl: String, token: String): ModelsCatalog {
    val json = request(baseUrl, "/models", token = token)
    val arr = json.optJSONArray("models") ?: JSONArray()
    val models = List(arr.length()) { i ->
      val o = arr.getJSONObject(i)
      val frac = if (o.has("remainingFraction") && !o.isNull("remainingFraction")) {
        o.optDouble("remainingFraction")
      } else {
        null
      }
      ModelOption(
        id = o.optString("id", ""),
        model = o.optString("model", ""),
        label = o.optString("label", o.optString("id", "")),
        disabled = o.optBoolean("disabled", false),
        tagTitle = o.optString("tagTitle", ""),
        remainingFraction = frac,
        isDefault = o.optBoolean("isDefault", false),
      )
    }

    val grpArr = json.optJSONArray("groups") ?: JSONArray()
    val groups = List(grpArr.length()) { i ->
      val g = grpArr.getJSONObject(i)
      val vArr = g.optJSONArray("variants") ?: JSONArray()
      val variants = List(vArr.length()) { j ->
        val v = vArr.getJSONObject(j)
        ModelVariant(
          id = v.optString("id", ""),
          model = v.optString("model", ""),
          label = v.optString("label", ""),
          thinkingSuffix = v.optString("thinkingSuffix", ""),
          thinkingDisplayName = v.optString("thinkingDisplayName", ""),
          disabled = v.optBoolean("disabled", false),
          tagTitle = v.optString("tagTitle", ""),
          isDefault = v.optBoolean("isDefault", false),
        )
      }
      ModelGroup(
        id = g.optString("id", ""),
        displayName = g.optString("displayName", ""),
        disabled = g.optBoolean("disabled", false),
        tagTitle = g.optString("tagTitle", ""),
        variants = variants,
      )
    }

    val usageObj = json.optJSONObject("usage")
    val uGrpArr = usageObj?.optJSONArray("groups") ?: JSONArray()
    val usageGroups = List(uGrpArr.length()) { i ->
      val ug = uGrpArr.getJSONObject(i)
      val bArr = ug.optJSONArray("buckets") ?: JSONArray()
      val buckets = List(bArr.length()) { j ->
        val b = bArr.getJSONObject(j)
        val frac = if (b.has("remainingFraction") && !b.isNull("remainingFraction")) {
          b.optDouble("remainingFraction")
        } else {
          null
        }
        QuotaBucket(
          bucketId = b.optString("bucketId", ""),
          window = b.optString("window", ""),
          displayName = b.optString("displayName", ""),
          description = b.optString("description", ""),
          remainingFraction = frac,
          resetTime = b.optString("resetTime", ""),
        )
      }
      UsageGroup(
        displayName = ug.optString("displayName", ""),
        description = ug.optString("description", ""),
        buckets = buckets,
      )
    }

    return ModelsCatalog(
      models = models,
      groups = groups,
      defaultModel = json.optString("defaultModel", ""),
      usageGroups = usageGroups,
      usageDescription = usageObj?.optString("description", "") ?: "",
    )
  }

  suspend fun listContext(
    baseUrl: String,
    token: String,
    query: String = "",
  ): ContextCatalog {
    val qParam = if (query.isNotBlank()) "?q=${URLEncoder.encode(query.trim(), "UTF-8")}" else ""
    val json = request(baseUrl, "/context$qParam", token = token)
    fun parseEntries(arr: JSONArray?): List<ContextEntry> {
      if (arr == null) return emptyList()
      return List(arr.length()) { i ->
        val o = arr.getJSONObject(i)
        ContextEntry(
          name = o.optString("name", ""),
          path = o.optString("path", ""),
          absolutePath = o.optString("absolutePath", ""),
        )
      }
    }
    val actArr = json.optJSONArray("actions") ?: JSONArray()
    val actions = List(actArr.length()) { i ->
      val o = actArr.getJSONObject(i)
      SlashAction(
        name = o.optString("name", ""),
        description = o.optString("description", ""),
      )
    }
    return ContextCatalog(
      folders = parseEntries(json.optJSONArray("folders")),
      files = parseEntries(json.optJSONArray("files")),
      actions = actions,
    )
  }

  suspend fun getTask(baseUrl: String, token: String, id: String): TaskDetail =
    getTaskRawJson(baseUrl, token, id).first

  suspend fun getTaskRawJson(baseUrl: String, token: String, id: String): Pair<TaskDetail, String> {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    val json = request(baseUrl, "/tasks/$encodedId", token = token)
    return parseTaskDetail(json) to json.toString()
  }

  fun parseTaskDetailJson(raw: String): TaskDetail? =
    runCatching { parseTaskDetail(JSONObject(raw)) }.getOrNull()

  internal fun truncateSteps(steps: List<TranscriptStep>, totalSteps: Int): List<TranscriptStep> {
    if (totalSteps < 0) return steps
    return steps.filter { it.index < totalSteps || it.index >= 1_000_000 }
  }

  internal fun mergeUpsertSteps(
    existing: List<TranscriptStep>,
    incoming: List<TranscriptStep>,
  ): List<TranscriptStep> {
    if (incoming.isEmpty()) return existing
    val byIndex = LinkedHashMap<Int, TranscriptStep>(existing.size + incoming.size)
    for (s in existing) {
      byIndex[s.index] = s
    }
    for (s in incoming) {
      byIndex[s.index] = s
    }
    return byIndex.values.sortedBy { it.index }
  }

  private fun parsePlanSteps(arr: JSONArray?): List<PlanStep> {
    if (arr == null) return emptyList()
    return List(arr.length()) { i ->
      val o = arr.getJSONObject(i)
      PlanStep(title = o.optString("title", ""), status = o.optString("status", "pending"))
    }
  }

  private fun parseRunningTasks(arr: JSONArray?): List<RunningTask> {
    if (arr == null) return emptyList()
    return List(arr.length()) { i ->
      val r = arr.getJSONObject(i)
      RunningTask(
        id = r.optString("id", ""),
        title = r.optString("title", ""),
        description = r.optString("description", ""),
        isDaemon = r.optBoolean("isDaemon", false),
        startedAt = r.optString("startedAt", ""),
      )
    }
  }

  private fun parseQueuedMessages(arr: JSONArray?): List<QueuedMessage> {
    if (arr == null) return emptyList()
    return List(arr.length()) { i ->
      val q = arr.getJSONObject(i)
      QueuedMessage(
        id = q.optString("id", ""),
        content = q.optString("content", ""),
        imageCount = q.optInt("imageCount", 0),
        createdAt = q.optString("createdAt", ""),
      )
    }
  }

  private fun parseLatestError(obj: JSONObject?): TaskErrorBanner? {
    val e = obj ?: return null
    val msg = e.optString("message", "")
    if (msg.isBlank()) return null
    return TaskErrorBanner(
      stepIndex = e.optInt("stepIndex", 0),
      message = msg,
      errorId = e.optString("errorId", ""),
      reason = e.optString("reason", ""),
      errorCode = e.optInt("errorCode", 0),
      isInsufficientCredits = e.optBoolean("isInsufficientCredits", false),
      createdAt = e.optString("createdAt", ""),
    )
  }

  internal fun applyTaskPatch(current: TaskDetail, patch: JSONObject): TaskDetail {
    val status = patch.optString("status", current.summary.status).ifBlank { current.summary.status }
    val needsAttention = if (patch.has("needsAttention")) {
      patch.optBoolean("needsAttention", current.summary.needsAttention)
    } else {
      current.summary.needsAttention
    }
    val focus = if (patch.has("focus")) patch.optString("focus", current.focus) else current.focus
    val planSteps = if (patch.has("planSteps")) {
      parsePlanSteps(patch.optJSONArray("planSteps"))
    } else {
      current.planSteps
    }
    val pending = if (patch.has("pendingInteractions")) {
      val arr = patch.optJSONArray("pendingInteractions") ?: JSONArray()
      List(arr.length()) { i -> parsePendingInteraction(arr.getJSONObject(i)) }
    } else {
      current.pendingInteractions
    }
    val running = if (patch.has("runningTasks")) {
      parseRunningTasks(patch.optJSONArray("runningTasks"))
    } else {
      current.runningTasks
    }
    val queued = if (patch.has("queuedMessages")) {
      parseQueuedMessages(patch.optJSONArray("queuedMessages"))
    } else {
      current.queuedMessages
    }
    val latestError = if (patch.has("latestError")) {
      if (patch.isNull("latestError")) null else parseLatestError(patch.optJSONObject("latestError"))
    } else {
      current.latestError
    }
    val upsertArr = patch.optJSONArray("upsertSteps")
    val mergedRaw = if (upsertArr != null && upsertArr.length() > 0) {
      val incoming = List(upsertArr.length()) { i -> parseTranscriptStep(upsertArr.getJSONObject(i)) }
      mergeUpsertSteps(current.steps, incoming)
    } else {
      current.steps
    }
    val mergedSteps = if (patch.has("totalSteps")) {
      truncateSteps(mergedRaw, patch.optInt("totalSteps", Int.MAX_VALUE))
    } else {
      mergedRaw
    }

    return current.copy(
      summary = current.summary.copy(status = status, needsAttention = needsAttention),
      focus = focus,
      planSteps = planSteps,
      steps = mergedSteps,
      pendingInteractions = pending,
      runningTasks = running,
      latestError = latestError,
      queuedMessages = queued,
    )
  }

  private suspend fun streamSseEvents(
    baseUrl: String,
    token: String,
    path: String,
    readTimeoutMs: Int = 45000,
    onConnected: suspend () -> Unit = {},
    onEvent: suspend (eventName: String, data: JSONObject) -> Unit,
  ) = withContext(Dispatchers.IO) {
    val cleanBase = baseUrl.trim().trimEnd('/')
    val conn = (URL("$cleanBase$path").openConnection() as HttpURLConnection).apply {
      requestMethod = "GET"
      connectTimeout = 6000
      readTimeout = readTimeoutMs
      setRequestProperty("Accept", "text/event-stream")
      setRequestProperty("Cache-Control", "no-cache")
      if (token.isNotBlank()) {
        setRequestProperty("Authorization", "Bearer ${token.trim()}")
      }
    }
    val completionHandle = coroutineContext[Job]?.invokeOnCompletion {
      runCatching { conn.disconnect() }
    }
    try {
      val status = conn.responseCode
      if (status !in 200..299) {
        val text = conn.errorStream?.let {
          BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
        } ?: "{}"
        val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
        throw ApiException(status, json.optString("code", ""), json.optString("error", "HTTP $status"))
      }
      onConnected()
      BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
        var eventName = ""
        val dataBuf = StringBuilder()
        while (isActive) {
          val line = reader.readLine() ?: break
          if (line.isEmpty()) {
            if (dataBuf.isNotEmpty()) {
              val payloadText = dataBuf.toString()
              dataBuf.setLength(0)
              val parsed = runCatching { JSONObject(payloadText) }.getOrNull()
              if (parsed != null) {
                onEvent(eventName, parsed)
              }
            }
            eventName = ""
            continue
          }
          if (line.startsWith(":")) continue
          if (line.startsWith("event:")) {
            eventName = line.substringAfter("event:").trim()
          } else if (line.startsWith("data:")) {
            if (dataBuf.isNotEmpty()) dataBuf.append('\n')
            dataBuf.append(line.substringAfter("data:").trimStart())
          }
        }
      }
    } finally {
      completionHandle?.dispose()
      runCatching { conn.disconnect() }
    }
  }

  suspend fun streamTaskEvents(
    baseUrl: String,
    token: String,
    id: String,
    onConnected: suspend () -> Unit = {},
    onSnapshot: suspend (TaskDetail) -> Unit,
    onPatch: suspend (JSONObject) -> Unit,
  ) {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    streamSseEvents(
      baseUrl = baseUrl,
      token = token,
      path = "/tasks/$encodedId/events",
      onConnected = onConnected,
    ) { eventName, parsed ->
      when (eventName) {
        "snapshot" -> onSnapshot(parseTaskDetail(parsed))
        "patch" -> onPatch(parsed)
      }
    }
  }

  suspend fun createAudioSession(
    baseUrl: String,
    token: String,
    cascadeId: String = "",
    preCursorText: String = "",
    postCursorText: String = "",
  ): String {
    val body = JSONObject().put("mimeType", "audio/pcm;rate=16000")
    if (cascadeId.isNotBlank()) body.put("cascadeId", cascadeId)
    if (preCursorText.isNotBlank()) body.put("preCursorText", preCursorText)
    if (postCursorText.isNotBlank()) body.put("postCursorText", postCursorText)
    val json = request(baseUrl, "/audio/sessions", method = "POST", token = token, body = body)
    return json.optString("id", "")
  }

  suspend fun pushAudioChunk(
    baseUrl: String,
    token: String,
    sessionId: String,
    pcmBytes: ByteArray,
    length: Int,
    sequenceNumber: Int,
  ) {
    val encodedId = URLEncoder.encode(sessionId, "UTF-8")
    val b64 = Base64.encodeToString(pcmBytes, 0, length, Base64.NO_WRAP)
    val body = JSONObject()
      .put("dataBase64", b64)
      .put("sequenceNumber", sequenceNumber)
    request(baseUrl, "/audio/sessions/$encodedId/chunks", method = "POST", token = token, body = body)
  }

  suspend fun endAudioSession(
    baseUrl: String,
    token: String,
    sessionId: String,
    lastSequenceNumber: Int,
  ) {
    val encodedId = URLEncoder.encode(sessionId, "UTF-8")
    val body = JSONObject().put("lastSequenceNumber", lastSequenceNumber)
    request(baseUrl, "/audio/sessions/$encodedId/end", method = "POST", token = token, body = body)
  }

  suspend fun cancelAudioSession(
    baseUrl: String,
    token: String,
    sessionId: String,
  ) {
    val encodedId = URLEncoder.encode(sessionId, "UTF-8")
    request(baseUrl, "/audio/sessions/$encodedId", method = "DELETE", token = token)
  }

  suspend fun streamAudioEvents(
    baseUrl: String,
    token: String,
    sessionId: String,
    onReady: suspend () -> Unit = {},
    onTranscription: suspend (text: String, isFinal: Boolean) -> Unit,
    onComplete: suspend () -> Unit = {},
    onError: suspend (String) -> Unit = {},
  ) {
    val encodedId = URLEncoder.encode(sessionId, "UTF-8")
    streamSseEvents(
      baseUrl = baseUrl,
      token = token,
      path = "/audio/sessions/$encodedId/events",
      readTimeoutMs = 90000,
    ) { eventName, parsed ->
      when (eventName) {
        "ready" -> onReady()
        "transcription" -> onTranscription(
          parsed.optString("text", ""),
          parsed.optBoolean("isFinal", false),
        )
        "complete" -> onComplete()
        "error" -> onError(parsed.optString("error", "Audio transcription failed"))
      }
    }
  }

  internal fun parseTaskDetail(json: JSONObject): TaskDetail {
    val summary = parseSummary(json)
    val transcript = json.optJSONObject("transcript")

    val planArr = transcript?.optJSONArray("planSteps") ?: JSONArray()
    val planSteps = List(planArr.length()) { i ->
      val o = planArr.getJSONObject(i)
      PlanStep(title = o.optString("title", ""), status = o.optString("status", "pending"))
    }

    val stepsArr = transcript?.optJSONArray("steps") ?: JSONArray()
    val steps = List(stepsArr.length()) { i -> parseTranscriptStep(stepsArr.getJSONObject(i)) }

    val artsArr = json.optJSONArray("artifacts") ?: JSONArray()
    val artifacts = List(artsArr.length()) { i ->
      val o = artsArr.getJSONObject(i)
      ArtifactSummary(
        name = o.optString("name", ""),
        size = o.optLong("size", 0L),
        modifiedAt = o.optString("modifiedAt", ""),
      )
    }

    val pendingArr = json.optJSONArray("pendingInteractions") ?: JSONArray()
    val pending = List(pendingArr.length()) { i ->
      parsePendingInteraction(pendingArr.getJSONObject(i))
    }

    val runningArr = json.optJSONArray("runningTasks") ?: JSONArray()
    val runningTasks = List(runningArr.length()) { i ->
      val r = runningArr.getJSONObject(i)
      RunningTask(
        id = r.optString("id", ""),
        title = r.optString("title", ""),
        description = r.optString("description", ""),
        isDaemon = r.optBoolean("isDaemon", false),
        startedAt = r.optString("startedAt", ""),
      )
    }

    val qArr = json.optJSONArray("queuedMessages") ?: JSONArray()
    val queued = List(qArr.length()) { i ->
      val q = qArr.getJSONObject(i)
      QueuedMessage(
        id = q.optString("id", ""),
        content = q.optString("content", ""),
        imageCount = q.optInt("imageCount", 0),
        createdAt = q.optString("createdAt", ""),
      )
    }

    val latestErrObj = json.optJSONObject("latestError")
    val latestError = latestErrObj?.let { e ->
      val msg = e.optString("message", "")
      if (msg.isBlank()) null else {
        TaskErrorBanner(
          stepIndex = e.optInt("stepIndex", 0),
          message = msg,
          errorId = e.optString("errorId", ""),
          reason = e.optString("reason", ""),
          errorCode = e.optInt("errorCode", 0),
          isInsufficientCredits = e.optBoolean("isInsufficientCredits", false),
          createdAt = e.optString("createdAt", ""),
        )
      }
    }

    return TaskDetail(
      summary = summary,
      focus = transcript?.optString("focus", "") ?: "",
      planSteps = planSteps,
      transcriptSource = transcript?.optString("source", "") ?: "",
      steps = steps,
      artifacts = artifacts,
      pendingInteractions = pending,
      runningTasks = runningTasks,
      latestError = latestError,
      queuedMessages = queued,
    )
  }

  private fun encodeImages(images: List<LocalImageAttachment>): JSONArray {
    val arr = JSONArray()
    for (img in images) {
      arr.put(
        JSONObject()
          .put("mimeType", img.mimeType)
          .put("dataBase64", img.base64Data)
          .put("name", img.name)
      )
    }
    return arr
  }

  suspend fun startTask(
    baseUrl: String,
    token: String,
    prompt: String,
    title: String = "",
    model: String = "",
    images: List<LocalImageAttachment> = emptyList(),
    workspace: String = "",
    permissionMode: String = "",
  ): String {
    val body = JSONObject().put("prompt", prompt)
    if (title.isNotBlank()) body.put("title", title.trim())
    if (model.isNotBlank()) body.put("model", model.trim())
    if (workspace.isNotBlank()) body.put("workspace", workspace.trim())
    if (permissionMode.isNotBlank()) body.put("permissionMode", permissionMode.trim())
    if (images.isNotEmpty()) body.put("images", encodeImages(images))
    val json = request(baseUrl, "/tasks", method = "POST", token = token, body = body)
    return json.optString("conversationId", "")
  }

  suspend fun sendMessage(
    baseUrl: String,
    token: String,
    id: String,
    content: String,
    images: List<LocalImageAttachment> = emptyList(),
    model: String = "",
    permissionMode: String = "",
  ) {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    val body = JSONObject().put("content", content)
    if (images.isNotEmpty()) body.put("images", encodeImages(images))
    if (model.isNotBlank()) body.put("model", model.trim())
    if (permissionMode.isNotBlank()) body.put("permissionMode", permissionMode.trim())
    request(baseUrl, "/tasks/$encodedId/messages", method = "POST", token = token, body = body)
  }

  suspend fun abortTask(baseUrl: String, token: String, id: String) {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    request(baseUrl, "/tasks/$encodedId/abort", method = "POST", token = token, body = JSONObject())
  }

  suspend fun getRevertPreview(
    baseUrl: String,
    token: String,
    id: String,
    stepIndex: Int,
  ): List<RevertFilePreview> {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    val json = request(baseUrl, "/tasks/$encodedId/revert-preview?stepIndex=$stepIndex", token = token)
    val arr = json.optJSONArray("files") ?: JSONArray()
    return List(arr.length()) { i ->
      val o = arr.getJSONObject(i)
      RevertFilePreview(
        name = o.optString("name", ""),
        path = o.optString("path", ""),
        actionType = o.optString("actionType", ""),
        added = o.optInt("added", 0),
        removed = o.optInt("removed", 0),
        diff = o.optString("diff", ""),
      )
    }
  }

  suspend fun revertToStep(
    baseUrl: String,
    token: String,
    id: String,
    stepIndex: Int,
    conversationOnly: Boolean = false,
  ) {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    val body = JSONObject()
      .put("stepIndex", stepIndex)
      .put("conversationOnly", conversationOnly)
    request(baseUrl, "/tasks/$encodedId/revert", method = "POST", token = token, body = body)
  }

  suspend fun enqueueMessage(
    baseUrl: String,
    token: String,
    id: String,
    content: String,
    images: List<LocalImageAttachment> = emptyList(),
    model: String = "",
    permissionMode: String = "",
  ) {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    val body = JSONObject().put("content", content)
    if (images.isNotEmpty()) body.put("images", encodeImages(images))
    if (model.isNotBlank()) body.put("model", model.trim())
    if (permissionMode.isNotBlank()) body.put("permissionMode", permissionMode.trim())
    request(baseUrl, "/tasks/$encodedId/queue", method = "POST", token = token, body = body)
  }

  suspend fun sendQueuedNow(baseUrl: String, token: String, id: String, msgId: String) {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    val encodedMsg = URLEncoder.encode(msgId, "UTF-8")
    request(baseUrl, "/tasks/$encodedId/queue/$encodedMsg/send", method = "POST", token = token, body = JSONObject())
  }

  suspend fun updateQueuedMessage(baseUrl: String, token: String, id: String, msgId: String, content: String) {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    val encodedMsg = URLEncoder.encode(msgId, "UTF-8")
    val body = JSONObject().put("content", content)
    request(baseUrl, "/tasks/$encodedId/queue/$encodedMsg", method = "PUT", token = token, body = body)
  }

  suspend fun deleteQueuedMessage(baseUrl: String, token: String, id: String, msgId: String) {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    val encodedMsg = URLEncoder.encode(msgId, "UTF-8")
    request(baseUrl, "/tasks/$encodedId/queue/$encodedMsg", method = "DELETE", token = token)
  }

  private fun parseTerminalSummary(obj: JSONObject): TerminalSummary = TerminalSummary(
    id = obj.optString("id", ""),
    title = obj.optString("title", "Terminal"),
    cwd = obj.optString("cwd", ""),
    shell = obj.optString("shell", ""),
    pid = if (obj.has("pid") && !obj.isNull("pid")) obj.optInt("pid") else null,
    running = obj.optBoolean("running", true),
    exitCode = if (obj.has("exitCode") && !obj.isNull("exitCode")) obj.optInt("exitCode") else null,
    offset = obj.optInt("offset", 0),
    preview = obj.optString("preview", ""),
  )

  suspend fun listTerminals(baseUrl: String, token: String): TerminalsPayload {
    val json = request(baseUrl, "/terminals", token = token)
    val arr = json.optJSONArray("terminals") ?: JSONArray()
    val terms = List(arr.length()) { i -> parseTerminalSummary(arr.getJSONObject(i)) }
    val pArr = json.optJSONArray("hostProcesses") ?: JSONArray()
    val procs = List(pArr.length()) { i ->
      val p = pArr.getJSONObject(i)
      HostProcessInfo(
        pid = p.optInt("pid", 0),
        name = p.optString("name", ""),
        label = p.optString("label", p.optString("name", "")),
        kind = p.optString("kind", ""),
        commandLine = p.optString("commandLine", ""),
        protected = p.optBoolean("protected", false),
      )
    }.filter { it.pid > 0 }
    return TerminalsPayload(terminals = terms, hostProcesses = procs)
  }

  suspend fun getBridgeLogs(baseUrl: String, token: String): String {
    val json = request(baseUrl, "/terminals/logs/bridge", token = token)
    return json.optString("text", "")
  }

  suspend fun createProject(baseUrl: String, token: String, name: String): ContextEntry {
    val body = JSONObject().put("name", name.trim())
    val json = request(baseUrl, "/projects", method = "POST", token = token, body = body)
    val p = json.getJSONObject("project")
    return ContextEntry(
      name = p.optString("name", name.trim()),
      path = p.optString("path", name.trim()),
      absolutePath = p.optString("absolutePath", ""),
    )
  }

  suspend fun killHostProcess(baseUrl: String, token: String, pid: Int) {
    request(baseUrl, "/terminals/process/$pid", method = "DELETE", token = token)
  }

  suspend fun createTerminal(
    baseUrl: String,
    token: String,
    title: String = "",
    cwd: String = "",
    shell: String = "",
    conversationId: String = "",
  ): TerminalSummary {
    val body = JSONObject()
    if (title.isNotBlank()) body.put("title", title.trim())
    if (cwd.isNotBlank()) body.put("cwd", cwd.trim())
    if (shell.isNotBlank()) body.put("shell", shell.trim())
    if (conversationId.isNotBlank()) body.put("conversationId", conversationId.trim())
    val json = request(baseUrl, "/terminals", method = "POST", token = token, body = body)
    return parseTerminalSummary(json.getJSONObject("terminal"))
  }

  suspend fun getTerminal(
    baseUrl: String,
    token: String,
    id: String,
    since: Int = 0,
  ): TerminalSnapshot {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    val json = request(baseUrl, "/terminals/$encodedId?since=$since", token = token)
    return TerminalSnapshot(
      terminal = parseTerminalSummary(json.getJSONObject("terminal")),
      output = json.optString("output", ""),
      offset = json.optInt("offset", 0),
      reset = json.optBoolean("reset", false),
    )
  }

  suspend fun sendTerminalInput(
    baseUrl: String,
    token: String,
    id: String,
    input: String = "",
    appendNewline: Boolean = true,
    signal: String = "",
  ) {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    val body = JSONObject()
      .put("input", input)
      .put("appendNewline", appendNewline)
    if (signal.isNotBlank()) body.put("signal", signal)
    request(baseUrl, "/terminals/$encodedId/input", method = "POST", token = token, body = body)
  }

  suspend fun closeTerminal(baseUrl: String, token: String, id: String) {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    request(baseUrl, "/terminals/$encodedId", method = "DELETE", token = token)
  }

  suspend fun submitInteraction(
    baseUrl: String,
    token: String,
    id: String,
    payload: JSONObject,
  ) {
    val encodedId = URLEncoder.encode(id, "UTF-8")
    request(baseUrl, "/tasks/$encodedId/interactions", method = "POST", token = token, body = payload)
  }

  suspend fun readArtifact(
    baseUrl: String,
    token: String,
    taskId: String,
    name: String,
  ): ArtifactContent {
    val encodedId = URLEncoder.encode(taskId, "UTF-8")
    val encodedName = name.split("/").joinToString("/") {
      URLEncoder.encode(it, "UTF-8").replace("+", "%20")
    }
    val json = request(baseUrl, "/tasks/$encodedId/artifacts/$encodedName", token = token)
    return ArtifactContent(
      name = json.optString("name", name),
      size = json.optLong("size", 0L),
      text = json.optString("text", ""),
      tooLarge = json.optBoolean("tooLarge", false),
    )
  }

  private fun parseSummary(obj: JSONObject): TaskSummary = TaskSummary(
    id = obj.optString("id", ""),
    title = obj.optString("title", ""),
    preview = obj.optString("preview", ""),
    steps = obj.optInt("steps", 0),
    status = obj.optString("status", "unknown"),
    needsAttention = obj.optBoolean("needsAttention", false),
    killed = obj.optBoolean("killed", false),
    modifiedAt = obj.optString("modifiedAt", ""),
    workspacePath = obj.optString("workspacePath", ""),
    workspaceName = obj.optString("workspaceName", ""),
    pinned = obj.optBoolean("pinned", false),
  )

  private fun parseTranscriptStep(obj: JSONObject): TranscriptStep {
    val qArr = obj.optJSONArray("questions") ?: JSONArray()
    val questions = List(qArr.length()) { i ->
      val q = qArr.getJSONObject(i)
      val optsArr = q.optJSONArray("options") ?: JSONArray()
      HistoryQuestion(
        question = q.optString("question", ""),
        options = List(optsArr.length()) { j -> optsArr.optString(j, "") },
        multiSelect = q.optBoolean("multiSelect", false),
      )
    }

    val pArr = obj.optJSONArray("permissions") ?: JSONArray()
    val permissions = List(pArr.length()) { i ->
      val p = pArr.getJSONObject(i)
      PermissionEntry(title = p.optString("title", ""), detail = p.optString("detail", ""))
    }

    val tArr = obj.optJSONArray("tools") ?: JSONArray()
    val tools = List(tArr.length()) { i ->
      val t = tArr.getJSONObject(i)
      ToolEntry(
        name = t.optString("name", ""),
        detail = t.optString("detail", ""),
        command = t.optString("command", ""),
        added = t.optInt("added", 0),
        removed = t.optInt("removed", 0),
        path = t.optString("path", ""),
        diff = t.optString("diff", ""),
      )
    }

    val cArr = obj.optJSONArray("checklist") ?: JSONArray()
    val checklist = List(cArr.length()) { i ->
      val c = cArr.getJSONObject(i)
      PlanStep(title = c.optString("title", ""), status = c.optString("status", "pending"))
    }

    val mArr = obj.optJSONArray("media") ?: JSONArray()
    val media = List(mArr.length()) { i ->
      val m = mArr.getJSONObject(i)
      MediaEntry(
        mimeType = m.optString("mimeType", "image/jpeg"),
        name = m.optString("name", "image"),
        path = m.optString("path", ""),
      )
    }

    return TranscriptStep(
      index = obj.optInt("index", 0),
      type = obj.optString("type", ""),
      status = obj.optString("status", ""),
      source = obj.optString("source", ""),
      model = obj.optString("model", ""),
      text = obj.optString("text", ""),
      createdAt = obj.optString("createdAt", ""),
      errorId = obj.optString("errorId", ""),
      errorReason = obj.optString("reason", ""),
      errorCode = obj.optInt("errorCode", 0),
      isInsufficientCredits = obj.optBoolean("isInsufficientCredits", false),
      thinking = obj.optString("thinking", ""),
      thinkingDurationMs = obj.optLong("thinkingDurationMs", 0L),
      media = media,
      questions = questions,
      permissions = permissions,
      tools = tools,
      checklist = checklist,
    )
  }

  private fun parsePendingInteraction(obj: JSONObject): PendingInteraction {
    val qArr = obj.optJSONArray("questions") ?: JSONArray()
    val questions = List(qArr.length()) { i ->
      val q = qArr.getJSONObject(i)
      val optsArr = q.optJSONArray("options") ?: JSONArray()
      PendingQuestion(
        question = q.optString("question", ""),
        multiSelect = q.optBoolean("multiSelect", false),
        options = List(optsArr.length()) { j ->
          val opt = optsArr.getJSONObject(j)
          QuestionOption(id = opt.optString("id", ""), text = opt.optString("text", ""))
        },
      )
    }

    return PendingInteraction(
      kind = obj.optString("kind", ""),
      trajectoryId = obj.optString("trajectoryId", ""),
      stepIndex = obj.optInt("stepIndex", 0),
      questions = questions,
      actionDescription = obj.optString("actionDescription", ""),
      target = obj.optString("target", ""),
      proposedCommandLine = obj.optString("proposedCommandLine", ""),
    )
  }
}
