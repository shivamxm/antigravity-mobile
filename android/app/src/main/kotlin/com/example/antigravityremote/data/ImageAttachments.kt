package com.example.antigravityremote.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** Decodes, downscales to max 1600px, and encodes an image URI as JPEG base64. */
fun readCompressedImageAttachment(context: Context, uri: Uri): LocalImageAttachment? {
  return runCatching {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val origW = bounds.outWidth
    val origH = bounds.outHeight
    if (origW <= 0 || origH <= 0) return null

    var sample = 1
    val maxDim = 1600
    while (origW / sample > maxDim * 2 || origH / sample > maxDim * 2) {
      sample *= 2
    }

    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = resolver.openInputStream(uri)?.use {
      BitmapFactory.decodeStream(it, null, decodeOpts)
    } ?: return null

    val scaled = if (max(decoded.width, decoded.height) > maxDim) {
      val ratio = maxDim.toFloat() / max(decoded.width, decoded.height).toFloat()
      val dstW = (decoded.width * ratio).roundToInt().coerceAtLeast(1)
      val dstH = (decoded.height * ratio).roundToInt().coerceAtLeast(1)
      Bitmap.createScaledBitmap(decoded, dstW, dstH, true).also {
        if (it !== decoded) decoded.recycle()
      }
    } else {
      decoded
    }

    val baos = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, 85, baos)
    val thumb = Bitmap.createScaledBitmap(
      scaled,
      160.coerceAtMost(scaled.width),
      ((160f / scaled.width) * scaled.height).roundToInt().coerceIn(1, 160),
      true,
    )
    if (scaled !== thumb) scaled.recycle()

    val base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    val displayName = resolveDisplayName(context, uri)
    LocalImageAttachment(
      uriString = uri.toString(),
      mimeType = "image/jpeg",
      name = displayName,
      base64Data = base64,
      preview = thumb,
    )
  }.getOrNull()
}

private fun resolveDisplayName(context: Context, uri: Uri): String {
  runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0) {
          val n = cursor.getString(idx)
          if (!n.isNullOrBlank()) return n
        }
      }
    }
  }
  return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "photo.jpg" } ?: "photo.jpg"
}
