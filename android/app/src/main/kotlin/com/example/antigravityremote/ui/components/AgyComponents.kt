package com.example.antigravityremote.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import com.example.antigravityremote.R
import com.example.antigravityremote.data.ArtifactSummary
import com.example.antigravityremote.data.ContextCatalog
import com.example.antigravityremote.data.ContextEntry
import com.example.antigravityremote.data.LocalImageAttachment
import com.example.antigravityremote.data.ModelGroup
import com.example.antigravityremote.data.ModelOption
import com.example.antigravityremote.data.ModelVariant
import com.example.antigravityremote.data.ModelsCatalog
import com.example.antigravityremote.data.PermissionPreset
import com.example.antigravityremote.data.QuotaBucket
import com.example.antigravityremote.data.SlashAction
import com.example.antigravityremote.data.VoiceRecorderController
import com.example.antigravityremote.ui.theme.AgyBg
import com.example.antigravityremote.ui.theme.AgyBlue
import com.example.antigravityremote.ui.theme.AgyBorder
import com.example.antigravityremote.ui.theme.AgyGreen
import com.example.antigravityremote.ui.theme.AgyMuted
import com.example.antigravityremote.ui.theme.AgySurface
import com.example.antigravityremote.ui.theme.AgySurfaceAlt
import com.example.antigravityremote.ui.theme.AgyText
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@Composable
fun AntigravityTriangleLogo(
  size: Dp = 18.dp,
  color: Color = AgyText,
  modifier: Modifier = Modifier,
) {
  Image(
    painter = painterResource(id = R.drawable.ic_antigravity_logo),
    contentDescription = "Antigravity",
    modifier = modifier.size(size),
    colorFilter = ColorFilter.tint(color),
  )
}

fun formatRelativeTime(raw: String, suffixAgo: Boolean = false): String {
  if (raw.isBlank()) return ""
  val cleaned = raw.trim()
    .replace(" ", "T")
    .replace(Regex("\\.\\d+"), "")
    .replace("+00:00", "Z")
  val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ssXXX")
  var millis: Long? = null
  for (p in patterns) {
    try {
      val sdf = SimpleDateFormat(p, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
      millis = sdf.parse(cleaned)?.time
      if (millis != null) break
    } catch (_: Exception) {}
  }
  val ts = millis ?: return ""
  val diffSec = ((System.currentTimeMillis() - ts) / 1000L).coerceAtLeast(0L)
  val base = when {
    diffSec < 60 -> "now"
    diffSec < 3600 -> "${diffSec / 60}m"
    diffSec < 86400 -> "${diffSec / 3600}h"
    else -> "${diffSec / 86400}d"
  }
  return if (suffixAgo && base != "now") "$base ago" else base
}

internal fun parseUtcIsoMillis(raw: String): Long? {
  val cleaned = raw.trim()
  if (cleaned.isEmpty()) return null
  val patterns = listOf(
    "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
    "yyyy-MM-dd'T'HH:mm:ss'Z'",
  )
  val normalized = cleaned.replace(Regex("""(\.\d{3})\d+Z$"""), "$1Z")
  for (p in patterns) {
    try {
      val sdf = SimpleDateFormat(p, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
      return sdf.parse(normalized)?.time
    } catch (_: Exception) {}
  }
  return null
}

internal fun formatResetCountdown(
  resetTimeIso: String,
  nowMillis: Long = System.currentTimeMillis(),
): String {
  val target = parseUtcIsoMillis(resetTimeIso) ?: return ""
  val diffMinutes = ((target - nowMillis) / 60_000L)
  if (diffMinutes <= 0L) return "Resets soon"
  val days = diffMinutes / (60L * 24L)
  val hours = (diffMinutes % (60L * 24L)) / 60L
  val mins = diffMinutes % 60L
  return when {
    days > 0L -> "Resets in ${days}d ${hours}h"
    hours > 0L -> "Resets in ${hours}h ${mins}m"
    else -> "Resets in ${mins}m"
  }
}

@Composable
private fun QuotaGaugeIcon(color: Color = AgyMuted, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier.size(15.dp)) {
    val stroke = Stroke(width = size.width * 0.11f, cap = StrokeCap.Round)
    drawArc(
      color = color,
      startAngle = 150f,
      sweepAngle = 240f,
      useCenter = false,
      style = stroke,
    )
    drawLine(
      color = color,
      start = Offset(size.width * 0.50f, size.height * 0.56f),
      end = Offset(size.width * 0.72f, size.height * 0.34f),
      strokeWidth = size.width * 0.12f,
      cap = StrokeCap.Round,
    )
  }
}

@Composable
private fun QuotaProgressRing(
  remainingFraction: Double,
  modifier: Modifier = Modifier,
) {
  val clamped = remainingFraction.toFloat().coerceIn(0f, 1f)
  val sweep = clamped * 360f
  val ringColor = if (clamped < 0.15f) Color(0xFFF59E0B) else AgyGreen
  Canvas(modifier = modifier.size(16.dp)) {
    val stroke = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
    drawCircle(
      color = Color(0xFF2D323C),
      style = stroke,
    )
    drawArc(
      color = ringColor,
      startAngle = -90f,
      sweepAngle = sweep,
      useCenter = false,
      style = stroke,
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AntigravityComposer(
  text: String,
  onTextChange: (String) -> Unit,
  selectedModel: String,
  onModelChange: (String) -> Unit,
  onPlusClick: () -> Unit,
  onSend: () -> Unit,
  enabled: Boolean,
  models: List<ModelOption> = emptyList(),
  modelsCatalog: ModelsCatalog = ModelsCatalog(),
  contextCatalog: ContextCatalog = ContextCatalog(),
  artifacts: List<ArtifactSummary> = emptyList(),
  selectedWorkspace: String = "",
  onWorkspaceChange: ((String) -> Unit)? = null,
  onCreateProject: ((String) -> Unit)? = null,
  selectedPermissionMode: String = PermissionPreset.TURBO.id,
  onPermissionModeChange: ((String) -> Unit)? = null,
  isRunning: Boolean = false,
  onAbort: () -> Unit = {},
  openModelSheetNonce: Int = 0,
  cursorToEndNonce: Int = 0,
  attachments: List<LocalImageAttachment> = emptyList(),
  onRemoveAttachment: (Int) -> Unit = {},
  voiceServerUrl: String = "",
  voiceToken: String = "",
  voiceCascadeId: String = "",
  onVoiceError: ((String) -> Unit)? = null,
  placeholder: String = "Ask anything, @ to mention, / for actions",
  modifier: Modifier = Modifier,
) {
  var selection by remember { mutableStateOf(TextRange(text.length)) }
  val context = LocalContext.current
  val voiceScope = rememberCoroutineScope()
  val voiceRecorder = remember(voiceScope) { VoiceRecorderController(voiceScope) }
  val latestOnTextChange by rememberUpdatedState(onTextChange)
  val latestText by rememberUpdatedState(text)
  val latestVoiceErr by rememberUpdatedState(onVoiceError)

  fun startVoiceRecording() {
    voiceRecorder.start(
      baseUrl = voiceServerUrl,
      token = voiceToken,
      cascadeId = "",
      existingText = latestText,
      onTextUpdate = { updated ->
        latestOnTextChange(updated)
        selection = TextRange(updated.length)
      },
      onError = { msg ->
        if (latestVoiceErr != null) {
          latestVoiceErr?.invoke(msg)
        } else {
          Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
      },
    )
  }

  val micPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      startVoiceRecording()
    } else {
      val msg = "Microphone permission is required for voice input"
      if (latestVoiceErr != null) latestVoiceErr?.invoke(msg)
      else Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }
  }

  DisposableEffect(voiceRecorder) {
    onDispose {
      if (voiceRecorder.isRecording) {
        voiceRecorder.cancel()
      }
    }
  }

  var showModelSheet by remember { mutableStateOf(false) }
  androidx.compose.runtime.LaunchedEffect(openModelSheetNonce) {
    if (openModelSheetNonce > 0) showModelSheet = true
  }
  var showWorkspaceSheet by remember { mutableStateOf(false) }
  var showPermissionSheet by remember { mutableStateOf(false) }
  val focusManager = LocalFocusManager.current
  androidx.compose.runtime.LaunchedEffect(cursorToEndNonce) {
    if (cursorToEndNonce > 0) {
      focusManager.clearFocus()
      selection = TextRange(text.length)
    }
  }
  var dismissedTriggerKey by remember { mutableStateOf<String?>(null) }

  val clampedSelection = TextRange(
    selection.start.coerceIn(0, text.length),
    selection.end.coerceIn(0, text.length),
  )
  val tfv = TextFieldValue(text = text, selection = clampedSelection)
  val activeTrigger = remember(text, clampedSelection.end) {
    parseComposerTrigger(text, clampedSelection.end)
  }
  val triggerKey = activeTrigger?.let { "${it.kind}:${it.startIndex}" }
  if (triggerKey == null && dismissedTriggerKey != null) {
    dismissedTriggerKey = null
  }
  val triggerToShow = if (triggerKey != dismissedTriggerKey) activeTrigger else null
  var composerHeightPx by remember { mutableIntStateOf(0) }
  val density = LocalDensity.current

  val effectiveGroups: List<ModelGroup> = remember(modelsCatalog, models) {
    if (modelsCatalog.groups.isNotEmpty()) {
      modelsCatalog.groups
    } else {
      models.map { m ->
        ModelGroup(
          id = m.id,
          displayName = m.label,
          disabled = m.disabled,
          tagTitle = m.tagTitle,
          variants = listOf(
            ModelVariant(
              id = m.id,
              model = m.model,
              label = m.label,
              disabled = m.disabled,
              tagTitle = m.tagTitle,
              isDefault = m.isDefault,
            ),
          ),
        )
      }
    }
  }

  val activePair: Pair<ModelGroup, ModelVariant>? = remember(effectiveGroups, selectedModel) {
    val allPairs = effectiveGroups.flatMap { g -> g.variants.map { v -> g to v } }
    if (selectedModel.isBlank()) {
      allPairs.firstOrNull { !it.second.disabled && it.second.isDefault }
        ?: allPairs.firstOrNull { !it.second.disabled }
    } else {
      allPairs.firstOrNull { (_, v) -> v.id == selectedModel || v.model == selectedModel }
        ?: allPairs.firstOrNull { !it.second.disabled && it.second.isDefault }
    }
  }

  val activeGroup = activePair?.first
  val activeVariant = activePair?.second
  val modelLabel = when {
    activeGroup != null && activeVariant != null ->
      if (activeVariant.thinkingDisplayName.isNotBlank()) {
        "${activeGroup.displayName} ${activeVariant.thinkingDisplayName}"
      } else {
        activeGroup.displayName
      }
    selectedModel.isNotBlank() -> selectedModel
    else -> "Default model"
  }

  Box(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 12.dp, vertical = 8.dp),
  ) {
    if (triggerToShow != null) {
      val gapPx = with(density) { 8.dp.roundToPx() }
      Popup(
        alignment = Alignment.BottomCenter,
        offset = IntOffset(0, -(composerHeightPx + gapPx)),
        onDismissRequest = { dismissedTriggerKey = triggerKey },
        properties = PopupProperties(focusable = false),
      ) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
          InlineComposerPopup(
            trigger = triggerToShow,
            contextCatalog = contextCatalog,
            artifacts = artifacts,
            onSelectToken = { token ->
              val next = applyComposerTrigger(text, triggerToShow, token)
              val nextCursor = triggerToShow.startIndex + token.length + 1
              selection = TextRange(nextCursor.coerceIn(0, next.length))
              dismissedTriggerKey = null
              onTextChange(next)
            },
            onDismiss = { dismissedTriggerKey = triggerKey },
          )
        }
      }
    }

    val projectHeaderEnabled = onWorkspaceChange != null
    val composerBody: @Composable () -> Unit = {
      Surface(
        color = AgySurface,
        border = BorderStroke(1.dp, AgyBorder),
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
          .fillMaxWidth()
          .onSizeChanged { composerHeightPx = it.height },
      ) {
    Column(modifier = Modifier.padding(top = 4.dp, bottom = 10.dp, start = 8.dp, end = 10.dp)) {
      if (attachments.isNotEmpty()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          attachments.forEachIndexed { idx, img ->
            Box(
              modifier = Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AgySurfaceAlt),
            ) {
              if (img.preview != null) {
                Image(
                  bitmap = img.preview.asImageBitmap(),
                  contentDescription = img.name,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize(),
                )
              } else {
                Text(
                  text = "🖼",
                  color = AgyMuted,
                  fontSize = 18.sp,
                  modifier = Modifier.align(Alignment.Center),
                )
              }
              Box(
                modifier = Modifier
                  .align(Alignment.TopEnd)
                  .padding(3.dp)
                  .size(18.dp)
                  .clip(CircleShape)
                  .background(Color.Black.copy(alpha = 0.72f))
                  .clickable { onRemoveAttachment(idx) },
                contentAlignment = Alignment.Center,
              ) {
                Text("✕", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }

      TextField(
        value = tfv,
        onValueChange = { updated ->
          selection = updated.selection
          if (updated.text != text) {
            onTextChange(updated.text)
          }
        },
        placeholder = { Text(placeholder, color = AgyMuted, fontSize = 14.sp) },
        maxLines = 5,
        colors = TextFieldDefaults.colors(
          focusedContainerColor = Color.Transparent,
          unfocusedContainerColor = Color.Transparent,
          focusedIndicatorColor = Color.Transparent,
          unfocusedIndicatorColor = Color.Transparent,
          focusedTextColor = AgyText,
          unfocusedTextColor = AgyText,
        ),
        modifier = Modifier.fillMaxWidth(),
      )

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          modifier = Modifier.weight(1f).padding(end = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "+",
            color = AgyMuted,
            fontSize = 22.sp,
            modifier = Modifier
              .clickable(onClick = onPlusClick)
              .padding(horizontal = 4.dp),
          )
          Text(
            text = "$modelLabel ▾",
            color = AgyMuted,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
              .weight(1f, fill = false)
              .clip(RoundedCornerShape(8.dp))
              .clickable { showModelSheet = true }
              .padding(vertical = 4.dp, horizontal = 6.dp),
          )
        }

        val activePreset = PermissionPreset.fromId(selectedPermissionMode)
        val hasContent = text.isNotBlank() || attachments.isNotEmpty()
        val showAbort = isRunning && !hasContent
        val canSend = enabled && hasContent
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (onPermissionModeChange != null) {
            Surface(
              color = Color(0xFF1F242D),
              border = BorderStroke(1.dp, Color(0xFF2E3542)),
              shape = RoundedCornerShape(999.dp),
              onClick = { showPermissionSheet = true },
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                PermissionVectorIcon(
                  preset = activePreset,
                  color = AgyText.copy(alpha = 0.9f),
                  modifier = Modifier.size(13.dp),
                )
                Text(
                  text = "${activePreset.label} ▾",
                  color = AgyText.copy(alpha = 0.9f),
                  fontSize = 11.5.sp,
                  fontWeight = FontWeight.Medium,
                  maxLines = 1,
                )
              }
            }
          }
          val canMic = enabled && voiceServerUrl.isNotBlank() && !voiceRecorder.isFinalizing
          if (voiceRecorder.isRecording) {
            val mins = voiceRecorder.elapsedSeconds / 60
            val secs = voiceRecorder.elapsedSeconds % 60
            val dotScale = 0.72f + (voiceRecorder.amplitude * 0.28f)
            Surface(
              color = Color(0xFF31181B),
              border = BorderStroke(1.dp, Color(0xFF7D2E35)),
              shape = RoundedCornerShape(999.dp),
              modifier = Modifier.height(34.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(start = 10.dp, end = 6.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size((9f * dotScale).dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF87171)),
                )
                Text(
                  text = "%d:%02d".format(mins, secs),
                  color = AgyText,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Medium,
                )
                Text(
                  text = "✕",
                  color = AgyMuted,
                  fontSize = 12.sp,
                  modifier = Modifier
                    .clip(CircleShape)
                    .clickable { voiceRecorder.cancel() }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                )
                Surface(
                  onClick = { voiceRecorder.stopAndTranscribe() },
                  shape = CircleShape,
                  color = Color(0xFFF87171),
                  modifier = Modifier.size(24.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Box(
                      modifier = Modifier
                        .size(9.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White),
                    )
                  }
                }
              }
            }
          } else if (voiceRecorder.isFinalizing) {
            Surface(
              shape = CircleShape,
              color = AgySurfaceAlt,
              modifier = Modifier.size(34.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                  color = AgyText,
                  strokeWidth = 2.dp,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          } else if (voiceServerUrl.isNotBlank()) {
            Surface(
              onClick = {
                if (!canMic) return@Surface
                val hasPerm = ContextCompat.checkSelfPermission(
                  context,
                  Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                if (hasPerm) {
                  startVoiceRecording()
                } else {
                  micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
              },
              enabled = canMic,
              shape = CircleShape,
              color = Color.Transparent,
              modifier = Modifier.size(34.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                MicVectorIcon(
                  color = if (canMic) AgyMuted else AgyMuted.copy(alpha = 0.45f),
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }

          if (showAbort) {
            Surface(
              onClick = { if (enabled) onAbort() },
              enabled = enabled,
              shape = CircleShape,
              color = Color(0xFF4A1818),
              border = BorderStroke(1.dp, Color(0xFF8A2B2B)),
              modifier = Modifier.size(34.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Box(
                  modifier = Modifier
                    .size(12.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xFFF87171)),
                )
              }
            }
          } else {
            Surface(
              onClick = {
                if (canSend) {
                  if (voiceRecorder.isRecording) voiceRecorder.stopAndTranscribe()
                  onSend()
                }
              },
              enabled = canSend,
              shape = CircleShape,
              color = if (canSend) Color.White else AgySurfaceAlt,
              modifier = Modifier.size(34.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Text(
                  text = "↑",
                  color = if (canSend) Color.Black else AgyMuted,
                  fontSize = 18.sp,
                  fontWeight = FontWeight.Bold,
                )
              }
            }
          }
        }
      }
    }
  }
    }
    if (projectHeaderEnabled) {
      val wsLabel = selectedWorkspace.trim().substringAfterLast('/').substringAfterLast('\\').ifBlank { "No Project" }
      Surface(
        color = Color(0xFF101318),
        border = BorderStroke(1.dp, AgyBorder),
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { showWorkspaceSheet = true }
              .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "$wsLabel  ⌄",
              color = if (selectedWorkspace.isNotBlank()) AgyText else AgyMuted,
              fontSize = 13.sp,
              fontWeight = FontWeight.Medium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          composerBody()
        }
      }
    } else {
      composerBody()
    }
  }

  if (showModelSheet) {
    ModelAndUsageSheet(
      groups = effectiveGroups,
      activeGroup = activeGroup,
      selectedModel = selectedModel,
      usageGroups = modelsCatalog.usageGroups,
      onSelectModel = { modelId ->
        onModelChange(modelId)
        showModelSheet = false
      },
      onDismiss = { showModelSheet = false },
    )
  }

  if (showWorkspaceSheet && onWorkspaceChange != null) {
    WorkspacePickerSheet(
      folders = contextCatalog.folders,
      selectedWorkspace = selectedWorkspace,
      onSelect = { path ->
        onWorkspaceChange(path)
        showWorkspaceSheet = false
      },
      onCreateProject = if (onCreateProject != null) {
        { name ->
          onCreateProject(name)
          showWorkspaceSheet = false
        }
      } else {
        null
      },
      onDismiss = { showWorkspaceSheet = false },
    )
  }

  if (showPermissionSheet && onPermissionModeChange != null) {
    PermissionModeSheet(
      selectedId = selectedPermissionMode,
      onSelect = { id ->
        onPermissionModeChange(id)
        showPermissionSheet = false
      },
      onDismiss = { showPermissionSheet = false },
    )
  }
}

@Composable
private fun MicVectorIcon(
  color: Color,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier.size(18.dp)) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawRoundRect(
      color = color,
      topLeft = Offset(w * 0.35f, h * 0.12f),
      size = Size(w * 0.30f, h * 0.46f),
      cornerRadius = CornerRadius(w * 0.15f, w * 0.15f),
      style = stroke,
    )
    val arc = Path().apply {
      moveTo(w * 0.22f, h * 0.45f)
      cubicTo(w * 0.22f, h * 0.74f, w * 0.78f, h * 0.74f, w * 0.78f, h * 0.45f)
    }
    drawPath(arc, color = color, style = stroke)
    drawLine(
      color = color,
      start = Offset(w * 0.50f, h * 0.68f),
      end = Offset(w * 0.50f, h * 0.87f),
      strokeWidth = stroke.width,
      cap = StrokeCap.Round,
    )
    drawLine(
      color = color,
      start = Offset(w * 0.36f, h * 0.87f),
      end = Offset(w * 0.64f, h * 0.87f),
      strokeWidth = stroke.width,
      cap = StrokeCap.Round,
    )
  }
}

@Composable
private fun PermissionVectorIcon(
  preset: PermissionPreset,
  color: Color,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier.size(17.dp)) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (preset) {
      PermissionPreset.REQUEST_REVIEW -> {
        val eye = Path().apply {
          moveTo(w * 0.12f, h * 0.50f)
          quadraticTo(w * 0.50f, h * 0.16f, w * 0.88f, h * 0.50f)
          quadraticTo(w * 0.50f, h * 0.84f, w * 0.12f, h * 0.50f)
          close()
        }
        drawPath(eye, color = color, style = stroke)
        drawCircle(color = color, radius = w * 0.12f, center = Offset(w * 0.50f, h * 0.50f), style = stroke)
      }
      PermissionPreset.DEFAULT -> {
        drawRoundRect(
          color = color,
          topLeft = Offset(w * 0.22f, h * 0.44f),
          size = Size(w * 0.56f, h * 0.42f),
          cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
          style = stroke,
        )
        drawArc(
          color = color,
          startAngle = 180f,
          sweepAngle = 180f,
          useCenter = false,
          topLeft = Offset(w * 0.32f, h * 0.16f),
          size = Size(w * 0.36f, h * 0.44f),
          style = stroke,
        )
      }
      PermissionPreset.AUTO, PermissionPreset.TURBO -> {
        val shield = Path().apply {
          moveTo(w * 0.50f, h * 0.12f)
          lineTo(w * 0.82f, h * 0.25f)
          lineTo(w * 0.82f, h * 0.52f)
          quadraticTo(w * 0.80f, h * 0.76f, w * 0.50f, h * 0.88f)
          quadraticTo(w * 0.20f, h * 0.76f, w * 0.18f, h * 0.52f)
          lineTo(w * 0.18f, h * 0.25f)
          close()
        }
        drawPath(shield, color = color, style = stroke)
        if (preset == PermissionPreset.TURBO) {
          drawLine(color, Offset(w * 0.50f, h * 0.34f), Offset(w * 0.50f, h * 0.54f), strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
          drawCircle(color = color, radius = 1.1.dp.toPx(), center = Offset(w * 0.50f, h * 0.67f))
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PermissionModeSheet(
  selectedId: String,
  onSelect: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val active = PermissionPreset.fromId(selectedId)
  var showDefaultInfo by remember { mutableStateOf(false) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = Color(0xFF14171D),
    contentColor = AgyText,
    dragHandle = {
      Box(
        modifier = Modifier
          .padding(top = 10.dp, bottom = 6.dp)
          .size(width = 36.dp, height = 4.dp)
          .clip(CircleShape)
          .background(Color(0xFF343A46)),
      )
    },
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 16.dp)
        .padding(bottom = 22.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = "Permissions",
        color = AgyMuted,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      )
      PermissionPreset.entries.forEach { preset ->
        val selected = preset == active
        Surface(
          onClick = { onSelect(preset.id) },
          color = if (selected) Color(0xFF212630) else Color.Transparent,
          border = if (selected) BorderStroke(1.dp, Color(0xFF343C4A)) else null,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            PermissionVectorIcon(
              preset = preset,
              color = if (selected) AgyText else AgyMuted,
              modifier = Modifier.size(20.dp),
            )
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = preset.label,
                  color = AgyText,
                  fontSize = 15.sp,
                  fontWeight = FontWeight.Medium,
                )
                if (preset.isHostDefault) {
                  Surface(
                    color = Color(0xFF282E3A),
                    border = BorderStroke(1.dp, Color(0xFF363E4D)),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.clickable { showDefaultInfo = !showDefaultInfo },
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      Text(
                        text = "Default",
                        color = AgyMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                      )
                      InfoCircleIcon(
                        color = AgyMuted,
                        modifier = Modifier.size(12.dp),
                      )
                    }
                  }
                }
              }
              Text(
                text = preset.description,
                color = AgyMuted,
                fontSize = 12.5.sp,
              )
              if (preset.isHostDefault && showDefaultInfo) {
                Text(
                  text = "Default preset configured in Antigravity IDE.",
                  color = Color(0xFF8AB4F8),
                  fontSize = 11.5.sp,
                  modifier = Modifier.padding(top = 2.dp),
                )
              }
            }
            if (selected) {
              Text("✓", color = AgyText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun InfoCircleIcon(
  color: Color,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier.size(12.dp)) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
    drawCircle(
      color = color,
      radius = w * 0.44f,
      center = Offset(w * 0.50f, h * 0.50f),
      style = stroke,
    )
    drawCircle(
      color = color,
      radius = 0.85.dp.toPx(),
      center = Offset(w * 0.50f, h * 0.31f),
    )
    drawLine(
      color = color,
      start = Offset(w * 0.50f, h * 0.46f),
      end = Offset(w * 0.50f, h * 0.72f),
      strokeWidth = 1.2.dp.toPx(),
      cap = StrokeCap.Round,
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkspacePickerSheet(
  folders: List<ContextEntry>,
  selectedWorkspace: String,
  onSelect: (String) -> Unit,
  onCreateProject: ((String) -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var query by remember { mutableStateOf("") }
  var creatingNew by remember { mutableStateOf(false) }
  var newProjectName by remember { mutableStateOf("") }
  val topLevelFolders = remember(folders) {
    folders.filter { !it.path.contains('/') }
      .ifEmpty { folders }
      .distinctBy { it.path }
  }
  val q = query.trim().lowercase()
  val filtered = remember(topLevelFolders, q) {
    if (q.isEmpty()) topLevelFolders
    else topLevelFolders.filter { it.path.lowercase().contains(q) || it.name.lowercase().contains(q) }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = Color(0xFF14161B),
    contentColor = AgyText,
    dragHandle = {
      Box(
        modifier = Modifier
          .padding(top = 10.dp, bottom = 6.dp)
          .size(width = 36.dp, height = 4.dp)
          .clip(CircleShape)
          .background(Color(0xFF343A46)),
      )
    },
  ) {
    Surface(
      color = Color(0xFF14161B),
      border = BorderStroke(1.dp, Color(0xFF282C36)),
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 16.dp)
        .padding(bottom = 20.dp),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text("⌕", color = AgyMuted, fontSize = 15.sp)
          Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
              Text("Search Projects", color = AgyMuted, fontSize = 14.sp)
            }
            BasicTextField(
              value = query,
              onValueChange = { query = it },
              singleLine = true,
              textStyle = TextStyle(color = AgyText, fontSize = 14.sp),
              cursorBrush = SolidColor(AgyBlue),
              modifier = Modifier.fillMaxWidth(),
            )
          }
          if (query.isNotEmpty()) {
            Text(
              text = "✕",
              color = AgyMuted,
              fontSize = 12.sp,
              modifier = Modifier.clickable { query = "" }.padding(4.dp),
            )
          }
        }
        HorizontalDivider(color = Color(0xFF242832))

        LazyColumn(
          modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
        ) {
          if (filtered.isNotEmpty()) {
            item(key = "__recent_hdr__") {
              Text(
                text = "Recent",
                color = AgyMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp),
              )
            }
          }
          items(filtered, key = { it.path }) { folder ->
            val active = selectedWorkspace == folder.path
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelect(folder.path) }
                .padding(horizontal = 14.dp, vertical = 11.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              ContextVectorIcon(ContextIconKind.FOLDER, if (active) AgyText else AgyMuted)
              Text(
                text = folder.name.ifBlank { folder.path },
                color = if (active) Color.White else AgyText,
                fontSize = 14.sp,
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (active) {
                Text("✓", color = AgyText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
              }
            }
          }
        }

        if (onCreateProject != null) {
          HorizontalDivider(color = Color(0xFF242832))
          if (creatingNew) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Box(modifier = Modifier.weight(1f)) {
                if (newProjectName.isEmpty()) {
                  Text("Project folder name…", color = AgyMuted, fontSize = 13.5.sp)
                }
                BasicTextField(
                  value = newProjectName,
                  onValueChange = { newProjectName = it },
                  singleLine = true,
                  textStyle = TextStyle(color = AgyText, fontSize = 13.5.sp),
                  cursorBrush = SolidColor(AgyBlue),
                  modifier = Modifier.fillMaxWidth(),
                )
              }
              Surface(
                color = AgyBlue,
                shape = RoundedCornerShape(7.dp),
                modifier = Modifier.clickable {
                  val clean = newProjectName.trim()
                  if (clean.isNotEmpty()) onCreateProject(clean)
                },
              ) {
                Text(
                  text = "Create",
                  color = Color.White,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.SemiBold,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
              }
            }
          } else {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { creatingNew = true }
                .padding(horizontal = 14.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              ContextVectorIcon(ContextIconKind.FOLDER, AgyMuted)
              Text("New Project", color = AgyText, fontSize = 14.sp)
            }
          }
        }

        HorizontalDivider(color = Color(0xFF242832))
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect("") }
            .padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text("⊘", color = if (selectedWorkspace.isBlank()) AgyText else AgyMuted, fontSize = 14.sp)
          Text(
            text = "No Project",
            color = if (selectedWorkspace.isBlank()) Color.White else AgyText,
            fontSize = 14.sp,
            fontWeight = if (selectedWorkspace.isBlank()) FontWeight.Medium else FontWeight.Normal,
            modifier = Modifier.weight(1f),
          )
          if (selectedWorkspace.isBlank()) {
            Text("✓", color = AgyText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ModelAndUsageSheet(
  groups: List<ModelGroup>,
  activeGroup: ModelGroup?,
  selectedModel: String,
  usageGroups: List<com.example.antigravityremote.data.UsageGroup>,
  onSelectModel: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = Color(0xFF14171D),
    contentColor = AgyText,
    dragHandle = {
      Box(
        modifier = Modifier
          .padding(top = 10.dp, bottom = 6.dp)
          .size(width = 36.dp, height = 4.dp)
          .clip(CircleShape)
          .background(Color(0xFF343A46)),
      )
    },
  ) {
    val enabledGroups = groups.filter { !it.disabled }
    val lockedGroups = groups.filter { it.disabled }

    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 16.dp)
        .padding(bottom = 20.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "MODEL",
          color = AgyMuted,
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
          letterSpacing = 0.8.sp,
          modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (enabledGroups.isEmpty()) {
          Surface(
            color = Color(0xFF1B1F27),
            border = BorderStroke(1.dp, Color(0xFF2B313D)),
            shape = RoundedCornerShape(14.dp),
            onClick = { onSelectModel("") },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Default model",
              color = AgyText,
              fontSize = 14.sp,
              modifier = Modifier.padding(14.dp),
            )
          }
        } else {
          for (grp in enabledGroups) {
            val isActiveGroup = activeGroup?.id == grp.id
            Surface(
              color = Color(0xFF1B1F27),
              border = BorderStroke(
                1.dp,
                if (isActiveGroup) Color(0xFF3A4354) else Color(0xFF282E39),
              ),
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = grp.displayName,
                    color = AgyText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(
                    text = "Thinking effort",
                    color = AgyMuted,
                    fontSize = 11.5.sp,
                  )
                }
                if (grp.variants.size > 1) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    for (variant in grp.variants) {
                      val isSelected = if (selectedModel.isBlank()) {
                        variant.isDefault
                      } else {
                        variant.id == selectedModel || variant.model == selectedModel
                      }
                      val label = variant.thinkingDisplayName.ifBlank { variant.label }
                      Surface(
                        onClick = {
                          onSelectModel(if (variant.isDefault) "" else variant.id)
                        },
                        color = if (isSelected) Color(0xFF2A3242) else Color(0xFF14171D),
                        border = BorderStroke(
                          1.dp,
                          if (isSelected) Color(0xFF6088C8) else Color(0xFF2A303B),
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                      ) {
                        Box(
                          modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
                          contentAlignment = Alignment.Center,
                        ) {
                          Text(
                            text = label,
                            color = if (isSelected) Color.White else AgyMuted,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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

        if (lockedGroups.isNotEmpty()) {
          Surface(
            color = Color(0xFF171A21),
            border = BorderStroke(1.dp, Color(0xFF252A34)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            FlowRow(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              for (grp in lockedGroups) {
                Surface(
                  color = Color(0xFF1E222B),
                  border = BorderStroke(1.dp, Color(0xFF2C323E)),
                  shape = RoundedCornerShape(999.dp),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Text(
                      text = grp.displayName,
                      color = AgyMuted.copy(alpha = 0.78f),
                      fontSize = 12.sp,
                    )
                    if (grp.tagTitle.isNotBlank()) {
                      Text(
                        text = grp.tagTitle,
                        color = AgyMuted.copy(alpha = 0.5f),
                        fontSize = 10.5.sp,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      if (usageGroups.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "USAGE",
            color = AgyMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            modifier = Modifier.padding(horizontal = 4.dp),
          )
          for (ug in usageGroups) {
            Surface(
              color = Color(0xFF1B1F27),
              border = BorderStroke(1.dp, Color(0xFF282E39)),
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  QuotaGaugeIcon(color = AgyText.copy(alpha = 0.85f))
                  Text(
                    text = ug.displayName,
                    color = AgyText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                  )
                }
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  for (bucket in ug.buckets) {
                    val pct = ((bucket.remainingFraction ?: 0.0) * 100.0)
                      .toInt()
                      .coerceIn(0, 100)
                    val bucketTitle = when (bucket.window.lowercase()) {
                      "weekly" -> "Weekly limit"
                      "5h" -> "5h limit"
                      else -> bucket.displayName.ifBlank { "Quota" }
                    }
                    val countdown = formatResetCountdown(bucket.resetTime)
                    Surface(
                      color = Color(0xFF14171D),
                      border = BorderStroke(1.dp, Color(0xFF252B36)),
                      shape = RoundedCornerShape(12.dp),
                      modifier = Modifier.weight(1f),
                    ) {
                      Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                      ) {
                        Row(
                          modifier = Modifier.fillMaxWidth(),
                          horizontalArrangement = Arrangement.SpaceBetween,
                          verticalAlignment = Alignment.CenterVertically,
                        ) {
                          Text(
                            text = bucketTitle,
                            color = AgyMuted,
                            fontSize = 12.sp,
                          )
                          QuotaProgressRing(bucket.remainingFraction ?: 0.0)
                        }
                        Text(
                          text = "${pct}% left",
                          color = AgyText,
                          fontSize = 16.sp,
                          fontWeight = FontWeight.SemiBold,
                        )
                        if (countdown.isNotEmpty()) {
                          Text(
                            text = countdown,
                            color = AgyMuted.copy(alpha = 0.78f),
                            fontSize = 11.5.sp,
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
      }
    }
  }
}

enum class MainTab(val label: String) {
  Chat("Chat"),
  Projects("Projects"),
  Terminal("Terminal"),
  Automations("Automations"),
  Settings("Settings"),
}

@Composable
private fun TabVectorIcon(tab: MainTab, color: Color) {
  Canvas(modifier = Modifier.size(20.dp)) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (tab) {
      MainTab.Chat -> {
        val path = Path().apply {
          addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
              left = w * 0.12f,
              top = h * 0.16f,
              right = w * 0.88f,
              bottom = h * 0.74f,
              cornerRadius = CornerRadius(w * 0.25f, w * 0.25f),
            )
          )
        }
        drawPath(path, color = color, style = stroke)
        drawLine(color, Offset(w * 0.30f, h * 0.74f), Offset(w * 0.22f, h * 0.90f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.22f, h * 0.90f), Offset(w * 0.46f, h * 0.74f), strokeWidth = stroke.width, cap = StrokeCap.Round)
      }
      MainTab.Projects -> {
        val p = Path().apply {
          moveTo(w * 0.12f, h * 0.24f)
          lineTo(w * 0.40f, h * 0.24f)
          lineTo(w * 0.50f, h * 0.36f)
          lineTo(w * 0.88f, h * 0.36f)
          lineTo(w * 0.88f, h * 0.80f)
          lineTo(w * 0.12f, h * 0.80f)
          close()
        }
        drawPath(p, color = color, style = stroke)
      }
      MainTab.Terminal -> {
        val box = Path().apply {
          addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
              left = w * 0.12f,
              top = h * 0.18f,
              right = w * 0.88f,
              bottom = h * 0.82f,
              cornerRadius = CornerRadius(w * 0.16f, w * 0.16f),
            )
          )
        }
        drawPath(box, color = color, style = stroke)
        drawLine(color, Offset(w * 0.28f, h * 0.38f), Offset(w * 0.44f, h * 0.50f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.44f, h * 0.50f), Offset(w * 0.28f, h * 0.62f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.52f, h * 0.62f), Offset(w * 0.72f, h * 0.62f), strokeWidth = stroke.width, cap = StrokeCap.Round)
      }
      MainTab.Automations -> {
        val p = Path().apply {
          moveTo(w * 0.56f, h * 0.10f)
          lineTo(w * 0.24f, h * 0.54f)
          lineTo(w * 0.50f, h * 0.54f)
          lineTo(w * 0.44f, h * 0.90f)
          lineTo(w * 0.76f, h * 0.46f)
          lineTo(w * 0.50f, h * 0.46f)
          close()
        }
        drawPath(p, color = color, style = stroke)
      }
      MainTab.Settings -> {
        drawCircle(color = color, radius = w * 0.18f, style = stroke)
        drawCircle(color = color, radius = w * 0.34f, style = stroke)
      }
    }
  }
}

@Composable
fun AntigravityTopBar(
  title: String,
  trailingText: String = "",
  onTrailingClick: (() -> Unit)? = null,
) {
  Surface(color = AgyBg, modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(horizontal = 18.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      AntigravityTriangleLogo(size = 16.dp, color = AgyText)
      Text(title, color = AgyText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
      if (trailingText.isNotEmpty() && onTrailingClick != null) {
        Text(
          text = trailingText,
          color = AgyText,
          fontSize = 18.sp,
          modifier = Modifier.clickable(onClick = onTrailingClick).padding(4.dp),
        )
      } else {
        Spacer(Modifier.size(20.dp))
      }
    }
  }
}

@Composable
fun AntigravityBottomBar(
  activeTab: MainTab,
  onSelect: (MainTab) -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
    HorizontalDivider(color = AgyBorder, thickness = 1.dp)
    Surface(color = AgyBg, modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        for (tab in MainTab.entries) {
          val selected = tab == activeTab
          val color = if (selected) AgyText else AgyMuted
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
              .clickable { onSelect(tab) }
              .padding(horizontal = 12.dp, vertical = 4.dp),
          ) {
            TabVectorIcon(tab = tab, color = color)
            Spacer(Modifier.height(4.dp))
            Text(
              text = tab.label,
              fontSize = 11.sp,
              fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
              color = color,
            )
          }
        }
      }
    }
  }
}

fun appendComposerToken(current: String, token: String): String {
  val cleanTok = token.trim()
  if (cleanTok.isEmpty()) return current
  if (current.isEmpty()) return "$cleanTok "
  val sep = if (current.endsWith(' ') || current.endsWith('\n')) "" else " "
  return "$current$sep$cleanTok "
}

internal data class ComposerTrigger(
  val kind: Char,
  val startIndex: Int,
  val endIndex: Int,
  val query: String,
)

internal fun parseComposerTrigger(text: String, cursor: Int = text.length): ComposerTrigger? {
  if (text.isEmpty()) return null
  val safeCursor = cursor.coerceIn(0, text.length)
  var start = safeCursor
  while (start > 0 && !text[start - 1].isWhitespace()) {
    start--
  }
  val token = text.substring(start, safeCursor)
  if (token.isEmpty()) return null
  val kind = token[0]
  if (kind != '@' && kind != '/') return null
  val query = token.substring(1)
  if (kind == '/' && query.contains('/')) return null
  return ComposerTrigger(kind = kind, startIndex = start, endIndex = safeCursor, query = query)
}

internal fun applyComposerTrigger(
  text: String,
  trigger: ComposerTrigger,
  replacementToken: String,
): String {
  val clean = replacementToken.trim()
  val before = text.substring(0, trigger.startIndex.coerceIn(0, text.length))
  val after = text.substring(trigger.endIndex.coerceIn(0, text.length)).trimStart(' ')
  return if (after.isEmpty()) "$before$clean " else "$before$clean $after"
}

private data class MentionSuggestion(
  val kind: String,
  val token: String,
  val title: String,
  val subtitle: String = "",
)

private fun buildMentionSuggestions(
  contextCatalog: ContextCatalog,
  artifacts: List<ArtifactSummary>,
  query: String,
): List<MentionSuggestion> {
  val q = query.trim().lowercase()
  val raw = buildList {
    if (q.isEmpty() || "browser".contains(q)) {
      add(MentionSuggestion("browser", "@browser", "@browser", "Browser context & active page"))
    }
    for (folder in contextCatalog.folders) {
      if (q.isEmpty() || folder.path.lowercase().contains(q) || folder.name.lowercase().contains(q)) {
        add(MentionSuggestion("folder", "@${folder.path}/", "${folder.path}/"))
      }
    }
    for (art in artifacts) {
      if (q.isEmpty() || art.name.lowercase().contains(q)) {
        add(MentionSuggestion("file", "@${art.name}", art.name, "Artifact"))
      }
    }
    for (file in contextCatalog.files) {
      if (q.isEmpty() || file.path.lowercase().contains(q) || file.name.lowercase().contains(q)) {
        add(MentionSuggestion("file", "@${file.path}", file.path))
      }
    }
  }
  val distinct = raw.distinctBy { it.token }
  if (q.isEmpty()) return distinct.take(24)
  return distinct.sortedWith(
    compareByDescending<MentionSuggestion> {
      it.title.substringAfterLast('/').lowercase().startsWith(q) ||
        it.title.lowercase().startsWith(q)
    }.thenBy { it.title.length },
  ).take(24)
}

@Composable
private fun InlineComposerPopup(
  trigger: ComposerTrigger,
  contextCatalog: ContextCatalog,
  artifacts: List<ArtifactSummary>,
  onSelectToken: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val q = trigger.query.trim().lowercase()
  Surface(
    color = Color(0xFF171B22),
    border = BorderStroke(1.dp, Color(0xFF282E39)),
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = if (trigger.kind == '@') "Mentions" else "Actions",
          color = AgyMuted,
          fontSize = 11.5.sp,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = "✕",
          color = AgyMuted,
          fontSize = 13.sp,
          modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
      HorizontalDivider(color = Color(0xFF232833), modifier = Modifier.padding(vertical = 4.dp))

      if (trigger.kind == '/') {
        val actions = remember(contextCatalog.actions, q) {
          contextCatalog.actions.filter {
            q.isEmpty() || it.name.lowercase().contains(q) || it.description.lowercase().contains(q)
          }.sortedByDescending { it.name.lowercase().startsWith(q) }
        }
        if (actions.isEmpty()) {
          Text(
            text = "No matching actions for \"/${trigger.query}\"",
            color = AgyMuted,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          )
        } else {
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 210.dp),
          ) {
            items(actions, key = { it.name }) { act ->
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { onSelectToken("/${act.name}") }
                  .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                ContextVectorIcon(ContextIconKind.ACTIONS, AgyMuted)
                Column(modifier = Modifier.weight(1f)) {
                  Text("/${act.name}", color = AgyText, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                  if (act.description.isNotBlank()) {
                    Text(
                      text = act.description,
                      color = AgyMuted,
                      fontSize = 11.5.sp,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }
            }
          }
        }
      } else {
        val itemsList = remember(contextCatalog, artifacts, q) {
          buildMentionSuggestions(contextCatalog, artifacts, q)
        }
        if (itemsList.isEmpty()) {
          Text(
            text = "No matching files or folders for \"@${trigger.query}\"",
            color = AgyMuted,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          )
        } else {
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 210.dp),
          ) {
            items(itemsList, key = { it.token }) { entry ->
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { onSelectToken(entry.token) }
                  .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                val fIcon = if (entry.kind == "file") detectFileIconKind(entry.title) else null
                when {
                  fIcon != null -> FileTypeIcon(fIcon, size = 15.dp)
                  entry.kind == "folder" -> ContextVectorIcon(ContextIconKind.FOLDER, AgyMuted)
                  entry.kind == "browser" -> ContextVectorIcon(ContextIconKind.BROWSER, AgyMuted)
                  else -> ContextVectorIcon(ContextIconKind.FILES, AgyMuted)
                }
                Text(
                  text = entry.title,
                  color = AgyText,
                  fontSize = 13.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                if (entry.subtitle.isNotBlank()) {
                  Text(
                    text = entry.subtitle,
                    color = AgyMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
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

private enum class ContextIconKind {
  PHOTOS,
  FILES,
  FOLDER,
  MENTIONS,
  ACTIONS,
  BROWSER,
  ARTIFACTS,
}

@Composable
private fun ContextVectorIcon(
  kind: ContextIconKind,
  color: Color = AgyText.copy(alpha = 0.88f),
  modifier: Modifier = Modifier,
) {
  when (kind) {
    ContextIconKind.MENTIONS -> {
      Box(modifier = modifier.size(18.dp), contentAlignment = Alignment.Center) {
        Text("@", color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium)
      }
    }
    ContextIconKind.ACTIONS -> {
      Canvas(modifier = modifier.size(17.dp)) {
        val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
          color = color,
          topLeft = Offset(size.width * 0.14f, size.height * 0.14f),
          size = Size(size.width * 0.72f, size.height * 0.72f),
          cornerRadius = CornerRadius(size.width * 0.18f, size.width * 0.18f),
          style = stroke,
        )
        drawLine(
          color = color,
          start = Offset(size.width * 0.38f, size.height * 0.68f),
          end = Offset(size.width * 0.62f, size.height * 0.32f),
          strokeWidth = 1.4.dp.toPx(),
          cap = StrokeCap.Round,
        )
      }
    }
    ContextIconKind.FILES -> {
      Canvas(modifier = modifier.size(17.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
          moveTo(w * 0.68f, h * 0.30f)
          lineTo(w * 0.35f, h * 0.64f)
          cubicTo(w * 0.25f, h * 0.74f, w * 0.38f, h * 0.88f, w * 0.49f, h * 0.77f)
          lineTo(w * 0.80f, h * 0.45f)
          cubicTo(w * 0.90f, h * 0.34f, w * 0.72f, h * 0.14f, w * 0.59f, h * 0.27f)
          lineTo(w * 0.24f, h * 0.62f)
        }
        drawPath(p, color = color, style = stroke)
      }
    }
    ContextIconKind.FOLDER -> {
      Canvas(modifier = modifier.size(17.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
          moveTo(w * 0.12f, h * 0.24f)
          lineTo(w * 0.40f, h * 0.24f)
          lineTo(w * 0.50f, h * 0.36f)
          lineTo(w * 0.88f, h * 0.36f)
          lineTo(w * 0.88f, h * 0.80f)
          lineTo(w * 0.12f, h * 0.80f)
          close()
        }
        drawPath(p, color = color, style = stroke)
      }
    }
    ContextIconKind.BROWSER -> {
      Canvas(modifier = modifier.size(17.dp)) {
        val stroke = Stroke(width = 1.35.dp.toPx())
        val r = size.width * 0.37f
        drawCircle(color = color, radius = r, style = stroke)
        drawOval(
          color = color,
          topLeft = Offset(size.width * 0.33f, size.height * 0.13f),
          size = Size(size.width * 0.34f, size.height * 0.74f),
          style = stroke,
        )
        drawLine(
          color = color,
          start = Offset(size.width * 0.14f, size.height * 0.50f),
          end = Offset(size.width * 0.86f, size.height * 0.50f),
          strokeWidth = 1.2.dp.toPx(),
        )
      }
    }
    ContextIconKind.PHOTOS -> {
      Canvas(modifier = modifier.size(17.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.35.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
          color = color,
          topLeft = Offset(w * 0.14f, h * 0.18f),
          size = Size(w * 0.72f, h * 0.64f),
          cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
          style = stroke,
        )
        drawCircle(color = color, radius = w * 0.07f, center = Offset(w * 0.35f, h * 0.38f))
        val m = Path().apply {
          moveTo(w * 0.22f, h * 0.72f)
          lineTo(w * 0.44f, h * 0.50f)
          lineTo(w * 0.58f, h * 0.63f)
          lineTo(w * 0.70f, h * 0.52f)
          lineTo(w * 0.80f, h * 0.72f)
        }
        drawPath(m, color = color, style = stroke)
      }
    }
    ContextIconKind.ARTIFACTS -> {
      Canvas(modifier = modifier.size(17.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.35.dp.toPx(), cap = StrokeCap.Round)
        drawRoundRect(
          color = color,
          topLeft = Offset(w * 0.20f, h * 0.14f),
          size = Size(w * 0.60f, h * 0.72f),
          cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
          style = stroke,
        )
        drawLine(color, Offset(w * 0.34f, h * 0.40f), Offset(w * 0.66f, h * 0.40f), strokeWidth = 1.2.dp.toPx(), cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.34f, h * 0.58f), Offset(w * 0.58f, h * 0.58f), strokeWidth = 1.2.dp.toPx(), cap = StrokeCap.Round)
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddContextSheet(
  contextCatalog: ContextCatalog,
  artifacts: List<ArtifactSummary> = emptyList(),
  onUploadPhotos: () -> Unit,
  onInsertToken: (String) -> Unit,
  onOpenArtifacts: (() -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var page by remember { mutableStateOf("menu") }
  var filter by remember { mutableStateOf("") }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = Color(0xFF14171D),
    contentColor = AgyText,
    dragHandle = {
      Box(
        modifier = Modifier
          .padding(top = 10.dp, bottom = 6.dp)
          .size(width = 36.dp, height = 4.dp)
          .clip(CircleShape)
          .background(Color(0xFF343A46)),
      )
    },
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 16.dp)
        .padding(bottom = 20.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (page == "menu") {
        Text(
          text = "Add Context",
          color = AgyMuted,
          fontSize = 12.sp,
          fontWeight = FontWeight.Medium,
          modifier = Modifier.padding(horizontal = 4.dp),
        )
        Surface(
          color = Color(0xFF1B1F27),
          border = BorderStroke(1.dp, Color(0xFF282E39)),
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column {
            AddContextRow(ContextIconKind.FILES, "Files") {
              filter = ""
              page = "files"
            }
            AddContextRow(ContextIconKind.FOLDER, "Folder") {
              filter = ""
              page = "folders"
            }
            AddContextRow(ContextIconKind.MENTIONS, "Mentions") {
              filter = ""
              page = "mentions"
            }
            AddContextRow(ContextIconKind.ACTIONS, "Actions") {
              filter = ""
              page = "actions"
            }
            AddContextRow(ContextIconKind.BROWSER, "Browser") {
              onInsertToken("@browser")
              onDismiss()
            }
            HorizontalDivider(color = Color(0xFF252A34))
            AddContextRow(ContextIconKind.PHOTOS, "Upload photos") {
              onDismiss()
              onUploadPhotos()
            }
            if (onOpenArtifacts != null) {
              AddContextRow(
                ContextIconKind.ARTIFACTS,
                if (artifacts.isNotEmpty()) "Files & Artifacts (${artifacts.size})" else "Files & Artifacts",
              ) {
                onDismiss()
                onOpenArtifacts()
              }
            }
          }
        }
      } else {
        val title = when (page) {
          "files" -> "Files"
          "folders" -> "Folders"
          "mentions" -> "Mentions"
          else -> "Actions"
        }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { page = "menu" }
            .padding(horizontal = 4.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text("‹", color = AgyMuted, fontSize = 18.sp)
          Text(title, color = AgyText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        OutlinedTextField(
          value = filter,
          onValueChange = { filter = it },
          placeholder = { Text("Search $title…", color = AgyMuted, fontSize = 13.sp) },
          singleLine = true,
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Color(0xFF3A4354),
            unfocusedBorderColor = Color(0xFF282E39),
            focusedContainerColor = Color(0xFF191D24),
            unfocusedContainerColor = Color(0xFF191D24),
            focusedTextColor = AgyText,
            unfocusedTextColor = AgyText,
          ),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        )

        val q = filter.trim().lowercase()
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 320.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          if (page == "actions") {
            val matched = contextCatalog.actions.filter {
              q.isEmpty() || it.name.lowercase().contains(q) || it.description.lowercase().contains(q)
            }
            items(matched, key = { it.name }) { act ->
              Surface(
                color = Color(0xFF1B1F27),
                border = BorderStroke(1.dp, Color(0xFF262C36)),
                shape = RoundedCornerShape(10.dp),
                onClick = {
                  onInsertToken("/${act.name}")
                  onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                  Text("/${act.name}", color = AgyText, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                  if (act.description.isNotBlank()) {
                    Text(act.description, color = AgyMuted, fontSize = 11.5.sp)
                  }
                }
              }
            }
          } else if (page == "folders") {
            val matched = contextCatalog.folders.filter {
              q.isEmpty() || it.path.lowercase().contains(q)
            }
            items(matched, key = { it.path }) { folder ->
              ContextPickerRow(
                icon = { ContextVectorIcon(ContextIconKind.FOLDER, AgyMuted) },
                title = folder.path,
                onClick = {
                  onInsertToken("@${folder.path}/")
                  onDismiss()
                },
              )
            }
          } else {
            val entries = buildList<Pair<String, ContextEntry>> {
              if (page == "mentions") {
                for (f in contextCatalog.folders) {
                  if (q.isEmpty() || f.path.lowercase().contains(q)) add("folder" to f)
                }
                for (a in artifacts) {
                  if (q.isEmpty() || a.name.lowercase().contains(q)) {
                    add("file" to ContextEntry(name = a.name, path = a.name))
                  }
                }
              }
              for (file in contextCatalog.files) {
                if (q.isEmpty() || file.path.lowercase().contains(q)) add("file" to file)
              }
            }
            items(entries, key = { "${it.first}:${it.second.path}" }) { (kind, entry) ->
              ContextPickerRow(
                icon = {
                  val fIcon = if (kind == "file") detectFileIconKind(entry.name) else null
                  if (fIcon != null) {
                    FileTypeIcon(fIcon, size = 15.dp)
                  } else if (kind == "folder") {
                    ContextVectorIcon(ContextIconKind.FOLDER, AgyMuted)
                  } else {
                    ContextVectorIcon(ContextIconKind.FILES, AgyMuted)
                  }
                },
                title = if (kind == "folder") "${entry.path}/" else entry.path,
                onClick = {
                  val tok = if (kind == "folder") "@${entry.path}/" else "@${entry.path}"
                  onInsertToken(tok)
                  onDismiss()
                },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AddContextRow(
  kind: ContextIconKind,
  label: String,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(horizontal = 14.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    ContextVectorIcon(kind = kind, color = AgyText.copy(alpha = 0.88f))
    Text(text = label, color = AgyText, fontSize = 14.5.sp)
  }
}

@Composable
private fun ContextPickerRow(
  icon: @Composable () -> Unit,
  title: String,
  onClick: () -> Unit,
) {
  Surface(
    color = Color(0xFF1B1F27),
    border = BorderStroke(1.dp, Color(0xFF262C36)),
    shape = RoundedCornerShape(10.dp),
    onClick = onClick,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      icon()
      Text(
        text = title,
        color = AgyText,
        fontSize = 13.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
