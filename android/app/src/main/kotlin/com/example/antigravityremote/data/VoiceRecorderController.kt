package com.example.antigravityremote.data

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class VoiceTranscriptAccumulator(
  val prefix: String = "",
  val committed: String = "",
  val draft: String = "",
) {
  fun applyUpdate(text: String, isFinal: Boolean): VoiceTranscriptAccumulator {
    val clean = text.trim()
    if (clean.isEmpty()) {
      return if (isFinal) copy(draft = "") else this
    }
    if (!isFinal) {
      return copy(draft = clean)
    }
    val nextCommitted = when {
      committed.isEmpty() -> clean
      clean.startsWith(committed, ignoreCase = false) -> clean
      committed.endsWith(clean) -> committed
      else -> "$committed $clean"
    }
    return copy(committed = nextCommitted, draft = "")
  }

  fun renderedText(): String {
    val spoken = when {
      committed.isNotEmpty() && draft.isNotEmpty() -> {
        if (draft.startsWith(committed)) draft else "$committed $draft"
      }
      committed.isNotEmpty() -> committed
      else -> draft
    }.trim()
    return when {
      prefix.isBlank() -> spoken
      spoken.isBlank() -> prefix
      else -> "${prefix.trimEnd()} $spoken"
    }
  }
}

class VoiceRecorderController(
  private val scope: CoroutineScope,
) {
  var isRecording by mutableStateOf(false)
    private set
  var isFinalizing by mutableStateOf(false)
    private set
  var isUpstreamReady by mutableStateOf(false)
    private set
  var amplitude by mutableFloatStateOf(0f)
    private set
  var elapsedSeconds by mutableIntStateOf(0)
    private set

  private var captureJob: Job? = null
  private var eventsJob: Job? = null
  private var timerJob: Job? = null
  private var activeBaseUrl = ""
  private var activeToken = ""
  private var activeSessionId = ""
  private var lastSentSeq = 0
  private var accumulator = VoiceTranscriptAccumulator()
  private var onTextCallback: (String) -> Unit = {}
  private var onErrorCallback: (String) -> Unit = {}

  @Volatile
  private var stopRequested = false

  @SuppressLint("MissingPermission")
  fun start(
    baseUrl: String,
    token: String,
    cascadeId: String,
    existingText: String,
    onTextUpdate: (String) -> Unit,
    onError: (String) -> Unit,
  ) {
    if (isRecording || isFinalizing || baseUrl.isBlank()) return
    stopRequested = false
    activeBaseUrl = baseUrl
    activeToken = token
    activeSessionId = ""
    lastSentSeq = 0
    accumulator = VoiceTranscriptAccumulator(prefix = existingText.trimEnd())
    onTextCallback = onTextUpdate
    onErrorCallback = onError
    isRecording = true
    isFinalizing = false
    isUpstreamReady = false
    amplitude = 0f
    elapsedSeconds = 0

    timerJob = scope.launch {
      while (isActive && isRecording) {
        delay(1000L)
        if (isRecording) elapsedSeconds++
      }
    }

    captureJob = scope.launch(Dispatchers.IO) {
      val sampleRate = 16000
      val minBuf = AudioRecord.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      )
      if (minBuf <= 0) {
        withContext(Dispatchers.Main) {
          onErrorCallback("Microphone audio format unsupported")
          resetState()
        }
        return@launch
      }
      val chunkBytes = 8000 // ~250ms at 16kHz 16-bit mono
      val recorder = AudioRecord(
        MediaRecorder.AudioSource.MIC,
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
        maxOf(minBuf * 2, chunkBytes * 2),
      )
      if (recorder.state != AudioRecord.STATE_INITIALIZED) {
        runCatching { recorder.release() }
        withContext(Dispatchers.Main) {
          onErrorCallback("Could not initialize microphone")
          resetState()
        }
        return@launch
      }

      try {
        val sid = BridgeClient.createAudioSession(
          baseUrl = baseUrl,
          token = token,
          cascadeId = cascadeId,
          preCursorText = existingText.trimEnd(),
        )
        if (sid.isBlank()) throw IllegalStateException("Bridge returned empty audio session id")
        activeSessionId = sid

        eventsJob = scope.launch {
          try {
            BridgeClient.streamAudioEvents(
              baseUrl = baseUrl,
              token = token,
              sessionId = sid,
              onReady = {
                withContext(Dispatchers.Main) { isUpstreamReady = true }
              },
              onTranscription = { chunkText, isFinal ->
                withContext(Dispatchers.Main) {
                  accumulator = accumulator.applyUpdate(chunkText, isFinal)
                  onTextCallback(accumulator.renderedText())
                }
              },
              onComplete = {
                withContext(Dispatchers.Main) { isUpstreamReady = false }
              },
              onError = { msg ->
                withContext(Dispatchers.Main) {
                  if (msg.isNotBlank()) onErrorCallback(msg)
                }
              },
            )
          } catch (_: CancellationException) {
          } catch (_: Exception) {
          }
        }

        recorder.startRecording()
        val buf = ByteArray(chunkBytes)
        while (isActive && !stopRequested) {
          var filled = 0
          while (filled < chunkBytes && isActive && !stopRequested) {
            val read = recorder.read(buf, filled, chunkBytes - filled)
            if (read <= 0) break
            filled += read
          }
          if (filled > 0) {
            val norm = computeNormalizedRms(buf, filled)
            withContext(Dispatchers.Main) { amplitude = norm }
            val seq = ++lastSentSeq
            BridgeClient.pushAudioChunk(baseUrl, token, sid, buf, filled, seq)
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        withContext(Dispatchers.Main) {
          onErrorCallback(e.message ?: "Voice recording failed")
          resetState()
        }
      } finally {
        runCatching {
          if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
            recorder.stop()
          }
        }
        runCatching { recorder.release() }
      }
    }
  }

  fun stopAndTranscribe() {
    if (!isRecording || isFinalizing) return
    stopRequested = true
    isRecording = false
    isFinalizing = true
    amplitude = 0f
    timerJob?.cancel()

    val cap = captureJob
    val ev = eventsJob
    val sid = activeSessionId
    val url = activeBaseUrl
    val tok = activeToken

    scope.launch {
      try {
        cap?.join()
        if (sid.isNotBlank() && url.isNotBlank()) {
          BridgeClient.endAudioSession(url, tok, sid, lastSentSeq)
        }
        ev?.join()
      } catch (e: Exception) {
        onErrorCallback(e.message ?: "Could not finish transcription")
      } finally {
        resetState()
      }
    }
  }

  fun cancel() {
    stopRequested = true
    val cap = captureJob
    val ev = eventsJob
    val sid = activeSessionId
    val url = activeBaseUrl
    val tok = activeToken
    val restore = accumulator.prefix
    resetState()
    onTextCallback(restore)
    scope.launch {
      runCatching { cap?.cancelAndJoin() }
      runCatching { ev?.cancelAndJoin() }
      if (sid.isNotBlank() && url.isNotBlank()) {
        runCatching { BridgeClient.cancelAudioSession(url, tok, sid) }
      }
    }
  }

  private fun resetState() {
    timerJob?.cancel()
    timerJob = null
    isRecording = false
    isFinalizing = false
    isUpstreamReady = false
    amplitude = 0f
    elapsedSeconds = 0
  }

  private fun computeNormalizedRms(pcm16: ByteArray, length: Int): Float {
    val samples = length / 2
    if (samples <= 0) return 0f
    var sumSq = 0.0
    var i = 0
    while (i + 1 < length) {
      val lo = pcm16[i].toInt() and 0xFF
      val hi = pcm16[i + 1].toInt()
      val sample = (hi shl 8) or lo
      val norm = sample / 32768.0
      sumSq += norm * norm
      i += 2
    }
    val rms = sqrt(sumSq / samples).toFloat()
    return (rms * 5.0f).coerceIn(0f, 1f)
  }
}
