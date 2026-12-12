package com.example.antigravityremote.data

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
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
import org.json.JSONObject
import javax.net.ssl.SSLSocketFactory

internal data class VoiceCaptionLine(
  val speaker: String,
  val text: String,
  val seq: Int,
)

internal class SimpleWebSocket(
  private val socket: Socket,
  private val input: InputStream,
  private val output: OutputStream,
) {
  private val writeLock = Any()
  private val random = SecureRandom()

  fun sendBinary(bytes: ByteArray, length: Int = bytes.size) {
    sendFrame(opcode = 0x02, bytes = bytes, length = length)
  }

  fun sendText(text: String) {
    val raw = text.toByteArray(Charsets.UTF_8)
    sendFrame(opcode = 0x01, bytes = raw, length = raw.size)
  }

  fun sendPong(bytes: ByteArray) {
    sendFrame(opcode = 0x0A, bytes = bytes, length = bytes.size)
  }

  fun close() {
    runCatching { sendFrame(0x08, ByteArray(0), 0) }
    runCatching { socket.close() }
  }

  private fun sendFrame(opcode: Int, bytes: ByteArray, length: Int) {
    val hdr = ByteArrayOutputStream(14)
    hdr.write(0x80 or (opcode and 0x0F))
    when {
      length < 126 -> hdr.write(0x80 or length)
      length < 65536 -> {
        hdr.write(0x80 or 126)
        hdr.write((length ushr 8) and 0xFF)
        hdr.write(length and 0xFF)
      }
      else -> {
        hdr.write(0x80 or 127)
        val l = length.toLong()
        for (shift in 56 downTo 0 step 8) {
          hdr.write(((l ushr shift) and 0xFFL).toInt())
        }
      }
    }
    val mask = ByteArray(4)
    random.nextBytes(mask)
    val masked = ByteArray(length)
    for (i in 0 until length) {
      masked[i] = (bytes[i].toInt() xor (mask[i and 3].toInt() and 0xFF)).toByte()
    }
    synchronized(writeLock) {
      output.write(hdr.toByteArray())
      output.write(mask)
      if (length > 0) output.write(masked)
      output.flush()
    }
  }

  fun readLoop(onText: (String) -> Unit, onBinary: (ByteArray) -> Unit) {
    var fragOpcode = 0
    val fragBuf = ByteArrayOutputStream()
    while (true) {
      val b0 = input.read()
      if (b0 < 0) break
      val b1 = input.read()
      if (b1 < 0) break
      val fin = (b0 and 0x80) != 0
      val opcode = b0 and 0x0F
      val masked = (b1 and 0x80) != 0
      var len = (b1 and 0x7F).toLong()
      if (len == 126L) {
        val hi = readByteOrEof()
        val lo = readByteOrEof()
        len = ((hi shl 8) or lo).toLong()
      } else if (len == 127L) {
        var acc = 0L
        repeat(8) {
          acc = (acc shl 8) or readByteOrEof().toLong()
        }
        len = acc
      }
      if (len < 0 || len > 8 * 1024 * 1024) break
      val maskKey = if (masked) readFully(4) else null
      val payload = readFully(len.toInt())
      if (maskKey != null) {
        for (i in payload.indices) {
          payload[i] = (payload[i].toInt() xor (maskKey[i and 3].toInt() and 0xFF)).toByte()
        }
      }
      when {
        opcode == 0x08 -> break
        opcode == 0x09 -> runCatching { sendPong(payload) }
        opcode == 0x0A -> Unit
        else -> {
          if (opcode != 0) {
            fragOpcode = opcode
            fragBuf.reset()
          }
          fragBuf.write(payload)
          if (fin) {
            val full = fragBuf.toByteArray()
            val op = fragOpcode
            fragOpcode = 0
            fragBuf.reset()
            if (op == 0x01) {
              onText(String(full, Charsets.UTF_8))
            } else if (op == 0x02) {
              onBinary(full)
            }
          }
        }
      }
    }
  }

  private fun readByteOrEof(): Int {
    val b = input.read()
    if (b < 0) throw EOFException("Unexpected EOF")
    return b
  }

  private fun readFully(n: Int): ByteArray {
    val out = ByteArray(n)
    var off = 0
    while (off < n) {
      val r = input.read(out, off, n - off)
      if (r < 0) throw EOFException("Unexpected EOF")
      off += r
    }
    return out
  }

  companion object {
    fun connect(
      httpBaseUrl: String,
      pathAndQuery: String,
      token: String,
      onSocketCreated: (Socket) -> Unit = {},
    ): SimpleWebSocket {
      val parsed = URL(httpBaseUrl.trim().trimEnd('/'))
      val isHttps = parsed.protocol.equals("https", ignoreCase = true)
      val host = parsed.host
      val port = if (parsed.port > 0) parsed.port else if (isHttps) 443 else 80
      val rawSocket = Socket()
      onSocketCreated(rawSocket)
      rawSocket.connect(InetSocketAddress(host, port), 8000)
      rawSocket.tcpNoDelay = true
      val socket: Socket = if (isHttps) {
        (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(rawSocket, host, port, true).also {
          onSocketCreated(it)
        }
      } else {
        rawSocket
      }
      val keyBytes = ByteArray(16)
      SecureRandom().nextBytes(keyBytes)
      val wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
      val out = socket.getOutputStream()
      val req = buildString {
        append("GET ").append(pathAndQuery).append(" HTTP/1.1\r\n")
        append("Host: ").append(host).append(':').append(port).append("\r\n")
        append("Upgrade: websocket\r\n")
        append("Connection: Upgrade\r\n")
        append("Sec-WebSocket-Key: ").append(wsKey).append("\r\n")
        append("Sec-WebSocket-Version: 13\r\n")
        if (token.isNotBlank()) {
          append("Authorization: Bearer ").append(token.trim()).append("\r\n")
        }
        append("\r\n")
      }
      out.write(req.toByteArray(Charsets.UTF_8))
      out.flush()

      val inp = BufferedInputStream(socket.getInputStream())
      val headerBuf = ByteArrayOutputStream()
      var prev3 = 0
      var prev2 = 0
      var prev1 = 0
      while (true) {
        val b = inp.read()
        if (b < 0) throw IllegalStateException("Connection closed during WebSocket handshake")
        headerBuf.write(b)
        if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) break
        if (headerBuf.size() > 16384) throw IllegalStateException("WebSocket response header too large")
        prev3 = prev2
        prev2 = prev1
        prev1 = b
      }
      val hdrStr = String(headerBuf.toByteArray(), Charsets.UTF_8)
      val statusLine = hdrStr.lineSequence().firstOrNull().orEmpty()
      if (!statusLine.contains(" 101 ")) {
        runCatching { socket.close() }
        throw IllegalStateException("Voice relay rejected connection: $statusLine")
      }
      return SimpleWebSocket(socket, inp, out)
    }
  }
}

class VoiceCallController(
  private val context: Context,
  private val scope: CoroutineScope,
) {
  var isCallOpen by mutableStateOf(false)
    private set
  var callState by mutableStateOf("idle")
    private set
  var statusMessage by mutableStateOf("")
    private set
  var isMuted by mutableStateOf(false)
    private set
  var isSpeakerOn by mutableStateOf(true)
    private set
  var isAiSpeaking by mutableStateOf(false)
    private set
  var micAmplitude by mutableFloatStateOf(0f)
    private set
  var speakerAmplitude by mutableFloatStateOf(0f)
    private set
  var userSpeech by mutableStateOf("")
    private set
  var aiTranscript by mutableStateOf("")
    private set
  var elapsedSeconds by mutableIntStateOf(0)
    private set
  var activeVoice by mutableStateOf("Fola")
    private set
  var activeTaskId by mutableStateOf("")
    private set

  @Volatile private var callGeneration: Long = 0L
  private var callJob: Job? = null
  private var micJob: Job? = null
  private var timerJob: Job? = null
  @Volatile private var wsClient: SimpleWebSocket? = null
  @Volatile private var activeRawSocket: Socket? = null
  @Volatile private var audioTrack: AudioTrack? = null
  private var lastAiAudioMs = 0L
  private var prevAudioMode: Int? = null
  private var prevSpeakerState: Boolean? = null

  @SuppressLint("MissingPermission")
  fun start(
    baseUrl: String,
    token: String,
    cascadeId: String,
    voice: String = "Fola",
  ) {
    if (baseUrl.isBlank() || cascadeId.isBlank()) return
    val myGen = ++callGeneration
    val prevCallJob = callJob
    val prevMicJob = micJob
    val prevTimerJob = timerJob
    val prevWs = wsClient
    val prevSocket = activeRawSocket
    callJob = null
    micJob = null
    timerJob = null
    wsClient = null
    activeRawSocket = null
    prevTimerJob?.cancel()
    prevMicJob?.cancel()
    prevCallJob?.cancel()

    val chosenVoice = voice.ifBlank { "Fola" }
    activeVoice = chosenVoice
    activeTaskId = cascadeId
    isCallOpen = true
    callState = "starting"
    statusMessage = "Connecting to Antigravity Voice…"
    isMuted = false
    isSpeakerOn = true
    isAiSpeaking = false
    micAmplitude = 0f
    speakerAmplitude = 0f
    userSpeech = ""
    aiTranscript = ""
    elapsedSeconds = 0

    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    if (audioManager != null) {
      runCatching {
        if (prevAudioMode == null) prevAudioMode = audioManager.mode
        if (prevSpeakerState == null) prevSpeakerState = audioManager.isSpeakerphoneOn
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        applySpeakerRouting(audioManager, true)
      }
    }

    timerJob = scope.launch {
      while (isActive && isCallOpen && callGeneration == myGen) {
        delay(500L)
        if (callGeneration != myGen) break
        if (System.currentTimeMillis() - lastAiAudioMs > 550L && isAiSpeaking) {
          isAiSpeaking = false
          speakerAmplitude = 0f
        }
        if (isCallOpen && elapsedSeconds * 1000L < 3_600_000L) {
          delay(500L)
          if (isCallOpen && callState == "listening" && callGeneration == myGen) elapsedSeconds++
        }
      }
    }

    callJob = scope.launch(Dispatchers.IO) {
      if (prevWs != null || prevSocket != null || prevMicJob != null || prevCallJob != null) {
        runCatching { prevWs?.sendText("""{"type":"stop"}""") }
        runCatching { prevWs?.close() }
        runCatching { prevSocket?.close() }
        runCatching { prevMicJob?.cancelAndJoin() }
        runCatching { prevCallJob?.cancelAndJoin() }
      }
      if (!isActive || callGeneration != myGen) return@launch

      var recorder: AudioRecord? = null
      var aec: AcousticEchoCanceler? = null
      var ns: NoiseSuppressor? = null
      var track: AudioTrack? = null
      var ws: SimpleWebSocket? = null
      var rawSock: Socket? = null
      var localMicJob: Job? = null
      try {
        val encodedId = URLEncoder.encode(cascadeId, "UTF-8").replace("+", "%20")
        val encodedVoice = URLEncoder.encode(chosenVoice, "UTF-8").replace("+", "%20")
        ws = SimpleWebSocket.connect(baseUrl, "/tasks/$encodedId/voice?voice=$encodedVoice", token) { sock ->
          rawSock = sock
          if (callGeneration == myGen) {
            activeRawSocket = sock
          } else {
            runCatching { sock.close() }
          }
        }
        if (!isActive || callGeneration != myGen) {
          runCatching { ws.sendText("""{"type":"stop"}""") }
          runCatching { ws.close() }
          runCatching { rawSock?.close() }
          return@launch
        }
        wsClient = ws

        val outRate = 24000
        val minOut = AudioTrack.getMinBufferSize(
          outRate,
          AudioFormat.CHANNEL_OUT_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
        )
        track = AudioTrack.Builder()
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
              .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
              .build()
          )
          .setAudioFormat(
            AudioFormat.Builder()
              .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
              .setSampleRate(outRate)
              .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
              .build()
          )
          .setBufferSizeInBytes(maxOf(minOut * 2, 16384))
          .setTransferMode(AudioTrack.MODE_STREAM)
          .build()
        track.play()
        if (callGeneration == myGen) {
          audioTrack = track
          applySpeakerRouting(audioManager, isSpeakerOn, track)
        }

        val inRate = 16000
        val chunkBytes = 3200 // 100ms at 16kHz PCM16 mono
        val minIn = AudioRecord.getMinBufferSize(
          inRate,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
        )
        recorder = AudioRecord(
          MediaRecorder.AudioSource.VOICE_COMMUNICATION,
          inRate,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
          maxOf(minIn * 2, chunkBytes * 4),
        )
        if (recorder.state == AudioRecord.STATE_INITIALIZED) {
          if (AcousticEchoCanceler.isAvailable()) {
            aec = runCatching {
              AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true }
            }.getOrNull()
          }
          if (NoiseSuppressor.isAvailable()) {
            ns = runCatching {
              NoiseSuppressor.create(recorder.audioSessionId)?.apply { enabled = true }
            }.getOrNull()
          }
          recorder.startRecording()
          localMicJob = launch(Dispatchers.IO) {
            val buf = ByteArray(chunkBytes)
            while (isActive && callGeneration == myGen) {
              var off = 0
              while (off < chunkBytes && isActive && callGeneration == myGen) {
                val n = recorder.read(buf, off, chunkBytes - off)
                if (n <= 0) break
                off += n
              }
              if (off > 0 && isActive && callGeneration == myGen) {
                if (!isMuted) {
                  val amp = computeRms(buf, off)
                  withContext(Dispatchers.Main) {
                    if (callGeneration == myGen) micAmplitude = amp
                  }
                  ws.sendBinary(buf, off)
                } else {
                  withContext(Dispatchers.Main) {
                    if (callGeneration == myGen) micAmplitude = 0f
                  }
                }
              }
            }
          }
          if (callGeneration == myGen) {
            micJob = localMicJob
          }
        } else {
          withContext(Dispatchers.Main) {
            if (callGeneration == myGen) statusMessage = "Microphone unavailable"
          }
        }

        ws.readLoop(
          onText = { jsonText ->
            if (callGeneration != myGen) return@readLoop
            val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return@readLoop
            when (obj.optString("type")) {
              "status" -> {
                val st = obj.optString("state", "")
                val msg = obj.optString("message", "")
                val reason = obj.optString("failureReason", "")
                scope.launch(Dispatchers.Main) {
                  if (callGeneration != myGen) return@launch
                  if (st.isNotBlank()) callState = st
                  statusMessage = when {
                    msg.isNotBlank() -> msg
                    reason.isNotBlank() -> reason.replace('_', ' ')
                    st == "listening" -> "Listening"
                    st == "starting" -> "Connecting…"
                    st == "retrying" -> "Reconnecting…"
                    st == "stopping" -> "Ending call…"
                    else -> statusMessage
                  }
                }
              }
              "voice_transcript" -> {
                val txt = obj.optString("text", "")
                if (txt.isNotBlank()) {
                  scope.launch(Dispatchers.Main) {
                    if (callGeneration == myGen) aiTranscript = appendTranscript(aiTranscript, txt)
                  }
                }
              }
              "user_speech" -> {
                val txt = obj.optString("text", "")
                val interim = obj.optBoolean("interim", false)
                if (txt.isNotBlank()) {
                  scope.launch(Dispatchers.Main) {
                    if (callGeneration == myGen) userSpeech = if (interim) txt.trim() else txt.trim()
                  }
                }
              }
              "clear_audio" -> {
                runCatching {
                  track.pause()
                  track.flush()
                  track.play()
                }
                scope.launch(Dispatchers.Main) {
                  if (callGeneration == myGen) {
                    isAiSpeaking = false
                    speakerAmplitude = 0f
                  }
                }
              }
              "closed" -> {
                scope.launch(Dispatchers.Main) {
                  if (callGeneration == myGen && callState != "failed") callState = "closed"
                }
              }
            }
          },
          onBinary = { pcm ->
            if (callGeneration == myGen && pcm.isNotEmpty()) {
              track.write(pcm, 0, pcm.size)
              lastAiAudioMs = System.currentTimeMillis()
              val amp = computeRms(pcm, pcm.size)
              scope.launch(Dispatchers.Main) {
                if (callGeneration == myGen) {
                  isAiSpeaking = true
                  speakerAmplitude = amp
                }
              }
            }
          },
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (callGeneration == myGen) {
          withContext(Dispatchers.Main) {
            if (callGeneration == myGen) {
              callState = "failed"
              statusMessage = e.message ?: "Voice connection failed"
            }
          }
        }
      } finally {
        localMicJob?.cancel()
        runCatching {
          if (recorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
            recorder.stop()
          }
        }
        runCatching { aec?.release() }
        runCatching { ns?.release() }
        runCatching { recorder?.release() }
        runCatching {
          track?.pause()
          track?.flush()
          track?.stop()
          track?.release()
        }
        runCatching { ws?.sendText("""{"type":"stop"}""") }
        runCatching { ws?.close() }
        runCatching { rawSock?.close() }
        if (callGeneration == myGen) {
          audioTrack = null
          wsClient = null
          activeRawSocket = null
          micJob = null
          withContext(Dispatchers.Main) {
            if (callGeneration == myGen) {
              restoreAudioManager(audioManager)
              if (callState != "failed") {
                isCallOpen = false
                callState = "idle"
              }
              isAiSpeaking = false
              micAmplitude = 0f
              speakerAmplitude = 0f
            }
          }
        }
      }
    }
  }

  fun toggleMute() {
    isMuted = !isMuted
    if (isMuted) micAmplitude = 0f
  }

  fun toggleSpeaker() {
    val next = !isSpeakerOn
    isSpeakerOn = next
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    applySpeakerRouting(audioManager, next, audioTrack)
  }

  fun endCall() {
    callGeneration++
    val job = callJob
    val mJob = micJob
    val tJob = timerJob
    val ws = wsClient
    val rawSock = activeRawSocket
    callJob = null
    micJob = null
    timerJob = null
    wsClient = null
    activeRawSocket = null
    audioTrack = null
    activeTaskId = ""
    tJob?.cancel()
    mJob?.cancel()
    job?.cancel()
    isCallOpen = false
    callState = "idle"
    isAiSpeaking = false
    micAmplitude = 0f
    speakerAmplitude = 0f
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    restoreAudioManager(audioManager)
    scope.launch(Dispatchers.IO) {
      runCatching { ws?.sendText("""{"type":"stop"}""") }
      runCatching { ws?.close() }
      runCatching { rawSock?.close() }
      runCatching { mJob?.cancelAndJoin() }
      runCatching { job?.cancelAndJoin() }
    }
  }

  private fun applySpeakerRouting(
    audioManager: AudioManager?,
    speakerOn: Boolean,
    track: AudioTrack? = audioTrack,
  ) {
    if (audioManager == null) return
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val targetType = if (speakerOn) {
          AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        } else {
          AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
        }
        val device = audioManager.availableCommunicationDevices.firstOrNull { it.type == targetType }
        if (device != null) {
          audioManager.setCommunicationDevice(device)
        } else if (!speakerOn) {
          audioManager.clearCommunicationDevice()
        }
      }
      @Suppress("DEPRECATION")
      audioManager.isSpeakerphoneOn = speakerOn
      if (track != null) {
        val outType = if (speakerOn) {
          AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        } else {
          AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
        }
        val outDevice = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
          .firstOrNull { it.type == outType }
        if (outDevice != null) {
          track.preferredDevice = outDevice
        }
      }
    }
  }

  private fun restoreAudioManager(audioManager: AudioManager?) {
    if (audioManager == null) return
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        audioManager.clearCommunicationDevice()
      }
      @Suppress("DEPRECATION")
      prevSpeakerState?.let { audioManager.isSpeakerphoneOn = it }
      prevAudioMode?.let { audioManager.mode = it }
    }
    prevAudioMode = null
    prevSpeakerState = null
  }

  private fun appendTranscript(existing: String, piece: String): String =
    appendVoiceCaption(existing, piece)

  private fun computeRms(pcm16: ByteArray, length: Int): Float {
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
    return (rms * 4.5f).coerceIn(0f, 1f)
  }
}

internal fun appendVoiceCaption(existing: String, piece: String): String {
  if (piece.isEmpty()) return existing
  if (existing.isEmpty()) return piece.trimStart()
  val prev = existing.last()
  val nextCh = piece.first()
  val needsSpace = prev in charArrayOf('.', ',', '!', '?', ':', ';') &&
    (nextCh.isLetterOrDigit() || nextCh == '"' || nextCh == '\'' || nextCh == '(')
  val next = if (needsSpace) "$existing $piece" else existing + piece
  return if (next.length > 2000) next.takeLast(2000) else next
}
