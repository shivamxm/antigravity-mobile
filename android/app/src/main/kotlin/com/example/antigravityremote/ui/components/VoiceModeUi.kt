package com.example.antigravityremote.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.antigravityremote.data.VoiceCallController
import com.example.antigravityremote.ui.theme.AgyBorder
import com.example.antigravityremote.ui.theme.AgyMuted
import com.example.antigravityremote.ui.theme.AgyRed
import com.example.antigravityremote.ui.theme.AgySurface
import com.example.antigravityremote.ui.theme.AgySurfaceAlt
import com.example.antigravityremote.ui.theme.AgyText
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class VoicePreset(
  val id: String,
  val name: String,
  val tagline: String,
  val accent: Color,
)

val ANTIGRAVITY_VOICES = listOf(
  VoicePreset("Fola", "Fola", "Clear and friendly", Color(0xFF4F8FF7)),
  VoicePreset("Arlo", "Arlo", "Confident and clear", Color(0xFFD99A4E)),
  VoicePreset("Cleo", "Cleo", "Warm and expressive", Color(0xFFA78BFA)),
  VoicePreset("Finn", "Finn", "Calm and grounded", Color(0xFF34D399)),
  VoicePreset("Gero", "Gero", "Crisp and direct", Color(0xFFF87171)),
  VoicePreset("Lora", "Lora", "Bright and upbeat", Color(0xFFF472B6)),
  VoicePreset("Neno", "Neno", "Smooth and steady", Color(0xFF38BDF8)),
  VoicePreset("Olin", "Olin", "Focused and neutral", Color(0xFF9CA3AF)),
  VoicePreset("Tari", "Tari", "Energetic and brisk", Color(0xFFFBBF24)),
)

fun voicePresetFor(name: String): VoicePreset {
  return ANTIGRAVITY_VOICES.firstOrNull { it.id.equals(name.trim(), ignoreCase = true) }
    ?: ANTIGRAVITY_VOICES.first()
}

@Composable
private fun VoiceNebulaOrb(
  accent: Color,
  activityLevel: Float = 0.25f,
  modifier: Modifier = Modifier,
) {
  val inf = rememberInfiniteTransition(label = "nebula")
  val phase by inf.animateFloat(
    initialValue = 0f,
    targetValue = (2.0 * PI).toFloat(),
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 7000, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "phase",
  )

  val particles = remember {
    val goldenAngle = 2.3999632f
    List(170) { i ->
      val frac = (i + 0.5f) / 170f
      val r = sqrt(frac)
      val theta = i * goldenAngle
      val sizeWeight = 0.7f + ((i * 37) % 10) / 15f
      val alphaWeight = 0.22f + ((i * 53) % 10) / 16f
      Triple(r, theta, sizeWeight to alphaWeight)
    }
  }

  Canvas(modifier = modifier) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val radius = minOf(cx, cy) * 0.88f
    val amp = 1f + activityLevel.coerceIn(0f, 1f) * 0.14f

    drawCircle(
      brush = Brush.radialGradient(
        colors = listOf(
          accent.copy(alpha = 0.42f),
          accent.copy(alpha = 0.18f),
          accent.copy(alpha = 0.04f),
          Color.Transparent,
        ),
        center = Offset(cx, cy),
        radius = radius * 1.18f * amp,
      ),
      center = Offset(cx, cy),
      radius = radius * 1.18f * amp,
    )

    drawCircle(
      brush = Brush.radialGradient(
        colors = listOf(
          Color.White.copy(alpha = 0.22f),
          accent.copy(alpha = 0.30f),
          Color.Transparent,
        ),
        center = Offset(cx + cos(phase) * radius * 0.08f, cy + sin(phase) * radius * 0.08f),
        radius = radius * 0.65f * amp,
      ),
      center = Offset(cx, cy),
      radius = radius * 0.75f * amp,
    )

    for ((baseR, theta, weights) in particles) {
      val (sizeW, alphaW) = weights
      val lobe = 1f + 0.18f * sin(theta * 3f + phase) + 0.11f * cos(theta * 2f - phase * 1.3f)
      val dist = baseR * radius * 0.86f * lobe * amp
      val px = cx + cos(theta + phase * 0.14f) * dist
      val py = cy + sin(theta + phase * 0.14f) * dist
      val dotColor = if (baseR < 0.45f) {
        Color.White.copy(alpha = (alphaW + 0.25f).coerceAtMost(0.85f))
      } else {
        accent.copy(alpha = (alphaW + 0.15f).coerceAtMost(0.82f))
      }
      drawCircle(
        color = dotColor,
        radius = (1.15.dp.toPx() * sizeW),
        center = Offset(px, py),
      )
    }
  }
}

@Composable
fun VoicePickerDialog(
  initialVoice: String,
  onSelectVoice: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val startIdx = remember(initialVoice) {
    ANTIGRAVITY_VOICES.indexOfFirst { it.id.equals(initialVoice, ignoreCase = true) }.coerceAtLeast(0)
  }
  var index by remember { mutableIntStateOf(startIdx) }
  var dragAccum by remember { mutableFloatStateOf(0f) }
  val preset = ANTIGRAVITY_VOICES[index]

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      color = Color(0xFF15171C),
      border = BorderStroke(1.dp, AgyBorder),
      shape = RoundedCornerShape(22.dp),
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 18.dp)
        .pointerInput(Unit) {
          detectHorizontalDragGestures(
            onDragEnd = { dragAccum = 0f },
            onDragCancel = { dragAccum = 0f },
            onHorizontalDrag = { _, delta ->
              dragAccum += delta
              if (dragAccum > 70f) {
                index = (index - 1 + ANTIGRAVITY_VOICES.size) % ANTIGRAVITY_VOICES.size
                dragAccum = 0f
              } else if (dragAccum < -70f) {
                index = (index + 1) % ANTIGRAVITY_VOICES.size
                dragAccum = 0f
              }
            },
          )
        },
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(modifier = Modifier.fillMaxWidth()) {
          Text(
            text = "Choose Antigravity's Voice",
            color = AgyText,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier
              .align(Alignment.Center)
              .padding(horizontal = 28.dp),
          )
          Text(
            text = "✕",
            color = AgyMuted,
            fontSize = 17.sp,
            modifier = Modifier
              .align(Alignment.CenterEnd)
              .clip(CircleShape)
              .clickable(onClick = onDismiss)
              .padding(6.dp),
          )
        }

        Spacer(Modifier.height(6.dp))
        Text(
          text = "Powered by Gemini Live · Change anytime.",
          color = AgyMuted,
          fontSize = 12.5.sp,
          textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(22.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Box(
            modifier = Modifier
              .size(40.dp)
              .clip(CircleShape)
              .clickable {
                index = (index - 1 + ANTIGRAVITY_VOICES.size) % ANTIGRAVITY_VOICES.size
              },
            contentAlignment = Alignment.Center,
          ) {
            Text("‹", color = AgyMuted, fontSize = 26.sp)
          }

          VoiceNebulaOrb(
            accent = preset.accent,
            activityLevel = 0.35f,
            modifier = Modifier.size(164.dp),
          )

          Box(
            modifier = Modifier
              .size(40.dp)
              .clip(CircleShape)
              .clickable {
                index = (index + 1) % ANTIGRAVITY_VOICES.size
              },
            contentAlignment = Alignment.Center,
          ) {
            Text("›", color = AgyMuted, fontSize = 26.sp)
          }
        }

        Spacer(Modifier.height(10.dp))
        Text(
          text = preset.name,
          color = AgyText,
          fontSize = 20.sp,
          fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
          text = preset.tagline,
          color = AgyMuted,
          fontSize = 13.5.sp,
        )

        Spacer(Modifier.height(18.dp))
        Row(
          horizontalArrangement = Arrangement.spacedBy(7.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ANTIGRAVITY_VOICES.forEachIndexed { idx, _ ->
            val selected = idx == index
            Box(
              modifier = Modifier
                .width(if (selected) 20.dp else 6.dp)
                .height(6.dp)
                .clip(CircleShape)
                .background(if (selected) preset.accent else Color(0xFF393E4A))
                .clickable { index = idx },
            )
          }
        }

        Spacer(Modifier.height(22.dp))
        Button(
          onClick = { onSelectVoice(preset.id) },
          colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF1982DC),
            contentColor = Color.White,
          ),
          shape = RoundedCornerShape(10.dp),
          contentPadding = PaddingValues(vertical = 13.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "Use ${preset.name}",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }
    }
  }
}

@Composable
fun InlineVoiceDock(
  controller: VoiceCallController,
  voiceName: String,
  onOpenVoicePicker: () -> Unit,
  onEndCall: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var minimized by remember { mutableIntStateOf(0) }
  val isMinimized = minimized == 1
  val preset = voicePresetFor(voiceName)
  val isFailed = controller.callState == "failed"
  val activeAmp = if (controller.isAiSpeaking) controller.speakerAmplitude else controller.micAmplitude
  val glowColor = if (isFailed) AgyRed else preset.accent
  val glowAlpha = if (isFailed) 0.22f else (0.16f + activeAmp * 0.26f).coerceIn(0.14f, 0.44f)

  val mins = controller.elapsedSeconds / 60
  val secs = controller.elapsedSeconds % 60
  val timerText = "%d:%02d".format(mins, secs)

  Surface(
    color = Color(0xFF15171C),
    border = BorderStroke(1.dp, if (isFailed) AgyRed.copy(alpha = 0.5f) else AgyBorder),
    shape = RoundedCornerShape(18.dp),
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 12.dp, vertical = 4.dp),
  ) {
    Box(modifier = Modifier.fillMaxWidth()) {
      Box(
        modifier = Modifier
          .matchParentSize()
          .background(
            Brush.verticalGradient(
              colors = listOf(
                Color.Transparent,
                glowColor.copy(alpha = glowAlpha * 0.35f),
                glowColor.copy(alpha = glowAlpha),
              ),
            ),
          ),
      )

      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
              .weight(1f)
              .padding(end = 8.dp),
          ) {
            MiniAnimatedBars(color = glowColor, level = activeAmp)
            Text(
              text = "Antigravity",
              color = AgyText,
              fontSize = 14.sp,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = timerText,
              color = AgyMuted,
              fontSize = 12.5.sp,
              fontFamily = FontFamily.Monospace,
              maxLines = 1,
              softWrap = false,
            )
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Box(
              modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable { minimized = if (isMinimized) 0 else 1 },
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = if (isMinimized) "⌃" else "⌄",
                color = AgyMuted,
                fontSize = 15.sp,
              )
            }

            Surface(
              color = Color(0xFFD9363E),
              shape = RoundedCornerShape(999.dp),
              modifier = Modifier
                .height(30.dp)
                .clickable(onClick = onEndCall),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 12.dp),
              ) {
                Text("✕", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(
                  text = if (isFailed) "Close" else "End",
                  color = Color.White,
                  fontSize = 12.5.sp,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 1,
                  softWrap = false,
                )
              }
            }
          }
        }

        if (!isMinimized) {
          Spacer(Modifier.height(10.dp))
          val subtitle = when {
            isFailed -> controller.statusMessage.ifBlank { "Voice connection failed" }
            controller.isMuted -> "Muted. Tap mic to unmute."
            controller.isAiSpeaking -> "Speaking…"
            controller.callState == "starting" -> "Connecting…"
            controller.callState == "retrying" -> "Reconnecting…"
            else -> "Listening. Ask anything."
          }
          Text(
            text = subtitle,
            color = if (isFailed) AgyRed else AgyMuted,
            fontSize = 13.5.sp,
          )

          if (controller.userSpeech.isNotBlank() || controller.aiTranscript.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 110.dp)
                .verticalScroll(rememberScrollState()),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              if (controller.userSpeech.isNotBlank()) {
                Text(
                  text = "You: ${controller.userSpeech}",
                  color = AgyMuted,
                  fontSize = 12.5.sp,
                  lineHeight = 17.sp,
                )
              }
              if (controller.aiTranscript.isNotBlank()) {
                Text(
                  text = controller.aiTranscript,
                  color = AgyText.copy(alpha = 0.94f),
                  fontSize = 13.sp,
                  lineHeight = 18.sp,
                )
              }
            }
          }

          Spacer(Modifier.height(12.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            DockIconCircle(
              active = !controller.isMuted,
              danger = controller.isMuted,
              enabled = !isFailed,
              onClick = { controller.toggleMute() },
            ) {
              SmallMicGlyph(color = if (controller.isMuted) AgyRed else AgyText)
            }

            DockIconCircle(
              active = controller.isSpeakerOn,
              danger = false,
              enabled = !isFailed,
              onClick = { controller.toggleSpeaker() },
            ) {
              SmallSpeakerGlyph(
                color = if (controller.isSpeakerOn) AgyText else AgyMuted,
                muted = !controller.isSpeakerOn,
              )
            }

            Surface(
              color = AgySurfaceAlt,
              border = BorderStroke(1.dp, AgyBorder),
              shape = RoundedCornerShape(999.dp),
              modifier = Modifier
                .height(30.dp)
                .clickable(onClick = onOpenVoicePicker),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 10.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(preset.accent),
                )
                Text(
                  text = "${preset.name} ▾",
                  color = AgyText,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Medium,
                  maxLines = 1,
                  softWrap = false,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun DockIconCircle(
  active: Boolean,
  danger: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
  content: @Composable () -> Unit,
) {
  Surface(
    color = when {
      danger -> Color(0xFF3E1C20)
      active -> AgySurfaceAlt
      else -> AgySurface
    },
    border = BorderStroke(1.dp, if (danger) AgyRed.copy(alpha = 0.55f) else AgyBorder),
    shape = CircleShape,
    modifier = Modifier
      .size(30.dp)
      .clickable(enabled = enabled, onClick = onClick),
  ) {
    Box(contentAlignment = Alignment.Center) {
      content()
    }
  }
}

@Composable
private fun MiniAnimatedBars(color: Color, level: Float) {
  Canvas(modifier = Modifier.size(width = 14.dp, height = 12.dp)) {
    val w = size.width
    val h = size.height
    val strokeW = 2.dp.toPx()
    val boost = level.coerceIn(0f, 1f)
    val heights = listOf(
      (0.32f + boost * 0.45f).coerceAtMost(0.95f),
      (0.55f + boost * 0.40f).coerceAtMost(0.95f),
      (0.38f + boost * 0.35f).coerceAtMost(0.95f),
    )
    heights.forEachIndexed { i, hf ->
      val x = w * (0.20f + i * 0.30f)
      drawLine(
        color = color,
        start = Offset(x, h * (0.5f - hf * 0.45f)),
        end = Offset(x, h * (0.5f + hf * 0.45f)),
        strokeWidth = strokeW,
        cap = StrokeCap.Round,
      )
    }
  }
}

@Composable
private fun SmallMicGlyph(color: Color) {
  Canvas(modifier = Modifier.size(14.dp)) {
    val w = size.width
    val h = size.height
    val s = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.5f, h * 0.16f), Offset(w * 0.5f, h * 0.54f), strokeWidth = 3.2.dp.toPx(), cap = StrokeCap.Round)
    drawArc(
      color = color,
      startAngle = 15f,
      sweepAngle = 150f,
      useCenter = false,
      topLeft = Offset(w * 0.22f, h * 0.22f),
      size = androidx.compose.ui.geometry.Size(w * 0.56f, h * 0.48f),
      style = s,
    )
    drawLine(color, Offset(w * 0.5f, h * 0.70f), Offset(w * 0.5f, h * 0.88f), strokeWidth = s.width, cap = StrokeCap.Round)
  }
}

@Composable
private fun SmallSpeakerGlyph(color: Color, muted: Boolean) {
  Canvas(modifier = Modifier.size(14.dp)) {
    val w = size.width
    val h = size.height
    val s = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.18f, h * 0.40f), Offset(w * 0.38f, h * 0.40f), strokeWidth = s.width, cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.38f, h * 0.40f), Offset(w * 0.60f, h * 0.20f), strokeWidth = s.width, cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.60f, h * 0.20f), Offset(w * 0.60f, h * 0.80f), strokeWidth = s.width, cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.60f, h * 0.80f), Offset(w * 0.38f, h * 0.60f), strokeWidth = s.width, cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.38f, h * 0.60f), Offset(w * 0.18f, h * 0.60f), strokeWidth = s.width, cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.18f, h * 0.60f), Offset(w * 0.18f, h * 0.40f), strokeWidth = s.width, cap = StrokeCap.Round)
    if (!muted) {
      drawArc(
        color = color,
        startAngle = -45f,
        sweepAngle = 90f,
        useCenter = false,
        topLeft = Offset(w * 0.56f, h * 0.30f),
        size = androidx.compose.ui.geometry.Size(w * 0.28f, h * 0.40f),
        style = s,
      )
    }
  }
}
