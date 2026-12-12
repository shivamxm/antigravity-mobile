package com.example.antigravityremote.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class FileIconKind {
  KOTLIN,
  JS,
  JS_TEST,
  TS,
  TSX,
  JSON,
  MARKDOWN,
  IMAGE,
  PYTHON,
  XML,
  SHELL,
  YAML,
  SQL,
  GRADLE,
  TEXT,
}

/**
 * Extracts the bare filename from a target like `TaskDetailScreen.kt #L215-250`
 * or `src/transcript.js` and returns its matching [FileIconKind], or null if not a known file.
 */
fun detectFileIconKind(rawTarget: String): FileIconKind? {
  val firstPart = rawTarget.trim()
    .substringBefore(" #L")
    .substringBefore('#')
    .trim()
  if (firstPart.isEmpty() || firstPart.contains(' ')) return null
  val name = firstPart
    .substringAfterLast('/')
    .substringAfterLast('\\')
    .lowercase()
  if (name.isEmpty() || name.startsWith('.')) return null

  return when {
    name.endsWith(".test.js") || name.endsWith(".spec.js") ||
      name.endsWith(".test.mjs") || name.endsWith(".test.cjs") -> FileIconKind.JS_TEST
    name.endsWith(".js") || name.endsWith(".mjs") || name.endsWith(".cjs") -> FileIconKind.JS
    name.endsWith(".tsx") || name.endsWith(".jsx") -> FileIconKind.TSX
    name.endsWith(".ts") -> FileIconKind.TS
    name == "gradlew" || name == "gradlew.bat" || name.endsWith(".gradle") ||
      name.endsWith(".gradle.kts") -> FileIconKind.GRADLE
    name.endsWith(".kt") || name.endsWith(".kts") -> FileIconKind.KOTLIN
    name.endsWith(".json") || name.endsWith(".jsonl") -> FileIconKind.JSON
    name.endsWith(".md") || name.endsWith(".markdown") -> FileIconKind.MARKDOWN
    name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg") ||
      name.endsWith(".webp") || name.endsWith(".gif") || name.endsWith(".svg") -> FileIconKind.IMAGE
    name.endsWith(".py") -> FileIconKind.PYTHON
    name.endsWith(".xml") || name.endsWith(".html") || name.endsWith(".htm") -> FileIconKind.XML
    name.endsWith(".sh") || name.endsWith(".ps1") || name.endsWith(".bat") ||
      name.endsWith(".cmd") -> FileIconKind.SHELL
    name.endsWith(".yml") || name.endsWith(".yaml") -> FileIconKind.YAML
    name.endsWith(".db") || name.endsWith(".sqlite") || name.endsWith(".sql") -> FileIconKind.SQL
    name.endsWith(".txt") || name.endsWith(".log") -> FileIconKind.TEXT
    else -> null
  }
}

@Composable
fun FileTypeIcon(
  kind: FileIconKind,
  modifier: Modifier = Modifier,
  size: Dp = 15.dp,
) {
  when (kind) {
    FileIconKind.KOTLIN -> KotlinIcon(modifier.size(size))
    FileIconKind.JS -> BadgeLetters("JS", Color(0xFFF0C419), modifier, size)
    FileIconKind.JS_TEST -> BadgeLetters("JS", Color(0xFFE06C28), modifier, size)
    FileIconKind.TS -> BadgeLetters("TS", Color(0xFF3178C6), modifier, size)
    FileIconKind.TSX -> BadgeLetters("TSX", Color(0xFF38BDF8), modifier, size)
    FileIconKind.PYTHON -> BadgeLetters("PY", Color(0xFF4B8BBE), modifier, size)
    FileIconKind.JSON -> BadgeLetters("{ }", Color(0xFFF5C451), modifier, size)
    FileIconKind.XML -> BadgeLetters("<>", Color(0xFFE37933), modifier, size)
    FileIconKind.SHELL -> BadgeLetters(">_", Color(0xFF6CC644), modifier, size)
    FileIconKind.YAML -> BadgeLetters("Y", Color(0xFFE06C75), modifier, size)
    FileIconKind.GRADLE -> GradleIcon(modifier.size(size))
    FileIconKind.IMAGE -> ImageFrameIcon(modifier.size(size))
    FileIconKind.MARKDOWN -> MarkdownIcon(modifier.size(size))
    FileIconKind.SQL -> DatabaseIcon(modifier.size(size))
    FileIconKind.TEXT -> TextDocIcon(modifier.size(size))
  }
}

@Composable
private fun BadgeLetters(
  letters: String,
  color: Color,
  modifier: Modifier,
  size: Dp,
) {
  Box(
    modifier = modifier.size(width = size + 2.dp, height = size),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = letters,
      color = color,
      fontSize = if (letters.length >= 3) 7.5.sp else 9.5.sp,
      lineHeight = 10.sp,
      fontWeight = FontWeight.ExtraBold,
      fontFamily = FontFamily.SansSerif,
      maxLines = 1,
      softWrap = false,
    )
  }
}

@Composable
private fun KotlinIcon(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val path = Path().apply {
      moveTo(w * 0.14f, h * 0.14f)
      lineTo(w * 0.86f, h * 0.14f)
      lineTo(w * 0.50f, h * 0.50f)
      lineTo(w * 0.86f, h * 0.86f)
      lineTo(w * 0.14f, h * 0.86f)
      close()
    }
    drawPath(
      path = path,
      brush = Brush.linearGradient(
        colors = listOf(Color(0xFF9E6BFF), Color(0xFFE040FB)),
        start = Offset(0f, h),
        end = Offset(w, 0f),
      ),
      style = Stroke(width = w * 0.14f, join = StrokeJoin.Round),
    )
  }
}

@Composable
private fun GradleIcon(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    drawCircle(
      color = Color(0xFF1EC9A8),
      radius = w * 0.36f,
      style = Stroke(width = w * 0.14f),
    )
    drawCircle(
      color = Color(0xFF1EC9A8),
      radius = w * 0.12f,
    )
  }
}

@Composable
private fun ImageFrameIcon(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    drawRoundRect(
      color = Color(0xFF4D8AF0),
      topLeft = Offset(w * 0.10f, h * 0.14f),
      size = Size(w * 0.80f, h * 0.72f),
      cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
    )
    drawCircle(
      color = Color(0xFFDCEBFF),
      radius = w * 0.08f,
      center = Offset(w * 0.33f, h * 0.36f),
    )
    val mountain = Path().apply {
      moveTo(w * 0.18f, h * 0.76f)
      lineTo(w * 0.42f, h * 0.48f)
      lineTo(w * 0.58f, h * 0.65f)
      lineTo(w * 0.70f, h * 0.52f)
      lineTo(w * 0.84f, h * 0.76f)
      close()
    }
    drawPath(mountain, color = Color(0xFFEAF2FF))
  }
}

@Composable
private fun MarkdownIcon(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    drawRoundRect(
      color = Color(0xFF519ABA),
      topLeft = Offset(w * 0.08f, h * 0.20f),
      size = Size(w * 0.84f, h * 0.60f),
      cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
      style = Stroke(width = w * 0.11f),
    )
    val mPath = Path().apply {
      moveTo(w * 0.24f, h * 0.64f)
      lineTo(w * 0.24f, h * 0.36f)
      lineTo(w * 0.40f, h * 0.52f)
      lineTo(w * 0.56f, h * 0.36f)
      lineTo(w * 0.56f, h * 0.64f)
    }
    drawPath(
      mPath,
      color = Color(0xFF519ABA),
      style = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    drawLine(
      color = Color(0xFF519ABA),
      start = Offset(w * 0.72f, h * 0.36f),
      end = Offset(w * 0.72f, h * 0.64f),
      strokeWidth = w * 0.10f,
      cap = StrokeCap.Round,
    )
  }
}

@Composable
private fun DatabaseIcon(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = w * 0.10f)
    drawOval(
      color = Color(0xFFE38C00),
      topLeft = Offset(w * 0.18f, h * 0.14f),
      size = Size(w * 0.64f, h * 0.24f),
      style = stroke,
    )
    drawLine(
      color = Color(0xFFE38C00),
      start = Offset(w * 0.18f, h * 0.26f),
      end = Offset(w * 0.18f, h * 0.76f),
      strokeWidth = w * 0.10f,
    )
    drawLine(
      color = Color(0xFFE38C00),
      start = Offset(w * 0.82f, h * 0.26f),
      end = Offset(w * 0.82f, h * 0.76f),
      strokeWidth = w * 0.10f,
    )
    drawOval(
      color = Color(0xFFE38C00),
      topLeft = Offset(w * 0.18f, h * 0.64f),
      size = Size(w * 0.64f, h * 0.22f),
      style = stroke,
    )
  }
}

@Composable
private fun TextDocIcon(modifier: Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    drawRoundRect(
      color = Color(0xFF8B949E),
      topLeft = Offset(w * 0.18f, h * 0.12f),
      size = Size(w * 0.64f, h * 0.76f),
      cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
      style = Stroke(width = w * 0.09f),
    )
    drawLine(
      color = Color(0xFF8B949E),
      start = Offset(w * 0.32f, h * 0.38f),
      end = Offset(w * 0.68f, h * 0.38f),
      strokeWidth = w * 0.09f,
      cap = StrokeCap.Round,
    )
    drawLine(
      color = Color(0xFF8B949E),
      start = Offset(w * 0.32f, h * 0.56f),
      end = Offset(w * 0.62f, h * 0.56f),
      strokeWidth = w * 0.09f,
      cap = StrokeCap.Round,
    )
  }
}
