package com.example.antigravityremote.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.File
import kotlin.math.roundToInt

data class ComposerDraft(
  val text: String = "",
  val attachments: List<LocalImageAttachment> = emptyList(),
)

private fun escapeField(value: String): String = buildString(value.length) {
  for (ch in value) {
    when (ch) {
      '\\' -> append("\\\\")
      '\n' -> append("\\n")
      '\r' -> append("\\r")
      '\t' -> append("\\t")
      else -> append(ch)
    }
  }
}

private fun unescapeField(value: String): String = buildString(value.length) {
  var i = 0
  while (i < value.length) {
    val ch = value[i]
    if (ch == '\\' && i + 1 < value.length) {
      when (value[i + 1]) {
        '\\' -> { append('\\'); i += 2; continue }
        'n' -> { append('\n'); i += 2; continue }
        'r' -> { append('\r'); i += 2; continue }
        't' -> { append('\t'); i += 2; continue }
      }
    }
    append(ch)
    i++
  }
}

internal fun serializeDraftJson(text: String, attachments: List<LocalImageAttachment>): String =
  buildString {
    append("v1\n")
    append("text:").append(escapeField(text)).append('\n')
    for (item in attachments) {
      append("att:")
      append(escapeField(item.uriString)).append('\t')
      append(escapeField(item.mimeType)).append('\t')
      append(escapeField(item.name)).append('\t')
      append(item.base64Data.trim()).append('\n')
    }
  }

internal fun deserializeDraftJson(
  raw: String,
  decodePreview: (String) -> Bitmap? = ::decodeThumbnailFromBase64,
): ComposerDraft {
  if (raw.isBlank()) return ComposerDraft()
  val lines = raw.lineSequence().toList()
  if (lines.firstOrNull() != "v1") return ComposerDraft()
  var text = ""
  val attachments = mutableListOf<LocalImageAttachment>()
  for (line in lines.drop(1)) {
    when {
      line.startsWith("text:") -> text = unescapeField(line.removePrefix("text:"))
      line.startsWith("att:") -> {
        val parts = line.removePrefix("att:").split('\t')
        if (parts.size >= 4 && parts[3].isNotBlank()) {
          val base64 = parts[3]
          attachments.add(
            LocalImageAttachment(
              uriString = unescapeField(parts[0]),
              mimeType = unescapeField(parts[1]).ifBlank { "image/jpeg" },
              name = unescapeField(parts[2]).ifBlank { "photo.jpg" },
              base64Data = base64,
              preview = decodePreview(base64),
            ),
          )
        }
      }
    }
  }
  return ComposerDraft(text = text, attachments = attachments)
}

private fun decodeThumbnailFromBase64(base64Data: String): Bitmap? {
  return runCatching {
    val bytes = Base64.decode(base64Data, Base64.DEFAULT)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 320 || bounds.outHeight / sample > 320) {
      sample *= 2
    }
    val decoded = BitmapFactory.decodeByteArray(
      bytes,
      0,
      bytes.size,
      BitmapFactory.Options().apply { inSampleSize = sample },
    ) ?: return null
    if (decoded.width <= 160) return decoded
    val h = ((160f / decoded.width) * decoded.height).roundToInt().coerceIn(1, 160)
    Bitmap.createScaledBitmap(decoded, 160, h, true).also {
      if (it !== decoded) decoded.recycle()
    }
  }.getOrNull()
}

class DraftStore(context: Context) {
  private val dir = File(context.filesDir, "drafts")

  private fun fileFor(key: String): File {
    val safe = key.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    return File(dir, "$safe.draft")
  }

  fun load(key: String): ComposerDraft {
    val file = fileFor(key)
    if (!file.exists()) return ComposerDraft()
    val raw = runCatching { file.readText() }.getOrNull() ?: return ComposerDraft()
    return deserializeDraftJson(raw)
  }

  fun save(key: String, text: String, attachments: List<LocalImageAttachment>) {
    val file = fileFor(key)
    if (text.isEmpty() && attachments.isEmpty()) {
      runCatching { file.delete() }
      return
    }
    runCatching {
      dir.mkdirs()
      file.writeText(serializeDraftJson(text, attachments))
    }
  }

  fun clear(key: String) {
    runCatching { fileFor(key).delete() }
  }
}

class TaskCacheStore(context: Context, private val maxEntries: Int = 15) {
  private val dir = File(context.filesDir, "task_cache")

  private fun fileFor(id: String): File {
    val safe = id.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    return File(dir, "$safe.json")
  }

  fun loadRaw(id: String): String? {
    if (id.isBlank()) return null
    val file = fileFor(id)
    if (!file.exists()) return null
    return runCatching { file.readText() }.getOrNull()
  }

  fun saveRaw(id: String, rawJson: String) {
    if (id.isBlank() || rawJson.isBlank()) return
    runCatching {
      dir.mkdirs()
      val file = fileFor(id)
      file.writeText(rawJson)
      val files = dir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
      if (files.size > maxEntries) {
        files.drop(maxEntries).forEach { runCatching { it.delete() } }
      }
    }
  }
}
