package com.example.antigravityremote.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.core.content.ContextCompat
import com.example.antigravityremote.data.VoiceCallController
import com.example.antigravityremote.ui.components.InlineVoiceDock
import com.example.antigravityremote.ui.components.VoicePickerDialog
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.antigravityremote.data.ArtifactContent
import com.example.antigravityremote.data.ArtifactSummary
import com.example.antigravityremote.data.BridgeClient
import com.example.antigravityremote.data.ComposerDraft
import com.example.antigravityremote.data.LocalImageAttachment
import com.example.antigravityremote.data.MediaEntry
import com.example.antigravityremote.data.PendingInteraction
import com.example.antigravityremote.data.PlanStep
import com.example.antigravityremote.data.QueuedMessage
import com.example.antigravityremote.data.RevertPreviewState
import com.example.antigravityremote.data.RunningTask
import com.example.antigravityremote.data.TaskErrorBanner
import com.example.antigravityremote.data.TranscriptStep
import com.example.antigravityremote.data.readCompressedImageAttachment
import com.example.antigravityremote.ui.RemoteUiState
import com.example.antigravityremote.ui.components.AddContextSheet
import com.example.antigravityremote.ui.components.AntigravityComposer
import com.example.antigravityremote.ui.components.FileTypeIcon
import com.example.antigravityremote.ui.components.MarkdownText
import com.example.antigravityremote.ui.components.appendComposerToken
import com.example.antigravityremote.ui.components.detectFileIconKind
import com.example.antigravityremote.ui.components.formatRelativeTime
import com.example.antigravityremote.ui.theme.AgyAmber
import com.example.antigravityremote.ui.theme.AgyBg
import com.example.antigravityremote.ui.theme.AgyBlue
import com.example.antigravityremote.ui.theme.AgyBorder
import com.example.antigravityremote.ui.theme.AgyGreen
import com.example.antigravityremote.ui.theme.AgyMuted
import com.example.antigravityremote.ui.theme.AgyRed
import com.example.antigravityremote.ui.theme.AgySurface
import com.example.antigravityremote.ui.theme.AgySurfaceAlt
import com.example.antigravityremote.ui.theme.AgyText

internal sealed interface GroupEntry {
  val key: String

  data class ToolRow(
    val stepIndex: Int,
    val subIndex: Int,
    val verb: String,
    val target: String,
    val command: String = "",
    val output: String = "",
    val expandable: Boolean = false,
    val startedEpochMs: Long? = null,
    val isLiveCommand: Boolean = false,
    val bgTaskId: String = "",
    val added: Int = 0,
    val removed: Int = 0,
    val path: String = "",
    val diff: String = "",
  ) : GroupEntry {
    override val key = "tool-$stepIndex-$subIndex"
  }

  data class Checklist(
    val stepIndex: Int,
    val steps: List<PlanStep>,
  ) : GroupEntry {
    override val key = "chk-$stepIndex"
  }

  data class SystemNotice(
    val stepIndex: Int,
    val headline: String,
    val fullText: String,
  ) : GroupEntry {
    override val key = "sys-$stepIndex"
  }

  data class ThoughtRow(
    val stepIndex: Int,
    val thinking: String,
    val durationMs: Long = 0L,
    val startedEpochMs: Long? = null,
    val isLiveThinking: Boolean = false,
  ) : GroupEntry {
    override val key = "thought-$stepIndex"
  }
}

internal sealed interface ChatItem {
  val key: String

  data class Message(val step: TranscriptStep) : ChatItem {
    override val key = "msg-${step.index}-${step.source}"
  }

  data class ThinkingBlock(val step: TranscriptStep) : ChatItem {
    override val key = "think-${step.index}"
  }

  data class WorkedGroup(
    val groupId: Int,
    val entries: List<GroupEntry>,
    val durationLabel: String,
    val checklistBadge: String,
    val isLiveTrailing: Boolean,
    val focusLabel: String = "",
    val focusStartMs: Long? = null,
  ) : ChatItem {
    override val key = "wg-$groupId"
  }

  data class ChangedFile(
    val name: String,
    val path: String = "",
    val added: Int = 0,
    val removed: Int = 0,
    val diff: String = "",
  )

  data class FilesChangedCard(
    val cardId: Int,
    val files: List<String>,
    val addedLines: Int = 0,
    val removedLines: Int = 0,
    val fileChanges: List<ChangedFile> = files.map { ChangedFile(name = it) },
  ) : ChatItem {
    override val key = "files-$cardId"
  }

  data class ErrorNotice(val step: TranscriptStep) : ChatItem {
    override val key = "err-${step.index}"
  }
}

internal data class TimelineResult(
  val items: List<ChatItem>,
  val runningBgTaskCount: Int,
  val activeTurnPlanSteps: List<PlanStep> = emptyList(),
)

private fun parseIsoEpochMs(raw: String): Long? {
  val trimmed = raw.trim()
  if (trimmed.length < 19) return null
  return try {
    val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
    fmt.timeZone = TimeZone.getTimeZone("UTC")
    fmt.parse(trimmed.substring(0, 19))?.time
  } catch (_: Exception) {
    null
  }
}

private fun formatWorkedDuration(startMs: Long?, endMs: Long?): String {
  if (startMs == null || endMs == null) return "Worked"
  val secs = ((endMs - startMs) / 1000L).coerceAtLeast(1L)
  return when {
    secs < 60L -> "Worked for ${secs}s"
    secs < 3600L -> "Worked for ${secs / 60L}m"
    else -> "Worked for ${secs / 3600L}h"
  }
}

private fun isUserFollowUpSystem(text: String): Boolean {
  val trimmed = text.trim()
  if (trimmed.startsWith("Follow-up:", ignoreCase = true)) return true
  val match = Regex("content=([^\\n<]+)").find(trimmed) ?: return false
  val inner = match.groupValues[1].trim()
  return !inner.startsWith("Task id ", ignoreCase = true) &&
    !inner.startsWith("Background command", ignoreCase = true) &&
    !inner.startsWith("Command exited", ignoreCase = true)
}

private fun looksLikeSynthesizedToolText(
  text: String,
  tools: List<com.example.antigravityremote.data.ToolEntry>,
): Boolean {
  val trimmed = text.trim()
  if (trimmed.isEmpty()) return true
  if (trimmed.contains("\n")) return false
  val parts = trimmed.split(";").map { it.trim() }.filter { it.isNotEmpty() }
  if (parts.isEmpty()) return true
  val toolNames = tools.map { it.name.lowercase() }.toSet()
  return parts.all { part ->
    val head = part.substringBefore(":").substringBefore(" ").trim().lowercase()
    head in toolNames
  }
}

private fun shortenTarget(raw: String, isCommand: Boolean): String {
  val trimmed = raw.trim()
  if (trimmed.isEmpty() || isCommand) return trimmed
  val lastSep = maxOf(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'))
  return if (lastSep >= 0 && lastSep < trimmed.length - 1 && !trimmed.contains("://")) {
    trimmed.substring(lastSep + 1)
  } else {
    trimmed
  }
}

private fun mapToolVerbAndExpandable(name: String): Pair<String, Boolean> {
  return when (name.lowercase()) {
    "read_file", "view_file", "view_file_outline", "view_code_item" -> "Analyzed" to false
    "edit_file", "replace_file_content", "multi_replace_file_content" -> "Edited" to false
    "write_file", "write_to_file" -> "Created" to false
    "run_command" -> "Ran" to true
    "command_status", "send_command_input", "read_terminal" -> "Checked" to true
    "find_by_name", "grep_search", "list_dir" -> "Searched" to false
    "search_web", "read_url_content" -> "Searched" to false
    else -> name.replace('_', ' ').replaceFirstChar { it.uppercase() } to false
  }
}

private fun deriveToolFocusLabel(toolName: String, target: String): String {
  val cleanTarget = target.substringBefore(" #L").trim()
  return when (toolName.lowercase()) {
    "read_file", "view_file", "view_file_outline", "view_code_item" ->
      if (cleanTarget.isNotBlank()) "Reading $cleanTarget" else "Reading files"
    "edit_file", "replace_file_content", "multi_replace_file_content" ->
      if (cleanTarget.isNotBlank()) "Editing $cleanTarget" else "Editing files"
    "write_file", "write_to_file" ->
      if (cleanTarget.isNotBlank()) "Creating $cleanTarget" else "Creating files"
    "run_command" ->
      if (cleanTarget.isNotBlank()) "Running $cleanTarget" else "Running command"
    "command_status", "send_command_input", "read_terminal" ->
      if (cleanTarget.isNotBlank()) "Checking $cleanTarget" else "Checking command"
    "find_by_name", "grep_search", "list_dir", "search_web", "read_url_content" ->
      if (cleanTarget.isNotBlank()) "Searching $cleanTarget" else "Searching"
    else -> {
      val verb = toolName.replace('_', ' ').replaceFirstChar { it.uppercase() }
      if (cleanTarget.isNotBlank()) "$verb $cleanTarget" else verb
    }
  }
}

internal fun buildTimeline(
  steps: List<TranscriptStep>,
  isRunning: Boolean,
  runningTaskIds: Set<String> = emptySet(),
): TimelineResult {
  val items = mutableListOf<ChatItem>()
  val groupEntries = mutableListOf<GroupEntry>()
  val turnChangedFiles = linkedMapOf<String, ChatItem.ChangedFile>()
  var turnAddedLines = 0
  var turnRemovedLines = 0
  val taskIdToSummary = mutableMapOf<String, String>()
  val activeBgTasks = linkedSetOf<String>()
  var turnPlanSteps: List<PlanStep> = emptyList()

  var groupSeq = 0
  var groupStartMs: Long? = null
  var groupEndMs: Long? = null
  var groupFocusLabel = ""
  var groupFocusStartMs: Long? = null
  var lastToolWasCommand = false
  var lastCommandEntryIdx = -1
  var lastChecklistEntryIdx = -1

  fun recordGroupTime(step: TranscriptStep) {
    val ms = parseIsoEpochMs(step.createdAt) ?: return
    if (groupStartMs == null) groupStartMs = ms
    groupEndMs = ms
  }

  fun flushGroup(endOverrideMs: Long?, isLiveTrailing: Boolean) {
    if (groupEntries.isEmpty()) {
      groupStartMs = null
      groupEndMs = null
      groupFocusLabel = ""
      groupFocusStartMs = null
      lastToolWasCommand = false
      lastCommandEntryIdx = -1
      lastChecklistEntryIdx = -1
      return
    }
    val resolvedEntries = groupEntries.mapIndexed { idx, entry ->
      if (entry is GroupEntry.ToolRow && entry.verb == "Ran") {
        val bgRunning = entry.bgTaskId.isNotEmpty() &&
          (runningTaskIds.contains(entry.bgTaskId) || activeBgTasks.contains(entry.bgTaskId))
        val unreturnedLast = isLiveTrailing && idx == groupEntries.lastIndex && entry.output.isBlank()
        if ((isLiveTrailing && unreturnedLast) || bgRunning) {
          entry.copy(isLiveCommand = true)
        } else {
          entry
        }
      } else {
        entry
      }
    }
    val lastChecklist = resolvedEntries.filterIsInstance<GroupEntry.Checklist>().lastOrNull()
    val badge = if (lastChecklist != null && lastChecklist.steps.isNotEmpty()) {
      val done = lastChecklist.steps.count {
        val s = it.status.lowercase()
        s == "done" || s == "completed"
      }
      "$done/${lastChecklist.steps.size} steps"
    } else {
      ""
    }
    val effectiveEnd = endOverrideMs ?: groupEndMs
    items.add(
      ChatItem.WorkedGroup(
        groupId = groupSeq++,
        entries = resolvedEntries,
        durationLabel = formatWorkedDuration(groupStartMs, effectiveEnd),
        checklistBadge = badge,
        isLiveTrailing = isLiveTrailing,
        focusLabel = groupFocusLabel,
        focusStartMs = groupStartMs ?: groupFocusStartMs,
      ),
    )
    groupEntries.clear()
    groupStartMs = null
    groupEndMs = null
    groupFocusLabel = ""
    groupFocusStartMs = null
    lastToolWasCommand = false
    lastCommandEntryIdx = -1
    lastChecklistEntryIdx = -1
  }

  fun flushChangedFiles(cardId: Int, onlyWhenFinished: Boolean = false) {
    if (onlyWhenFinished && isRunning) return
    if (turnChangedFiles.isNotEmpty()) {
      val list = turnChangedFiles.values.toList()
      items.add(
        ChatItem.FilesChangedCard(
          cardId = cardId,
          files = list.map { it.name },
          addedLines = turnAddedLines,
          removedLines = turnRemovedLines,
          fileChanges = list,
        ),
      )
      turnChangedFiles.clear()
      turnAddedLines = 0
      turnRemovedLines = 0
    }
  }

  for (step in steps) {
    val srcUpper = step.source.uppercase()
    val typeUpper = step.type.uppercase()
    val isNoticeText = step.text.trimStart().startsWith("[Notice]", ignoreCase = true)
    val isUser = !isNoticeText && srcUpper.contains("USER")
    val isSystem = srcUpper == "SYSTEM" || isNoticeText

    if (isUser) {
      flushGroup(endOverrideMs = null, isLiveTrailing = false)
      flushChangedFiles(cardId = step.index)
      turnPlanSteps = emptyList()
      items.add(ChatItem.Message(step))
      continue
    }

    if (typeUpper.contains("ERROR") && step.text.isNotBlank()) {
      flushGroup(endOverrideMs = parseIsoEpochMs(step.createdAt), isLiveTrailing = false)
      items.add(ChatItem.ErrorNotice(step))
      continue
    }

    if (isSystem) {
      if (!isNoticeText && isUserFollowUpSystem(step.text)) {
        flushGroup(endOverrideMs = null, isLiveTrailing = false)
        flushChangedFiles(cardId = step.index)
        turnPlanSteps = emptyList()
        items.add(ChatItem.Message(step))
      } else if (step.text.isNotBlank()) {
        recordGroupTime(step)
        lastToolWasCommand = false
        lastCommandEntryIdx = -1
        val cleaned = cleanSystemNoticeText(step.text)
        val finishedMatch = Regex("""Task id "([^"]+)" finished""").find(cleaned)
        val tid = finishedMatch?.groupValues?.getOrNull(1)
        val headline = if (tid != null) {
          activeBgTasks.remove(tid)
          val summary = taskIdToSummary[tid]
          if (!summary.isNullOrBlank()) "$summary finished" else "Background task finished"
        } else {
          cleaned.lineSequence().firstOrNull().orEmpty()
        }
        if (headline.isNotBlank()) {
          groupEntries.add(GroupEntry.SystemNotice(step.index, headline, cleaned))
        }
      }
      continue
    }

    if (typeUpper == "GENERIC" && step.tools.isEmpty()) {
      recordGroupTime(step)
      if (lastToolWasCommand && lastCommandEntryIdx >= 0) {
        val prev = groupEntries[lastCommandEntryIdx] as? GroupEntry.ToolRow
        val cleanedOut = step.text.trim()
        if (prev != null && cleanedOut.isNotEmpty() && cleanedOut != "OK") {
          val bgMatch = Regex("""background task with task id:\s*([^\s\n]+)""", RegexOption.IGNORE_CASE).find(cleanedOut)
          val tid = bgMatch?.groupValues?.getOrNull(1).orEmpty()
          if (tid.isNotEmpty()) {
            taskIdToSummary[tid] = prev.target
            activeBgTasks.add(tid)
          }
          val merged = if (prev.output.isBlank()) cleanedOut else "${prev.output}\n$cleanedOut"
          groupEntries[lastCommandEntryIdx] = prev.copy(
            output = merged.take(4000),
            bgTaskId = tid.ifEmpty { prev.bgTaskId },
          )
        }
      }
      lastToolWasCommand = false
      continue
    }

    lastToolWasCommand = false
    lastCommandEntryIdx = -1

    val hasThinking = step.thinking.isNotBlank()
    val hasVisibleActivity = hasThinking || step.checklist.isNotEmpty() || step.tools.any { t ->
      val n = t.name.lowercase()
      n != "update_steps" && n != "update_focus"
    }
    if (hasVisibleActivity || step.tools.isNotEmpty()) {
      recordGroupTime(step)
    }

    if (step.checklist.isNotEmpty()) {
      turnPlanSteps = step.checklist
      val entry = GroupEntry.Checklist(step.index, step.checklist)
      if (lastChecklistEntryIdx >= 0) {
        groupEntries[lastChecklistEntryIdx] = entry
      } else {
        lastChecklistEntryIdx = groupEntries.size
        groupEntries.add(entry)
      }
    }

    val stepStartMs = parseIsoEpochMs(step.createdAt)
    val stepFocus = step.tools.lastOrNull { it.name.equals("update_focus", ignoreCase = true) }?.detail.orEmpty()
    if (stepFocus.isNotBlank() && stepFocus != groupFocusLabel) {
      groupFocusLabel = stepFocus
      groupFocusStartMs = stepStartMs
    }

    val visibleTools = step.tools.filterNot { t ->
      val n = t.name.lowercase()
      n == "update_steps" || n == "update_focus"
    }
    val hasInteractive = step.questions.isNotEmpty() || step.permissions.isNotEmpty()
    val hasProse = step.text.isNotBlank() &&
      (step.tools.isEmpty() || !looksLikeSynthesizedToolText(step.text, step.tools))
    val isLiveStepThinking = isRunning && hasThinking &&
      visibleTools.isEmpty() && !hasProse &&
      (step.status.equals("GENERATING", ignoreCase = true) || step.index == steps.lastOrNull()?.index)
    val putThinkingInGroup = hasThinking && (visibleTools.isNotEmpty() || !hasProse && !hasInteractive)
    if (putThinkingInGroup) {
      groupEntries.add(
        GroupEntry.ThoughtRow(
          stepIndex = step.index,
          thinking = step.thinking,
          durationMs = step.thinkingDurationMs,
          startedEpochMs = stepStartMs,
          isLiveThinking = isLiveStepThinking,
        )
      )
      if (stepFocus.isBlank() && (groupFocusLabel.isBlank() || visibleTools.isEmpty())) {
        groupFocusLabel = "Thinking"
        if (groupFocusStartMs == null) groupFocusStartMs = stepStartMs
      }
    }

    visibleTools.forEachIndexed { idx, tool ->
      val (verb, expandable) = mapToolVerbAndExpandable(tool.name)
      val isCmd = tool.name.lowercase() == "run_command"
      val target = shortenTarget(
        tool.detail.ifBlank { tool.command.lineSequence().firstOrNull().orEmpty() },
        isCommand = isCmd || verb == "Checked",
      )
      if (verb == "Edited" || verb == "Created") {
        val cleanName = target.substringBefore(" #L").trim()
        if (cleanName.isNotBlank()) {
          val prev = turnChangedFiles[cleanName]
          val mergedDiff = listOf(prev?.diff.orEmpty(), tool.diff)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
          turnChangedFiles[cleanName] = ChatItem.ChangedFile(
            name = cleanName,
            path = tool.path.ifBlank { prev?.path.orEmpty() },
            added = (prev?.added ?: 0) + tool.added,
            removed = (prev?.removed ?: 0) + tool.removed,
            diff = mergedDiff,
          )
        }
        turnAddedLines += tool.added
        turnRemovedLines += tool.removed
      }
      val row = GroupEntry.ToolRow(
        stepIndex = step.index,
        subIndex = idx,
        verb = verb,
        target = target,
        command = tool.command,
        expandable = expandable,
        startedEpochMs = stepStartMs,
        added = tool.added,
        removed = tool.removed,
        path = tool.path,
        diff = tool.diff,
      )
      groupEntries.add(row)
      if (stepFocus.isBlank()) {
        val derivedFocus = deriveToolFocusLabel(tool.name, target)
        if (derivedFocus.isNotBlank()) {
          groupFocusLabel = derivedFocus
          if (groupFocusStartMs == null) groupFocusStartMs = stepStartMs
        }
      }
      if (isCmd) {
        lastToolWasCommand = true
        lastCommandEntryIdx = groupEntries.lastIndex
      } else {
        lastToolWasCommand = false
        lastCommandEntryIdx = -1
      }
    }

    if (hasInteractive || hasProse) {
      flushGroup(endOverrideMs = parseIsoEpochMs(step.createdAt), isLiveTrailing = false)
      if (hasThinking && !putThinkingInGroup) {
        items.add(ChatItem.ThinkingBlock(step))
      }
      items.add(ChatItem.Message(step))
    }
  }

  flushGroup(endOverrideMs = null, isLiveTrailing = isRunning)
  flushChangedFiles(cardId = Int.MAX_VALUE, onlyWhenFinished = true)

  val hasIncompleteTurnPlan = turnPlanSteps.any {
    val s = it.status.lowercase()
    s != "done" && s != "completed"
  }
  return TimelineResult(
    items = items,
    runningBgTaskCount = if (isRunning) activeBgTasks.size else 0,
    activeTurnPlanSteps = if (isRunning && hasIncompleteTurnPlan) turnPlanSteps else emptyList(),
  )
}

internal fun uniqueChatKeys(items: List<ChatItem>): List<String> {
  val counts = HashMap<String, Int>(items.size)
  return items.map { item ->
    val seen = counts[item.key] ?: 0
    counts[item.key] = seen + 1
    if (seen == 0) item.key else "${item.key}#$seen"
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskDetailScreen(
  state: RemoteUiState,
  onBack: () -> Unit,
  onRefresh: () -> Unit,
  onModelChange: (String) -> Unit,
  onPermissionModeChange: (String) -> Unit = {},
  onVoiceChange: (String) -> Unit = {},
  onSendReply: (String, List<LocalImageAttachment>, () -> Unit) -> Unit,
  onAbort: () -> Unit,
  onSendQueuedNow: (String) -> Unit,
  onEditQueuedMessage: (String, String) -> Unit,
  onDeleteQueuedMessage: (String) -> Unit,
  onSubmitOption: (PendingInteraction, String) -> Unit,
  onSubmitMulti: (PendingInteraction, List<List<String>>) -> Unit,
  onSkipInteraction: (PendingInteraction) -> Unit,
  onSubmitPermission: (PendingInteraction, Boolean, String) -> Unit,
  onSubmitRunCommand: (PendingInteraction, Boolean) -> Unit,
  onOpenArtifact: (String) -> Unit,
  onCloseArtifact: () -> Unit,
  onClearError: () -> Unit = {},
  onRequestRevert: (TranscriptStep) -> Unit = {},
  onConfirmRevert: (Int, Boolean) -> Unit = { _, _ -> },
  onDismissRevert: () -> Unit = {},
  onLoadDraft: suspend (String) -> ComposerDraft = { ComposerDraft() },
  onSaveDraft: (String, String, List<LocalImageAttachment>) -> Unit = { _, _, _ -> },
  onOpenTerminal: () -> Unit = {},
) {
  val task = state.selectedTask
  val currentTaskId = state.selectedTaskId.orEmpty()
  var replyText by remember { mutableStateOf("") }
  val attachments = remember { mutableStateListOf<LocalImageAttachment>() }
  var draftLoaded by remember(currentTaskId) { mutableStateOf(false) }
  LaunchedEffect(currentTaskId) {
    if (currentTaskId.isNotBlank()) {
      val draft = onLoadDraft(currentTaskId)
      replyText = draft.text
      attachments.clear()
      attachments.addAll(draft.attachments)
      draftLoaded = true
    } else {
      draftLoaded = false
    }
  }
  LaunchedEffect(currentTaskId, draftLoaded, replyText, attachments.toList()) {
    if (currentTaskId.isNotBlank() && draftLoaded) {
      onSaveDraft(currentTaskId, replyText, attachments.toList())
    }
  }
  var editingQueued by remember { mutableStateOf<QueuedMessage?>(null) }
  var editingQueuedText by remember { mutableStateOf("") }
  var showMenu by remember { mutableStateOf(false) }
  var showPlusMenu by remember { mutableStateOf(false) }
  var showFilesSheet by remember { mutableStateOf(false) }
  var openModelSheetNonce by remember { mutableIntStateOf(0) }
  var dismissedErrorKey by remember { mutableStateOf("") }
  LaunchedEffect(state.revertedDraftNonce) {
    if (state.revertedDraftNonce > 0 && state.revertedDraftText.isNotBlank()) {
      replyText = state.revertedDraftText
    }
  }
  var previewMedia by remember { mutableStateOf<MediaEntry?>(null) }
  var activeDiffFile by remember { mutableStateOf<ChatItem.ChangedFile?>(null) }
  val listState = rememberLazyListState()
  val context = LocalContext.current
  val focusManager = LocalFocusManager.current
  LaunchedEffect(state.revertPreview != null) {
    if (state.revertPreview != null) focusManager.clearFocus()
  }
  val scope = rememberCoroutineScope()
  val voiceCall = remember(context, scope) { VoiceCallController(context.applicationContext, scope) }
  var showVoicePicker by remember { mutableStateOf(false) }
  var startVoiceAfterPick by remember { mutableStateOf(false) }
  var pendingVoiceToStart by remember { mutableStateOf(state.selectedVoice) }
  val voiceCallPermLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) { granted ->
    val tid = state.selectedTaskId
    if (granted && !tid.isNullOrBlank() && state.serverUrl.isNotBlank()) {
      voiceCall.start(state.serverUrl, state.token, tid, pendingVoiceToStart)
    } else if (!granted) {
      Toast.makeText(context, "Microphone permission is required for Voice Mode", Toast.LENGTH_SHORT).show()
    }
  }
  fun launchVoiceCall(voice: String) {
    val tid = state.selectedTaskId ?: return
    if (state.serverUrl.isBlank()) return
    pendingVoiceToStart = voice
    val hasPerm = ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED
    if (hasPerm) {
      voiceCall.start(state.serverUrl, state.token, tid, voice)
    } else {
      voiceCallPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
  }
  DisposableEffect(voiceCall) {
    onDispose {
      voiceCall.endCall()
    }
  }
  LaunchedEffect(state.selectedTaskId) {
    val tid = state.selectedTaskId
    if (voiceCall.isCallOpen && tid != null && voiceCall.activeTaskId.isNotBlank() && voiceCall.activeTaskId != tid) {
      voiceCall.endCall()
    }
  }
  val photoPicker = rememberLauncherForActivityResult(
    ActivityResultContracts.PickMultipleVisualMedia(4),
  ) { uris ->
    if (uris.isNotEmpty()) {
      scope.launch {
        val loaded = withContext(Dispatchers.IO) {
          uris.mapNotNull { readCompressedImageAttachment(context, it) }
        }
        for (item in loaded) {
          if (attachments.size < 4) attachments.add(item)
        }
      }
    }
  }

  val steps = task?.steps ?: emptyList()
  val isRunning = task?.summary?.status == "running"
  val runningTasks = task?.runningTasks ?: emptyList()
  val runningTaskIds = remember(runningTasks) { runningTasks.map { it.id }.toSet() }
  val timeline = remember(steps, isRunning, runningTaskIds) {
    buildTimeline(steps, isRunning, runningTaskIds)
  }
  val hasLiveWorkedGroup = timeline.items.any { it is ChatItem.WorkedGroup && it.isLiveTrailing }
  val trailingHasChecklist = (timeline.items.lastOrNull { it is ChatItem.WorkedGroup } as? ChatItem.WorkedGroup)
    ?.let { wg -> wg.isLiveTrailing && wg.entries.any { it is GroupEntry.Checklist } } == true
  val activePlanSteps = if (isRunning && !trailingHasChecklist) timeline.activeTurnPlanSteps else emptyList()
  val showFloatingPlanCard = activePlanSteps.isNotEmpty() && !hasLiveWorkedGroup
  val chatItems = timeline.items
  val chatItemKeys = remember(chatItems) { uniqueChatKeys(chatItems) }
  var nowEpochMs by remember { mutableStateOf(System.currentTimeMillis()) }
  LaunchedEffect(isRunning) {
    if (isRunning) {
      while (true) {
        nowEpochMs = System.currentTimeMillis()
        delay(1000L)
      }
    }
  }
  val totalTimelineCount = chatItems.size +
    (if (showFloatingPlanCard) 1 else 0) +
    (if (isRunning) 1 else 0) +
    (if (runningTasks.isNotEmpty()) 1 else 0)
  val lastStepKey = steps.lastOrNull()?.let { "${it.index}:${it.text.length}:${it.thinking.length}:${it.checklist.size}" } ?: ""

  var handledScrollNonce by remember(state.selectedTaskId) { mutableIntStateOf(0) }

  LaunchedEffect(task?.summary?.id, totalTimelineCount, lastStepKey, state.scrollNonce) {
    if (totalTimelineCount > 0) {
      val forceScroll = state.scrollNonce != handledScrollNonce
      if (forceScroll) {
        handledScrollNonce = state.scrollNonce
      }
      val layout = listState.layoutInfo
      val lastVisibleIdx = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
      val nearBottom = !listState.canScrollForward ||
        layout.totalItemsCount == 0 ||
        lastVisibleIdx >= (layout.totalItemsCount - 3).coerceAtLeast(0)
      if (nearBottom || forceScroll) {
        listState.scrollToItem(totalTimelineCount - 1)
      }
    }
  }

  Scaffold(
    containerColor = AgyBg,
    modifier = Modifier
      .fillMaxSize()
      .imePadding()
      .navigationBarsPadding(),
    topBar = {
      Column {
        Surface(color = AgyBg, modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .statusBarsPadding()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "‹",
              color = AgyText,
              fontSize = 26.sp,
              modifier = Modifier.clickable(onClick = onBack).padding(horizontal = 6.dp),
            )
            val fallbackTitle = state.tasks.firstOrNull { it.id == state.selectedTaskId }?.title?.takeIf { it.isNotBlank() }
            Text(
              text = task?.summary?.title?.ifBlank { task.summary.id } ?: fallbackTitle ?: "Loading…",
              color = AgyText,
              fontSize = 15.sp,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (task != null && state.serverUrl.isNotBlank()) {
                Surface(
                  color = if (voiceCall.isCallOpen) Color(0xFF1F3B2C) else AgySurface,
                  border = BorderStroke(1.dp, if (voiceCall.isCallOpen) AgyGreen.copy(alpha = 0.6f) else AgyBorder),
                  shape = CircleShape,
                  modifier = Modifier
                    .size(32.dp)
                    .clickable {
                      if (voiceCall.isCallOpen) {
                        voiceCall.endCall()
                      } else if (!state.hasChosenVoice) {
                        startVoiceAfterPick = true
                        showVoicePicker = true
                      } else {
                        launchVoiceCall(state.selectedVoice)
                      }
                    },
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    VoiceWaveformVectorIcon(
                      color = if (voiceCall.isCallOpen) AgyGreen else AgyText.copy(alpha = 0.9f),
                      modifier = Modifier.size(16.dp),
                    )
                  }
                }
              }
              Box {
                Text(
                  text = "•••",
                  color = AgyText,
                  fontSize = 15.sp,
                  modifier = Modifier.clickable { showMenu = true }.padding(horizontal = 6.dp, vertical = 4.dp),
                )
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuItem(
                  text = { Text("Files (${task?.artifacts?.size ?: 0})") },
                  onClick = {
                    showMenu = false
                    showFilesSheet = true
                  },
                )
                  DropdownMenuItem(
                    text = { Text("Voice (${state.selectedVoice})") },
                    onClick = {
                      showMenu = false
                      startVoiceAfterPick = false
                      showVoicePicker = true
                    },
                  )
                  DropdownMenuItem(
                    text = { Text("Open Terminal") },
                    onClick = {
                      showMenu = false
                      onOpenTerminal()
                    },
                  )
                  DropdownMenuItem(
                    text = { Text("Refresh") },
                    onClick = {
                      showMenu = false
                      onRefresh()
                    },
                  )
                }
              }
            }
          }
        }
        HorizontalDivider(color = AgyBorder, thickness = 1.dp)
      }
    },
  ) { padding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding),
    ) {
      if (state.errorBanner.isNotBlank()) {
        Surface(color = AgyRed.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = state.errorBanner,
              color = AgyRed,
              fontSize = 12.sp,
              modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Text(
              text = "✕",
              color = AgyRed,
              fontSize = 13.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier
                .clickable { onClearError() }
                .padding(horizontal = 4.dp, vertical = 2.dp),
            )
          }
        }
      }

      if (task == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(color = AgyText)
        }
        return@Column
      }

      val showScrollToBottom by remember {
        derivedStateOf { listState.canScrollForward && totalTimelineCount > 0 }
      }
      Box(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth(),
      ) {
        LazyColumn(
          state = listState,
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          if (chatItems.isEmpty() && !isRunning && runningTasks.isEmpty()) {
            item {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(32.dp),
                contentAlignment = Alignment.Center,
              ) {
                Text("Waiting for response…", color = AgyMuted)
              }
            }
          } else {
            itemsIndexed(chatItems, key = { idx, _ -> chatItemKeys[idx] }) { _, item ->
              when (item) {
                is ChatItem.Message -> ChatMessageBlock(
                  step = item.step,
                  relativeAge = formatRelativeTime(task.summary.modifiedAt, suffixAgo = true),
                  serverUrl = state.serverUrl,
                  token = state.token,
                  taskId = task.summary.id,
                  canRevert = !isRunning && (steps.lastOrNull()?.index ?: -1) > item.step.index,
                  onOpenMedia = { previewMedia = it },
                  onRequestRevert = {
                    val cleanText = if (item.step.source.uppercase() == "SYSTEM") {
                      cleanSystemText(item.step.text)
                    } else {
                      item.step.text
                    }
                    onRequestRevert(item.step.copy(text = cleanText))
                  },
                )
                is ChatItem.WorkedGroup -> WorkedGroupSection(
                  group = item,
                  nowEpochMs = nowEpochMs,
                  livePlanSteps = if (item.isLiveTrailing) activePlanSteps else emptyList(),
                  onOpenFileDiff = { activeDiffFile = it },
                )
                is ChatItem.FilesChangedCard -> FilesChangedSummaryCard(
                  card = item,
                  onOpenFileDiff = { activeDiffFile = it },
                )
                is ChatItem.ThinkingBlock -> ThoughtAccordionRow(
                  stepIndex = item.step.index,
                  thinking = item.step.thinking,
                  durationMs = item.step.thinkingDurationMs,
                  startedEpochMs = parseIsoEpochMs(item.step.createdAt),
                  isLiveThinking = false,
                  nowEpochMs = nowEpochMs,
                )
                is ChatItem.ErrorNotice -> ErrorStepBlock(step = item.step)
              }
            }
            if (showFloatingPlanCard) {
              item(key = "live-plan-card") {
                InlineChecklistCard(activePlanSteps)
              }
            }
            if (isRunning) {
              item(key = "working-status") {
                Text(
                  text = "Working",
                  color = AgyMuted,
                  fontSize = 13.5.sp,
                  modifier = Modifier.padding(top = 2.dp),
                )
              }
            }
            if (runningTasks.isNotEmpty()) {
              item(key = "running-tasks-status") {
                RunningTasksStatusRow(runningTasks)
              }
            }
          }
        }

        androidx.compose.animation.AnimatedVisibility(
          visible = showScrollToBottom,
          enter = fadeIn(),
          exit = fadeOut(),
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 16.dp, bottom = 12.dp),
        ) {
          Surface(
            color = AgySurface,
            border = BorderStroke(1.dp, AgyBorder),
            shape = CircleShape,
            shadowElevation = 6.dp,
            modifier = Modifier
              .size(40.dp)
              .clickable {
                scope.launch {
                  val target = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                  listState.animateScrollToItem(target)
                }
              },
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = "↓",
                color = AgyText,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
        }
      }

      if (task.pendingInteractions.isNotEmpty()) {
        PendingActionBox(
          interactions = task.pendingInteractions,
          isBusy = state.isBusy,
          onSubmitOption = onSubmitOption,
          onSubmitMulti = onSubmitMulti,
          onSkip = onSkipInteraction,
          onSubmitPermission = onSubmitPermission,
          onSubmitRunCommand = onSubmitRunCommand,
        )
      }

      if (task.queuedMessages.isNotEmpty()) {
        QueuedMessagesBar(
          items = task.queuedMessages,
          isBusy = state.isBusy,
          onSendNow = onSendQueuedNow,
          onEdit = { item ->
            editingQueued = item
            editingQueuedText = item.content
          },
          onDelete = onDeleteQueuedMessage,
        )
      }

      val latestErr = task.latestError
      val latestErrKey = latestErr?.let { "${task.summary.id}:${it.stepIndex}" } ?: ""
      if (latestErr != null && !isRunning && latestErrKey != dismissedErrorKey) {
        LatestErrorBannerCard(
          error = latestErr,
          onSeeUsage = { openModelSheetNonce++ },
          onPurchaseCredits = {
            runCatching {
              context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://one.google.com/ai"))
              )
            }
          },
          onDismiss = { dismissedErrorKey = latestErrKey },
        )
      }

      if (voiceCall.isCallOpen) {
        InlineVoiceDock(
          controller = voiceCall,
          voiceName = voiceCall.activeVoice.ifBlank { state.selectedVoice },
          onOpenVoicePicker = {
            startVoiceAfterPick = false
            showVoicePicker = true
          },
          onEndCall = { voiceCall.endCall() },
        )
      }

      val hasWaitingAsk = task.pendingInteractions.any { it.kind == "askQuestion" }
      val composerRunning = isRunning || task.summary.status == "waiting"
      Box(modifier = Modifier.fillMaxWidth()) {
        AntigravityComposer(
          text = replyText,
          onTextChange = { replyText = it },
          selectedModel = state.selectedModel,
          onModelChange = onModelChange,
          models = state.models,
          modelsCatalog = state.modelsCatalog,
          contextCatalog = state.contextCatalog,
          artifacts = task.artifacts,
          onPlusClick = { showPlusMenu = true },
          onSend = {
            val content = replyText
            val imgs = attachments.toList()
            onSendReply(content, imgs) {
              replyText = ""
              attachments.clear()
              if (currentTaskId.isNotBlank()) {
                onSaveDraft(currentTaskId, "", emptyList())
              }
            }
          },
          enabled = !state.isBusy,
          isRunning = composerRunning,
          onAbort = onAbort,
          openModelSheetNonce = openModelSheetNonce,
          cursorToEndNonce = state.revertedDraftNonce,
          attachments = attachments,
          onRemoveAttachment = { idx ->
            if (idx in attachments.indices) attachments.removeAt(idx)
          },
          voiceServerUrl = state.serverUrl,
          voiceToken = state.token,
          voiceCascadeId = task.summary.id,
          placeholder = if (hasWaitingAsk) {
            "Type custom answer to resolve…"
          } else if (composerRunning) {
            "Type to queue next message…"
          } else {
            "Ask anything, @ to mention, / for actions"
          },
        )
        if (showPlusMenu) {
          AddContextSheet(
            contextCatalog = state.contextCatalog,
            artifacts = task.artifacts,
            onUploadPhotos = {
              photoPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
              )
            },
            onInsertToken = { token ->
              replyText = appendComposerToken(replyText, token)
            },
            onOpenArtifacts = { showFilesSheet = true },
            onDismiss = { showPlusMenu = false },
          )
        }
      }
    }
  }

  if (showFilesSheet && task != null) {
    ModalBottomSheet(
      onDismissRequest = { showFilesSheet = false },
      containerColor = AgySurface,
    ) {
      Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("Files & Artifacts (${task.artifacts.size})", color = AgyText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Spacer(Modifier.height(10.dp))
        ArtifactsList(
          artifacts = task.artifacts,
          onOpenArtifact = { name ->
            showFilesSheet = false
            if (isImageFilename(name)) {
              previewMedia = MediaEntry(
                mimeType = "image/*",
                name = name.substringAfterLast('/'),
                path = name,
              )
            } else {
              onOpenArtifact(name)
            }
          },
          modifier = Modifier.heightIn(max = 360.dp).fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
      }
    }
  }

  previewMedia?.let { media ->
    if (task != null) {
      MediaPreviewDialog(
        media = media,
        serverUrl = state.serverUrl,
        token = state.token,
        taskId = task.summary.id,
        onDismiss = { previewMedia = null },
      )
    }
  }

  activeDiffFile?.let { file ->
    FileDiffDialog(file = file, onDismiss = { activeDiffFile = null })
  }

  state.activeArtifact?.let { artifact ->
    ArtifactDialog(artifact = artifact, onDismiss = onCloseArtifact)
  }

  state.revertPreview?.let { preview ->
    RevertPreviewDialog(
      preview = preview,
      isBusy = state.isBusy,
      onInspectFileDiff = { file ->
        activeDiffFile = ChatItem.ChangedFile(
          name = file.name,
          path = file.path,
          added = file.added,
          removed = file.removed,
          diff = file.diff,
        )
      },
      onConfirm = { conversationOnly -> onConfirmRevert(preview.stepIndex, conversationOnly) },
      onDismiss = onDismissRevert,
    )
  }

  if (showVoicePicker) {
    VoicePickerDialog(
      initialVoice = if (voiceCall.isCallOpen) voiceCall.activeVoice else state.selectedVoice,
      onSelectVoice = { chosen ->
        showVoicePicker = false
        val wasOpen = voiceCall.isCallOpen
        val shouldStart = startVoiceAfterPick || wasOpen
        startVoiceAfterPick = false
        onVoiceChange(chosen)
        if (shouldStart) {
          launchVoiceCall(chosen)
        }
      },
      onDismiss = {
        startVoiceAfterPick = false
        showVoicePicker = false
      },
    )
  }

  editingQueued?.let { item ->
    AlertDialog(
      onDismissRequest = { editingQueued = null },
      containerColor = AgySurface,
      title = { Text("Edit queued message", color = AgyText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
      text = {
        OutlinedTextField(
          value = editingQueuedText,
          onValueChange = { editingQueuedText = it },
          maxLines = 5,
          modifier = Modifier.fillMaxWidth(),
        )
      },
      confirmButton = {
        Button(
          onClick = {
            val updated = editingQueuedText.trim()
            if (updated.isNotEmpty()) {
              onEditQueuedMessage(item.id, updated)
              editingQueued = null
            }
          },
          enabled = editingQueuedText.isNotBlank(),
        ) {
          Text("Save")
        }
      },
      dismissButton = {
        TextButton(onClick = { editingQueued = null }) {
          Text("Cancel", color = AgyMuted)
        }
      },
    )
  }
}

@Composable
private fun QueuedMessagesBar(
  items: List<QueuedMessage>,
  isBusy: Boolean,
  onSendNow: (String) -> Unit,
  onEdit: (QueuedMessage) -> Unit,
  onDelete: (String) -> Unit,
) {
  var expanded by remember { mutableStateOf(true) }
  Surface(
    color = AgySurface,
    border = BorderStroke(1.dp, AgyBorder),
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 12.dp, vertical = 4.dp),
  ) {
    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clickable { expanded = !expanded },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(7.dp),
          modifier = Modifier.weight(1f),
        ) {
          Text("Queued Messages", color = AgyText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
          Text("${items.size}", color = AgyBlue, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
          Text(
            text = "Sends after agent finishes working",
            color = AgyMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(
          text = if (expanded) "⌄" else "›",
          color = AgyMuted,
          fontSize = 14.sp,
        )
      }

      if (expanded) {
        HorizontalDivider(color = AgyBorder, thickness = 1.dp)
        for (item in items) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier.weight(1f).padding(end = 10.dp),
            ) {
              if (item.imageCount > 0) {
                Text("🖼${item.imageCount}", color = AgyMuted, fontSize = 12.sp)
              }
              Text(
                text = item.content.ifBlank { "${item.imageCount} photo(s)" },
                color = AgyText.copy(alpha = 0.92f),
                fontSize = 13.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(
                text = "→",
                color = AgyMuted,
                fontSize = 16.sp,
                modifier = Modifier
                  .clickable(enabled = !isBusy) { onSendNow(item.id) }
                  .padding(2.dp),
              )
              Text(
                text = "✎",
                color = AgyMuted,
                fontSize = 15.sp,
                modifier = Modifier
                  .clickable(enabled = !isBusy) { onEdit(item) }
                  .padding(2.dp),
              )
              Text(
                text = "✕",
                color = AgyRed,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                  .clickable(enabled = !isBusy) { onDelete(item.id) }
                  .padding(2.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun WorkedGroupSection(
  group: ChatItem.WorkedGroup,
  nowEpochMs: Long,
  livePlanSteps: List<PlanStep> = emptyList(),
  onOpenFileDiff: (ChatItem.ChangedFile) -> Unit = {},
) {
  var expanded by remember(group.key, group.isLiveTrailing) { mutableStateOf(false) }
  val liveFocusElapsed = if (group.isLiveTrailing && group.focusStartMs != null) {
    val secs = ((nowEpochMs - group.focusStartMs) / 1000L).coerceAtLeast(0L)
    when {
      secs < 60L -> "${secs}s"
      secs < 3600L -> "${secs / 60L}m ${secs % 60L}s"
      else -> "${secs / 3600L}h ${(secs % 3600L) / 60L}m"
    }
  } else {
    ""
  }

  // Keep checklist visible outside the collapsible live focus drawer (matching PC layout).
  val groupChecklists = if (group.isLiveTrailing) {
    group.entries.filterIsInstance<GroupEntry.Checklist>()
  } else {
    emptyList()
  }
  val collapsibleEntries = if (group.isLiveTrailing) {
    group.entries.filterNot { it is GroupEntry.Checklist }
  } else {
    group.entries
  }

  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (group.isLiveTrailing) {
      for (chk in groupChecklists) {
        InlineChecklistCard(chk.steps)
      }
      if (livePlanSteps.isNotEmpty() && groupChecklists.isEmpty()) {
        InlineChecklistCard(livePlanSteps)
      }
    }

    if (!group.isLiveTrailing) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clickable { expanded = !expanded }
          .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "${group.durationLabel} ${if (expanded) "⌄" else "›"}",
          color = AgyMuted,
          fontSize = 13.sp,
        )
        if (group.checklistBadge.isNotBlank()) {
          Text(
            text = "◔ ${group.checklistBadge}",
            color = AgyMuted,
            fontSize = 13.sp,
          )
        }
      }
    } else if (collapsibleEntries.isNotEmpty()) {
      val liveTitle = group.focusLabel.ifBlank { "Working" }
      if (expanded) {
        Surface(
          color = AgySurface.copy(alpha = 0.7f),
          border = BorderStroke(1.dp, AgyBorder),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = false },
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = liveTitle,
              color = AgyMuted,
              fontSize = 13.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            if (liveFocusElapsed.isNotEmpty()) {
              Text(
                text = liveFocusElapsed,
                color = AgyMuted,
                fontSize = 12.5.sp,
              )
            }
            Text(
              text = "⌄",
              color = AgyMuted,
              fontSize = 13.5.sp,
            )
          }
        }
      } else {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { expanded = true }
            .padding(vertical = 4.dp, horizontal = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = liveTitle,
            color = AgyMuted,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (liveFocusElapsed.isNotEmpty()) {
            Text(
              text = liveFocusElapsed,
              color = AgyMuted,
              fontSize = 12.5.sp,
            )
          }
          Text(
            text = "›",
            color = AgyMuted,
            fontSize = 13.5.sp,
          )
        }
      }
    }

    if (expanded) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = if (group.isLiveTrailing) 4.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        for (entry in collapsibleEntries) {
          when (entry) {
            is GroupEntry.ToolRow -> ToolTimelineRow(entry, nowEpochMs, onOpenFileDiff)
            is GroupEntry.Checklist -> InlineChecklistCard(entry.steps)
            is GroupEntry.SystemNotice -> SystemNoticeRow(entry)
            is GroupEntry.ThoughtRow -> ThoughtAccordionRow(
              stepIndex = entry.stepIndex,
              thinking = entry.thinking,
              durationMs = entry.durationMs,
              startedEpochMs = entry.startedEpochMs,
              isLiveThinking = entry.isLiveThinking,
              nowEpochMs = nowEpochMs,
            )
          }
        }
      }
    }
  }
}

private fun formatThoughtLabel(
  durationMs: Long,
  startedEpochMs: Long?,
  isLiveThinking: Boolean,
  nowEpochMs: Long,
): String {
  if (isLiveThinking) {
    val liveSecs = if (startedEpochMs != null) ((nowEpochMs - startedEpochMs) / 1000L).coerceAtLeast(0L) else 0L
    return when {
      liveSecs <= 0L -> "Thinking"
      liveSecs < 60L -> "Thinking ${liveSecs}s"
      else -> "Thinking ${liveSecs / 60L}m ${liveSecs % 60L}s"
    }
  }
  val secs = (durationMs / 1000L)
  return when {
    secs <= 0L -> "Thought"
    secs < 60L -> "Thought for ${secs}s"
    else -> "Thought for ${secs / 60L}m ${secs % 60L}s"
  }
}

@Composable
private fun ThoughtAccordionRow(
  stepIndex: Int,
  thinking: String,
  durationMs: Long,
  startedEpochMs: Long?,
  isLiveThinking: Boolean,
  nowEpochMs: Long,
) {
  var expanded by remember(stepIndex) { mutableStateOf(false) }
  val label = formatThoughtLabel(durationMs, startedEpochMs, isLiveThinking, nowEpochMs)

  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .clickable { expanded = !expanded }
        .padding(vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = "$label ${if (expanded) "⌄" else "›"}",
        color = AgyMuted,
        fontSize = 13.sp,
      )
    }

    if (expanded && thinking.isNotBlank()) {
      Surface(
        color = AgySurface.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, AgyBorder),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = 6.dp),
      ) {
        Box(modifier = Modifier.padding(12.dp)) {
          SelectionContainer {
            Text(
              text = thinking.trim(),
              color = AgyMuted,
              fontSize = 12.5.sp,
              lineHeight = 18.sp,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun FilesChangedSummaryCard(
  card: ChatItem.FilesChangedCard,
  onOpenFileDiff: (ChatItem.ChangedFile) -> Unit = {},
) {
  var expanded by remember(card.key) { mutableStateOf(false) }
  val countLabel = if (card.files.size == 1) "1 file changed" else "${card.files.size} files changed"
  val entries = if (card.fileChanges.isNotEmpty()) card.fileChanges else card.files.map { ChatItem.ChangedFile(it) }

  Surface(
    color = AgySurface,
    border = BorderStroke(1.dp, AgyBorder),
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier
      .fillMaxWidth()
      .clickable { expanded = !expanded },
  ) {
    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = countLabel,
            color = AgyText.copy(alpha = 0.88f),
            fontSize = 13.sp,
          )
          if (card.addedLines > 0) {
            Text(
              text = "+${card.addedLines}",
              color = AgyGreen,
              fontSize = 12.5.sp,
              fontWeight = FontWeight.Medium,
            )
          }
          if (card.removedLines > 0) {
            Text(
              text = "-${card.removedLines}",
              color = AgyRed,
              fontSize = 12.5.sp,
              fontWeight = FontWeight.Medium,
            )
          }
          Text(
            text = if (expanded) "⌄" else "›",
            color = AgyMuted,
            fontSize = 13.sp,
          )
        }
        Text(
          text = if (expanded) "Hide" else "Files",
          color = AgyMuted,
          fontSize = 12.sp,
        )
      }
      if (expanded) {
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = AgyBorder, thickness = 1.dp)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          for (file in entries) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenFileDiff(file) }
                .padding(vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                detectFileIconKind(file.name)?.let { iconKind ->
                  FileTypeIcon(kind = iconKind, size = 14.dp)
                }
                Text(
                  text = file.name,
                  color = AgyText.copy(alpha = 0.9f),
                  fontSize = 12.sp,
                  fontFamily = FontFamily.Monospace,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (file.added > 0) {
                  Text("+${file.added}", color = AgyGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
                if (file.removed > 0) {
                  Text("-${file.removed}", color = AgyRed, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
                Text("›", color = AgyMuted, fontSize = 13.sp)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun RunningTasksStatusRow(runningTasks: List<RunningTask>) {
  var expanded by remember(runningTasks.size) { mutableStateOf(false) }
  val label = if (runningTasks.size == 1) "1 task running" else "${runningTasks.size} tasks running"
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clickable { expanded = !expanded }
      .padding(top = 2.dp),
  ) {
    Text(
      text = label,
      color = AgyMuted,
      fontSize = 13.5.sp,
    )
    if (expanded) {
      Spacer(Modifier.height(6.dp))
      Surface(
        color = AgySurface,
        border = BorderStroke(1.dp, AgyBorder),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          for (rt in runningTasks) {
            val title = rt.title.ifBlank { rt.description.ifBlank { rt.id } }
            val suffix = if (rt.isDaemon) " • daemon" else ""
            Text(
              text = "$title$suffix",
              color = AgyMuted,
              fontSize = 12.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ToolTimelineRow(
  item: GroupEntry.ToolRow,
  nowEpochMs: Long,
  onOpenFileDiff: (ChatItem.ChangedFile) -> Unit = {},
) {
  val canExpand = item.expandable && (item.command.isNotBlank() || item.output.isNotBlank())
  val hasDiff = (item.verb == "Edited" || item.verb == "Created") &&
    (item.diff.isNotBlank() || item.added > 0 || item.removed > 0)
  var expanded by remember(item.key) { mutableStateOf(false) }
  val verbLabel = if (item.isLiveCommand) "Running" else item.verb
  val elapsedSuffix = if (item.isLiveCommand && item.startedEpochMs != null) {
    val secs = ((nowEpochMs - item.startedEpochMs) / 1000L).coerceAtLeast(0L)
    if (secs < 60L) "${secs}s" else "${secs / 60L}m"
  } else {
    ""
  }

  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .let {
          when {
            canExpand -> it.clickable { expanded = !expanded }
            hasDiff -> it.clickable {
              onOpenFileDiff(
                ChatItem.ChangedFile(
                  name = item.target.substringBefore(" #L").trim(),
                  path = item.path,
                  added = item.added,
                  removed = item.removed,
                  diff = item.diff,
                ),
              )
            }
            else -> it
          }
        }
        .padding(vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = verbLabel,
        color = AgyMuted,
        fontSize = 13.5.sp,
      )
      if (item.target.isNotBlank()) {
        val fileIcon = if (
          item.verb == "Analyzed" || item.verb == "Edited" || item.verb == "Created"
        ) {
          detectFileIconKind(item.target)
        } else {
          null
        }
        if (fileIcon != null) {
          FileTypeIcon(kind = fileIcon, size = 14.dp)
        }
        Text(
          text = item.target,
          color = if (item.isLiveCommand) AgyMuted else AgyText.copy(alpha = 0.9f),
          fontSize = 13.5.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
      }
      if (item.added > 0) {
        Text(
          text = "+${item.added}",
          color = AgyGreen,
          fontSize = 12.5.sp,
          fontWeight = FontWeight.Medium,
        )
      }
      if (item.removed > 0) {
        Text(
          text = "-${item.removed}",
          color = AgyRed,
          fontSize = 12.5.sp,
          fontWeight = FontWeight.Medium,
        )
      }
      if (elapsedSuffix.isNotEmpty()) {
        Text(
          text = elapsedSuffix,
          color = AgyMuted,
          fontSize = 13.sp,
        )
      }
      if (canExpand) {
        Text(
          text = if (expanded) "⌄" else "›",
          color = AgyMuted,
          fontSize = 14.sp,
        )
      }
    }

    if (expanded && canExpand) {
      Surface(
        color = AgyBg,
        border = BorderStroke(1.dp, AgyBorder),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = 6.dp),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (item.command.isNotBlank()) {
            SelectionContainer {
              Text(
                text = "$ ${item.command.trim()}",
                color = AgyText.copy(alpha = 0.92f),
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                fontFamily = FontFamily.Monospace,
              )
            }
          }
          if (item.command.isNotBlank() && item.output.isNotBlank()) {
            HorizontalDivider(color = AgyBorder, thickness = 1.dp)
          }
          if (item.output.isNotBlank()) {
            SelectionContainer {
              Text(
                text = item.output.trim(),
                color = AgyMuted,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                fontFamily = FontFamily.Monospace,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun InlineChecklistCard(steps: List<PlanStep>) {
  Surface(
    color = AgySurface,
    border = BorderStroke(1.dp, AgyBorder),
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      for (step in steps) {
        val statusLower = step.status.lowercase()
        val isDone = statusLower == "done" || statusLower == "completed"
        val isActive = statusLower == "in_progress"
        val isFailed = statusLower == "failed"
        val glyph = when {
          isDone -> "✓"
          isActive -> "❖"
          isFailed -> "✕"
          else -> "○"
        }
        val glyphColor = when {
          isDone -> AgyMuted
          isActive -> AgyText
          isFailed -> AgyRed
          else -> AgyMuted.copy(alpha = 0.75f)
        }
        val textColor = when {
          isDone -> AgyMuted
          isFailed -> AgyRed
          else -> AgyText.copy(alpha = 0.94f)
        }
        val textWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
        Row(
          verticalAlignment = Alignment.Top,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = glyph,
            color = glyphColor,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
          )
          Text(
            text = step.title,
            color = textColor,
            fontSize = 13.5.sp,
            fontWeight = textWeight,
            lineHeight = 18.sp,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

@Composable
private fun SystemNoticeRow(entry: GroupEntry.SystemNotice) {
  var expanded by remember(entry.key) { mutableStateOf(false) }
  val hasExtra = entry.fullText.length > entry.headline.length || entry.fullText.contains("\n")

  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .let { if (hasExtra) it.clickable { expanded = !expanded } else it }
        .padding(vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = entry.headline,
        color = AgyMuted,
        fontSize = 12.5.sp,
        maxLines = if (expanded) Int.MAX_VALUE else 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false),
      )
      if (hasExtra) {
        Text(
          text = if (expanded) "⌄" else "›",
          color = AgyMuted,
          fontSize = 13.sp,
        )
      }
    }
    if (expanded && hasExtra) {
      Surface(
        color = AgyBg,
        border = BorderStroke(1.dp, AgyBorder),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = 6.dp),
      ) {
        SelectionContainer {
          Text(
            text = entry.fullText.take(2000),
            color = AgyMuted,
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(10.dp),
          )
        }
      }
    }
  }
}

private fun isImageFilename(name: String): Boolean {
  val lower = name.trim().lowercase()
  return lower.endsWith(".png") ||
    lower.endsWith(".jpg") ||
    lower.endsWith(".jpeg") ||
    lower.endsWith(".webp") ||
    lower.endsWith(".gif")
}

internal fun resolveMediaRelativePath(media: MediaEntry): String {
  if (media.path.isNotBlank()) return media.path.trim().trimStart('/')
  if (media.name.isNotBlank()) return ".user_uploaded/${media.name.trim()}"
  return ""
}

@Composable
private fun MediaThumbnailTile(
  media: MediaEntry,
  serverUrl: String,
  token: String,
  taskId: String,
  onClick: () -> Unit,
) {
  val relPath = remember(media) { resolveMediaRelativePath(media) }
  val initial = remember(serverUrl, taskId, relPath) {
    BridgeClient.cachedMediaBitmap(serverUrl, taskId, relPath, maxDimension = 512)
  }
  val bitmapState by produceState<Bitmap?>(initialValue = initial, serverUrl, token, taskId, relPath) {
    if (value == null && relPath.isNotBlank()) {
      value = BridgeClient.fetchMediaBitmap(serverUrl, token, taskId, relPath, maxDimension = 512)
    }
  }

  Surface(
    color = AgySurfaceAlt,
    border = BorderStroke(1.dp, AgyBorder),
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier
      .size(92.dp)
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick),
  ) {
    val bmp = bitmapState
    if (bmp != null) {
      Image(
        bitmap = bmp.asImageBitmap(),
        contentDescription = media.name,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Box(
        modifier = Modifier.fillMaxSize().padding(6.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = media.name,
          color = AgyMuted,
          fontSize = 10.sp,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun MediaPreviewDialog(
  media: MediaEntry,
  serverUrl: String,
  token: String,
  taskId: String,
  onDismiss: () -> Unit,
) {
  val relPath = remember(media) { resolveMediaRelativePath(media) }
  val previewBitmap by produceState<Bitmap?>(
    initialValue = BridgeClient.cachedMediaBitmap(serverUrl, taskId, relPath, maxDimension = 512),
    serverUrl,
    token,
    taskId,
    relPath,
  ) {
    val full = BridgeClient.fetchMediaBitmap(serverUrl, token, taskId, relPath, maxDimension = 2048)
    if (full != null) value = full
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      color = Color(0xF00B0E14),
      modifier = Modifier.fillMaxSize().clickable(onClick = onDismiss),
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .statusBarsPadding()
          .navigationBarsPadding()
          .padding(16.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = media.name,
            color = AgyText,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
          )
          TextButton(onClick = onDismiss) {
            Text("Close", color = AgyText, fontSize = 14.sp)
          }
        }
        Box(
          modifier = Modifier.weight(1f).fillMaxWidth(),
          contentAlignment = Alignment.Center,
        ) {
          val bmp = previewBitmap
          if (bmp != null) {
            Image(
              bitmap = bmp.asImageBitmap(),
              contentDescription = media.name,
              contentScale = ContentScale.Fit,
              modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
            )
          } else {
            CircularProgressIndicator(color = AgyText)
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatMessageBlock(
  step: TranscriptStep,
  relativeAge: String,
  serverUrl: String,
  token: String,
  taskId: String,
  canRevert: Boolean = false,
  onOpenMedia: (MediaEntry) -> Unit,
  onRequestRevert: () -> Unit = {},
) {
  val isUser = step.source.uppercase().contains("USER")
  val isSystem = step.source.uppercase() == "SYSTEM"
  val clipboard = LocalClipboardManager.current
  var copied by remember(step.index) { mutableStateOf(false) }

  if (isUser || isSystem) {
    val displayText = if (isSystem) cleanSystemText(step.text) else cleanUserPromptText(step.text)
    val isSyntheticMediaPlaceholder =
      step.media.isNotEmpty() && displayText.trim() == "${step.media.size} attached image(s)"
    val showRevert = canRevert && step.index in 0 until 1_000_000
    Column(
      modifier = Modifier.fillMaxWidth(),
      horizontalAlignment = Alignment.End,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (step.media.isNotEmpty()) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          for (m in step.media) {
            MediaThumbnailTile(
              media = m,
              serverUrl = serverUrl,
              token = token,
              taskId = taskId,
              onClick = { onOpenMedia(m) },
            )
          }
        }
      }
      if (displayText.isNotBlank() && !isSyntheticMediaPlaceholder) {
        Surface(
          color = AgySurfaceAlt,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.widthIn(max = 300.dp),
        ) {
          Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
            SelectionContainer {
              Text(
                text = displayText,
                color = AgyText,
                fontSize = 14.sp,
                lineHeight = 20.sp,
              )
            }
          }
        }
      }
      if (displayText.isNotBlank() || showRevert) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier.padding(end = 4.dp),
        ) {
          if (relativeAge.isNotBlank()) {
            Text(relativeAge, color = AgyMuted, fontSize = 11.sp)
          }
          if (displayText.isNotBlank() && !isSyntheticMediaPlaceholder) {
            Text(
              text = if (copied) "✓" else "⧉",
              color = AgyMuted,
              fontSize = 12.sp,
              modifier = Modifier
                .clickable {
                  clipboard.setText(AnnotatedString(displayText))
                  copied = true
                }
                .padding(horizontal = 2.dp),
            )
          }
          if (showRevert) {
            Text(
              text = "↩ Revert",
              color = AgyMuted,
              fontSize = 11.5.sp,
              modifier = Modifier
                .clickable { onRequestRevert() }
                .padding(horizontal = 2.dp),
            )
          }
        }
      }
    }
    return
  }

  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (step.questions.isNotEmpty() || step.permissions.isNotEmpty()) {
      for (q in step.questions) {
        Text(q.question, color = AgyMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        if (q.options.isNotEmpty()) {
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (opt in q.options) {
              Surface(
                color = AgySurface,
                border = BorderStroke(1.dp, AgyBorder),
                shape = RoundedCornerShape(8.dp),
              ) {
                Text(opt, color = AgyMuted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
              }
            }
          }
        }
      }
      for (p in step.permissions) {
        Text(
          if (p.detail.isNotBlank()) "Permission: ${p.title} (${p.detail})" else "Permission: ${p.title}",
          color = AgyMuted,
          fontSize = 12.sp,
        )
      }
    } else {
      MarkdownText(text = step.text, modifier = Modifier.fillMaxWidth())
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = if (copied) "✓ Copied" else "⧉ Copy",
          color = AgyMuted,
          fontSize = 12.sp,
          modifier = Modifier.clickable {
            clipboard.setText(AnnotatedString(step.text))
            copied = true
          },
        )
        if (relativeAge.isNotBlank()) {
          Text(relativeAge, color = AgyMuted, fontSize = 11.sp)
        }
      }
    }
  }
}

private fun cleanSystemText(raw: String): String {
  val match = Regex("content=([^\\n<]+)").find(raw)
  if (match != null) return match.groupValues[1].trim()
  val trimmed = raw.trim()
  return if (trimmed.startsWith("Follow-up:", ignoreCase = true)) {
    trimmed.removePrefix("Follow-up:").removePrefix("follow-up:").trim()
  } else {
    raw
  }
}

internal fun cleanUserPromptText(raw: String): String {
  if (!raw.contains("<voice_instructions>") && !raw.contains("<talker_agent_context>")) {
    return raw
  }
  val contextMatch = Regex("<talker_agent_context>([\\s\\S]*?)</talker_agent_context>").find(raw)
  val outsideText = raw
    .replace(Regex("<voice_instructions>[\\s\\S]*?</voice_instructions>"), "")
    .replace(Regex("<talker_agent_context>[\\s\\S]*?</talker_agent_context>"), "")
    .trim()
  if (outsideText.isNotEmpty()) return outsideText
  val ctxBody = contextMatch?.groupValues?.getOrNull(1).orEmpty()
  val userLines = Regex("\\]\\s*user:\\s*\"([^\"]+)\"")
    .findAll(ctxBody)
    .map { it.groupValues[1].trim() }
    .filter { it.isNotEmpty() }
    .toList()
  return if (userLines.isNotEmpty()) {
    "\uD83C\uDF99 ${userLines.last()}"
  } else {
    "\uD83C\uDF99 Voice chat"
  }
}

private fun cleanSystemNoticeText(raw: String): String {
  val afterContent = if (raw.contains("content=")) raw.substringAfter("content=") else raw
  return afterContent
    .replace(Regex("^\\[Notice\\]\\s*", RegexOption.IGNORE_CASE), "")
    .replace(Regex("</?system_notice>"), "")
    .trim()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PendingActionBox(
  interactions: List<PendingInteraction>,
  isBusy: Boolean,
  onSubmitOption: (PendingInteraction, String) -> Unit,
  onSubmitMulti: (PendingInteraction, List<List<String>>) -> Unit,
  onSkip: (PendingInteraction) -> Unit,
  onSubmitPermission: (PendingInteraction, Boolean, String) -> Unit,
  onSubmitRunCommand: (PendingInteraction, Boolean) -> Unit,
) {
  Surface(
    color = AgySurface,
    border = BorderStroke(1.dp, AgyAmber.copy(alpha = 0.5f)),
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 12.dp, vertical = 4.dp)
      .heightIn(max = 260.dp),
  ) {
    Column(
      modifier = Modifier
        .verticalScroll(rememberScrollState())
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      for (item in interactions) {
        val header = when (item.kind) {
          "askQuestion" -> "ACTION REQUIRED • ANSWER PROMPT"
          "permission" -> "PERMISSION REQUIRED"
          "runCommand" -> "CONFIRM COMMAND"
          else -> "ACTION REQUIRED"
        }
        Text(header, color = AgyAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold)

        when (item.kind) {
          "askQuestion" -> {
            val singleTap = item.questions.size == 1 && !item.questions[0].multiSelect
            val selections = remember(item.trajectoryId, item.stepIndex) {
              mutableStateListOf<Set<String>>().apply {
                repeat(item.questions.size) { add(emptySet()) }
              }
            }
            item.questions.forEachIndexed { qIdx, q ->
              Text(q.question, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = AgyText)
              q.options.forEach { opt ->
                val selected = selections.getOrNull(qIdx)?.contains(opt.id) == true
                OutlinedButton(
                  onClick = {
                    if (singleTap) {
                      onSubmitOption(item, opt.id)
                    } else if (q.multiSelect) {
                      val cur = selections[qIdx]
                      selections[qIdx] = if (selected) cur - opt.id else cur + opt.id
                    } else {
                      selections[qIdx] = setOf(opt.id)
                    }
                  },
                  enabled = !isBusy,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(if (selected) "✓ ${opt.text}" else opt.text, modifier = Modifier.fillMaxWidth())
                }
              }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (!singleTap) {
                Button(
                  onClick = { onSubmitMulti(item, selections.map { it.toList() }) },
                  enabled = !isBusy,
                ) { Text("Submit") }
              }
              OutlinedButton(onClick = { onSkip(item) }, enabled = !isBusy) { Text("Skip") }
            }
          }
          "permission" -> {
            Text(item.actionDescription.ifBlank { "Permission requested" }, fontWeight = FontWeight.SemiBold, color = AgyText)
            if (item.target.isNotBlank()) {
              Surface(color = AgyBg, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, AgyBorder)) {
                Text(
                  item.target,
                  fontFamily = FontFamily.Monospace,
                  fontSize = 11.sp,
                  color = AgyMuted,
                  modifier = Modifier.fillMaxWidth().padding(8.dp),
                  maxLines = 4,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Button(onClick = { onSubmitPermission(item, true, "PERMISSION_SCOPE_ONCE") }, enabled = !isBusy) { Text("Allow Once") }
              OutlinedButton(onClick = { onSubmitPermission(item, true, "PERMISSION_SCOPE_CONVERSATION") }, enabled = !isBusy) { Text("Allow Chat") }
              OutlinedButton(onClick = { onSubmitPermission(item, true, "PERMISSION_SCOPE_GLOBAL") }, enabled = !isBusy) { Text("Always Allow") }
              OutlinedButton(onClick = { onSubmitPermission(item, false, "PERMISSION_SCOPE_ONCE") }, enabled = !isBusy) { Text("Deny") }
            }
          }
          "runCommand" -> {
            Surface(color = AgyBg, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, AgyBorder)) {
              Text(item.proposedCommandLine, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(onClick = { onSubmitRunCommand(item, true) }, enabled = !isBusy) { Text("Run") }
              OutlinedButton(onClick = { onSubmitRunCommand(item, false) }, enabled = !isBusy) { Text("Reject") }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ArtifactsList(
  artifacts: List<ArtifactSummary>,
  onOpenArtifact: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (artifacts.isEmpty()) {
    Box(modifier = modifier.padding(24.dp), contentAlignment = Alignment.Center) {
      Text("No artifacts yet.", color = AgyMuted)
    }
    return
  }
  LazyColumn(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    itemsIndexed(artifacts, key = { idx, art -> "$idx-${art.name}" }) { _, art ->
      Surface(
        color = AgyBg,
        border = BorderStroke(1.dp, AgyBorder),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth().clickable { onOpenArtifact(art.name) },
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            modifier = Modifier.weight(1f).padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            detectFileIconKind(art.name)?.let { iconKind ->
              FileTypeIcon(kind = iconKind, size = 14.dp)
            }
            Text(
              art.name,
              fontFamily = FontFamily.Monospace,
              fontSize = 12.sp,
              color = AgyText,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Text("${art.size} B", color = AgyMuted, fontSize = 11.sp)
        }
      }
    }
  }
}

@Composable
private fun FileDiffDialog(file: ChatItem.ChangedFile, onDismiss: () -> Unit) {
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      color = Color(0xFF11151C),
      border = BorderStroke(1.dp, AgyBorder),
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 28.dp),
    ) {
      Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            modifier = Modifier.weight(1f).padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            detectFileIconKind(file.name)?.let { iconKind ->
              FileTypeIcon(kind = iconKind, size = 15.dp)
            }
            Column {
              Text(
                text = file.name,
                color = AgyText,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (file.path.isNotBlank() && file.path != file.name) {
                Text(
                  text = file.path,
                  color = AgyMuted,
                  fontSize = 11.sp,
                  fontFamily = FontFamily.Monospace,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (file.added > 0) {
              Text("+${file.added}", color = AgyGreen, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            if (file.removed > 0) {
              Text("-${file.removed}", color = AgyRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = onDismiss) { Text("Close", color = AgyText) }
          }
        }

        HorizontalDivider(color = AgyBorder, modifier = Modifier.padding(vertical = 8.dp))

        if (file.diff.isBlank()) {
          Text(
            text = "Diff patch unavailable for this edit.",
            color = AgyMuted,
            fontSize = 12.5.sp,
            modifier = Modifier.padding(vertical = 12.dp),
          )
        } else {
          val vScroll = rememberScrollState()
          val hScroll = rememberScrollState()
          val diffLines = remember(file.diff) { file.diff.split("\n") }
          SelectionContainer {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(vScroll)
                .horizontalScroll(hScroll),
            ) {
              for (line in diffLines) {
                val (bg, fg) = when {
                  line.startsWith("@@") -> Color(0xFF172230) to Color(0xFF7DD3FC)
                  line.startsWith("+") -> Color(0xFF102A22) to Color(0xFF4ADE80)
                  line.startsWith("-") -> Color(0xFF2D161A) to Color(0xFFF87171)
                  else -> Color.Transparent to AgyMuted
                }
                Text(
                  text = if (line.isEmpty()) " " else line,
                  color = fg,
                  fontFamily = FontFamily.Monospace,
                  fontSize = 11.5.sp,
                  lineHeight = 16.sp,
                  modifier = Modifier
                    .fillMaxWidth()
                    .background(bg)
                    .padding(horizontal = 8.dp, vertical = 1.dp),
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
private fun ArtifactDialog(artifact: ArtifactContent, onDismiss: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(artifact.name, fontSize = 14.sp, fontFamily = FontFamily.Monospace) },
    text = {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 420.dp)
          .verticalScroll(rememberScrollState()),
      ) {
        SelectionContainer {
          Text(
            text = if (artifact.tooLarge) "File is ${artifact.size} bytes (exceeds 1 MB preview limit)."
            else artifact.text,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
          )
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    },
  )
}

@Composable
private fun ErrorStepBlock(step: TranscriptStep) {
  val accent = if (step.isInsufficientCredits) AgyAmber else AgyRed
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 2.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Row(
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = "Error",
        color = accent,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = step.text.removePrefix("Error:").removePrefix("Error").trim(),
        color = AgyText.copy(alpha = 0.92f),
        fontSize = 13.sp,
        lineHeight = 18.sp,
        modifier = Modifier.weight(1f),
      )
    }
    if (step.errorId.isNotBlank()) {
      Text(
        text = "Error ID: ${step.errorId}",
        color = AgyMuted,
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
      )
    }
  }
}

@Composable
private fun LatestErrorBannerCard(
  error: TaskErrorBanner,
  onSeeUsage: () -> Unit,
  onPurchaseCredits: () -> Unit,
  onDismiss: () -> Unit,
) {
  val isCredits = error.isInsufficientCredits
  val title = if (isCredits) "Insufficient AI Credits" else "Agent Stopped"
  val accent = if (isCredits) AgyAmber else AgyRed

  Surface(
    color = AgySurface,
    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 12.dp, vertical = 4.dp),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = title,
          color = accent,
          fontSize = 13.5.sp,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.weight(1f),
        )
        Text(
          text = "✕",
          color = AgyMuted,
          fontSize = 14.sp,
          modifier = Modifier
            .clickable { onDismiss() }
            .padding(horizontal = 4.dp, vertical = 2.dp),
        )
      }
      Text(
        text = error.message,
        color = AgyText,
        fontSize = 13.sp,
        lineHeight = 18.sp,
      )
      if (isCredits || error.errorCode == 429) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(
            onClick = onSeeUsage,
            shape = RoundedCornerShape(999.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
          ) {
            Text("See Usage", color = AgyText, fontSize = 12.5.sp)
          }
          if (isCredits) {
            Button(
              onClick = onPurchaseCredits,
              shape = RoundedCornerShape(999.dp),
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
              Text("Purchase Credits", fontSize = 12.5.sp)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun RevertPreviewDialog(
  preview: RevertPreviewState,
  isBusy: Boolean,
  onInspectFileDiff: (com.example.antigravityremote.data.RevertFilePreview) -> Unit,
  onConfirm: (Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = AgySurface,
    title = {
      Text(
        text = "Revert to this message?",
        color = AgyText,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (preview.promptPreview.isNotBlank()) {
          Surface(
            color = AgyBg,
            border = BorderStroke(1.dp, AgyBorder),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = preview.promptPreview,
              color = AgyMuted,
              fontSize = 12.sp,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(10.dp),
            )
          }
        }
        when {
          preview.loading -> {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.padding(vertical = 4.dp),
            ) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AgyText)
              Text("Checking affected files…", color = AgyMuted, fontSize = 12.5.sp)
            }
          }
          preview.error.isNotBlank() -> {
            Text(preview.error, color = AgyAmber, fontSize = 12.sp)
          }
          preview.files.isEmpty() -> {
            Text(
              text = "No file changes will be rolled back.",
              color = AgyMuted,
              fontSize = 12.5.sp,
            )
          }
          else -> {
            Text(
              text = "${preview.files.size} file(s) changed since this step (tap to inspect):",
              color = AgyText,
              fontSize = 12.5.sp,
              fontWeight = FontWeight.Medium,
            )
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 180.dp)
                .verticalScroll(rememberScrollState()),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              for (f in preview.files) {
                Surface(
                  color = AgyBg,
                  border = BorderStroke(1.dp, AgyBorder),
                  shape = RoundedCornerShape(8.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = f.diff.isNotBlank()) { onInspectFileDiff(f) },
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text(
                      text = f.name,
                      color = AgyText,
                      fontSize = 12.sp,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                      if (f.added > 0) Text("+${f.added}", color = AgyGreen, fontSize = 11.5.sp)
                      if (f.removed > 0) Text("-${f.removed}", color = AgyRed, fontSize = 11.5.sp)
                    }
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (preview.files.isNotEmpty()) {
          Button(
            onClick = { onConfirm(false) },
            enabled = !isBusy && !preview.loading,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Revert Chat & Files")
          }
          OutlinedButton(
            onClick = { onConfirm(true) },
            enabled = !isBusy && !preview.loading,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Revert Chat Only", color = AgyText)
          }
        } else {
          Button(
            onClick = { onConfirm(false) },
            enabled = !isBusy && !preview.loading,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Revert Conversation")
          }
        }
        TextButton(
          onClick = onDismiss,
          modifier = Modifier.align(Alignment.End),
        ) {
          Text("Cancel", color = AgyMuted)
        }
      }
    },
  )
}

@Composable
private fun VoiceWaveformVectorIcon(
  color: Color,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier.size(16.dp)) {
    val w = size.width
    val h = size.height
    val strokeW = 1.6.dp.toPx()
    val bars = listOf(0.20f to 0.34f, 0.40f to 0.70f, 0.60f to 0.50f, 0.80f to 0.80f)
    for ((xFrac, heightFrac) in bars) {
      val top = h * (0.5f - heightFrac * 0.5f)
      val bot = h * (0.5f + heightFrac * 0.5f)
      drawLine(
        color = color,
        start = Offset(w * xFrac, top),
        end = Offset(w * xFrac, bot),
        strokeWidth = strokeW,
        cap = StrokeCap.Round,
      )
    }
  }
}
