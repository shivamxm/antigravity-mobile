package com.example.antigravityremote.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.antigravityremote.ui.theme.AgyBorder
import com.example.antigravityremote.ui.theme.AgyMuted
import com.example.antigravityremote.ui.theme.AgySurface
import com.example.antigravityremote.ui.theme.AgyText

private val CodeChipBg = Color(0xFF21252C)
private val CodeChipFg = Color(0xFFB8C2D1)
private val FileLinkFg = Color(0xFFEAECEF)
private val WebLinkFg = Color(0xFF8AB4F8)

@Composable
fun MarkdownText(
  text: String,
  color: Color = AgyText,
  modifier: Modifier = Modifier,
) {
  val blocks = remember(text) { splitCodeBlocks(text) }
  val inlineIcons = remember { buildFileInlineContentMap() }
  SelectionContainer(modifier = modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      for (block in blocks) {
        if (block.isCode) {
          Surface(
            color = AgySurface,
            border = BorderStroke(1.dp, AgyBorder),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(12.dp)) {
              if (block.lang.isNotBlank()) {
                Text(
                  text = block.lang,
                  color = AgyMuted,
                  fontSize = 10.sp,
                  fontFamily = FontFamily.Monospace,
                  modifier = Modifier.padding(bottom = 4.dp),
                )
              }
              Text(
                text = block.content,
                color = AgyText,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.horizontalScroll(rememberScrollState()),
              )
            }
          }
        } else {
          val paragraphs = parseProseItems(block.content)
          Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            paragraphs.forEach { item ->
              when (item) {
                is ProseItem.Heading -> {
                  Text(
                    text = buildInlineAnnotated(item.text, baseColor = AgyText),
                    inlineContent = inlineIcons,
                    fontSize = 15.5.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AgyText,
                    modifier = Modifier.padding(top = 4.dp),
                  )
                }
                is ProseItem.Divider -> {
                  Text(
                    text = "──────────",
                    color = AgyBorder,
                    fontSize = 13.sp,
                  )
                }
                is ProseItem.Bullet -> {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(start = if (item.nested) 16.dp else 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                  ) {
                    Text(
                      text = if (item.nested) "◦" else "•",
                      color = AgyMuted,
                      fontSize = 14.5.sp,
                      lineHeight = 22.sp,
                    )
                    Text(
                      text = buildInlineAnnotated(item.text, baseColor = color),
                      inlineContent = inlineIcons,
                      fontSize = 14.5.sp,
                      lineHeight = 22.sp,
                      color = color,
                      modifier = Modifier.weight(1f),
                    )
                  }
                }
                is ProseItem.Paragraph -> {
                  Text(
                    text = buildInlineAnnotated(item.text, baseColor = color),
                    inlineContent = inlineIcons,
                    fontSize = 14.5.sp,
                    lineHeight = 22.sp,
                    color = color,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

private fun buildFileInlineContentMap(): Map<String, InlineTextContent> {
  return FileIconKind.entries.associate { kind ->
    "file-icon:${kind.name}" to InlineTextContent(
      Placeholder(
        width = 16.sp,
        height = 15.sp,
        placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
      ),
    ) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        FileTypeIcon(kind = kind, size = 13.dp)
      }
    }
  }
}

private sealed interface ProseItem {
  data class Heading(val text: String) : ProseItem
  data class Bullet(val text: String, val nested: Boolean) : ProseItem
  data class Paragraph(val text: String) : ProseItem
  data object Divider : ProseItem
}

private fun parseProseItems(raw: String): List<ProseItem> {
  val out = mutableListOf<ProseItem>()
  val paragraphBuf = mutableListOf<String>()

  fun flushParagraph() {
    if (paragraphBuf.isNotEmpty()) {
      out.add(ProseItem.Paragraph(paragraphBuf.joinToString("\n")))
      paragraphBuf.clear()
    }
  }

  for (rawLine in raw.lines()) {
    val line = rawLine.trimEnd()
    if (line.isBlank()) {
      flushParagraph()
      continue
    }
    val heading = Regex("^(#{1,4})\\s+(.*)$").matchEntire(line)
    val bullet = Regex("^(\\s*)[-*]\\s+(.*)$").matchEntire(line)
    when {
      heading != null -> {
        flushParagraph()
        out.add(ProseItem.Heading(heading.groupValues[2]))
      }
      bullet != null -> {
        flushParagraph()
        out.add(
          ProseItem.Bullet(
            text = bullet.groupValues[2],
            nested = bullet.groupValues[1].isNotEmpty(),
          ),
        )
      }
      line == "---" || line == "***" -> {
        flushParagraph()
        out.add(ProseItem.Divider)
      }
      else -> paragraphBuf.add(line)
    }
  }
  flushParagraph()
  return out
}

private data class TextBlock(val content: String, val isCode: Boolean, val lang: String = "")

private fun splitCodeBlocks(input: String): List<TextBlock> {
  val out = mutableListOf<TextBlock>()
  val regex = Regex("```([a-zA-Z0-9_-]*)\\r?\\n([\\s\\S]*?)```")
  var last = 0
  for (m in regex.findAll(input)) {
    if (m.range.first > last) {
      val prose = input.substring(last, m.range.first).trim()
      if (prose.isNotEmpty()) out.add(TextBlock(prose, false))
    }
    out.add(TextBlock(m.groupValues[2].trimEnd(), true, m.groupValues[1]))
    last = m.range.last + 1
  }
  if (last < input.length) {
    val tail = input.substring(last).trim()
    if (tail.isNotEmpty()) out.add(TextBlock(tail, false))
  }
  if (out.isEmpty() && input.isNotBlank()) out.add(TextBlock(input.trim(), false))
  return out
}

private fun buildInlineAnnotated(text: String, baseColor: Color): AnnotatedString {
  return buildAnnotatedString {
    withStyle(SpanStyle(color = baseColor)) {
      appendInlineTokens(text)
    }
  }
}

private fun AnnotatedString.Builder.appendCodePill(label: String) {
  withStyle(
    SpanStyle(
      fontFamily = FontFamily.Monospace,
      background = CodeChipBg,
      color = CodeChipFg,
      fontSize = 12.5.sp,
      fontWeight = FontWeight.Normal,
    ),
  ) {
    append(" ")
    append(label)
    append(" ")
  }
}

private fun AnnotatedString.Builder.appendFileReference(
  label: String,
  iconKind: FileIconKind?,
) {
  withStyle(
    SpanStyle(
      color = FileLinkFg,
      fontWeight = FontWeight.Medium,
    ),
  ) {
    if (iconKind != null) {
      appendInlineContent("file-icon:${iconKind.name}", "\u00A0")
      append("\u00A0")
    }
    append(label)
  }
}

private fun AnnotatedString.Builder.appendInlineTokens(
  line: String,
  inBold: Boolean = false,
) {
  val tokenRegex = if (inBold) {
    Regex("(``[^\\n]*?``|\\[[^\\]]+]\\([^)]+\\)|`[^`]+`)")
  } else {
    Regex("(``[^\\n]*?``|\\[[^\\]]+]\\([^)]+\\)|\\*\\*[^*]+\\*\\*|\\*[^*\\n]+\\*|`[^`]+`)")
  }
  var pos = 0
  for (m in tokenRegex.findAll(line)) {
    if (m.range.first > pos) {
      append(line.substring(pos, m.range.first))
    }
    val tok = m.value
    if (tok.startsWith("[")) {
      val linkMatch = Regex("^\\[([^\\]]+)]\\(([^)]+)\\)$").matchEntire(tok)
      if (linkMatch != null) {
        val label = linkMatch.groupValues[1]
        val target = linkMatch.groupValues[2]
        val isLocalFile = target.startsWith("file://", ignoreCase = true)
        val kind = if (isLocalFile) {
          detectFileIconKind(label) ?: detectFileIconKind(target)
        } else {
          detectFileIconKind(label)
        }
        if (isLocalFile || kind != null) {
          appendFileReference(label = label, iconKind = kind)
        } else {
          withStyle(SpanStyle(color = WebLinkFg)) {
            append(label)
          }
        }
      } else {
        append(tok)
      }
    } else if (!inBold && tok.startsWith("**") && tok.endsWith("**")) {
      withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = AgyText)) {
        appendInlineTokens(tok.removeSurrounding("**"), inBold = true)
      }
    } else if (!inBold && tok.startsWith("*") && tok.endsWith("*")) {
      withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
        append(tok.removeSurrounding("*"))
      }
    } else if (tok.startsWith("``") && tok.endsWith("``")) {
      appendCodePill(tok.removeSurrounding("``").trim())
    } else if (tok.startsWith("`") && tok.endsWith("`")) {
      appendCodePill(tok.removeSurrounding("`"))
    }
    pos = m.range.last + 1
  }
  if (pos < line.length) {
    append(line.substring(pos))
  }
}
