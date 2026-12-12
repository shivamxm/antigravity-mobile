package com.example.antigravityremote.data

import android.graphics.Bitmap

data class HubHealth(
  val ok: Boolean,
  val pid: Int? = null,
  val httpPort: Int? = null,
  val version: String = "",
  val headless: Boolean = false,
  val userName: String = "",
)

data class TaskSummary(
  val id: String,
  val title: String,
  val preview: String,
  val steps: Int,
  val status: String,
  val needsAttention: Boolean,
  val killed: Boolean,
  val modifiedAt: String,
  val workspacePath: String = "",
  val workspaceName: String = "",
  val pinned: Boolean = false,
)

data class SearchTaskHit(
  val id: String,
  val title: String,
  val snippet: String,
  val lastModifiedTime: String = "",
  val matchSource: String = "",
)

data class TerminalSummary(
  val id: String,
  val title: String,
  val cwd: String,
  val shell: String,
  val pid: Int? = null,
  val running: Boolean = true,
  val exitCode: Int? = null,
  val offset: Int = 0,
  val preview: String = "",
)

data class TerminalSnapshot(
  val terminal: TerminalSummary,
  val output: String,
  val offset: Int,
  val reset: Boolean = false,
)

data class HostProcessInfo(
  val pid: Int,
  val name: String,
  val label: String,
  val kind: String = "",
  val commandLine: String,
  val protected: Boolean = false,
)

data class TerminalsPayload(
  val terminals: List<TerminalSummary>,
  val hostProcesses: List<HostProcessInfo> = emptyList(),
)

data class PlanStep(
  val title: String,
  val status: String,
)

data class QuestionOption(
  val id: String,
  val text: String,
)

data class HistoryQuestion(
  val question: String,
  val options: List<String>,
  val multiSelect: Boolean,
)

data class PermissionEntry(
  val title: String,
  val detail: String,
)

data class ToolEntry(
  val name: String,
  val detail: String,
  val command: String = "",
  val added: Int = 0,
  val removed: Int = 0,
  val path: String = "",
  val diff: String = "",
)

enum class PermissionPreset(
  val id: String,
  val label: String,
  val description: String,
  val isHostDefault: Boolean = false,
) {
  REQUEST_REVIEW(
    id = "request_review",
    label = "Request Review",
    description = "Every command requires approval.",
  ),
  DEFAULT(
    id = "default",
    label = "Default",
    description = "Ask before sensitive operations.",
  ),
  AUTO(
    id = "auto",
    label = "Auto",
    description = "Automatically decide if commands run.",
  ),
  TURBO(
    id = "turbo",
    label = "Turbo",
    description = "Run all commands without restrictions.",
    isHostDefault = true,
  );

  companion object {
    fun fromId(raw: String): PermissionPreset {
      val norm = raw.trim().lowercase()
      return entries.firstOrNull { it.id == norm } ?: TURBO
    }
  }
}

data class MediaEntry(
  val mimeType: String,
  val name: String,
  val path: String = "",
)

data class LocalImageAttachment(
  val uriString: String,
  val mimeType: String,
  val name: String,
  val base64Data: String,
  val preview: Bitmap? = null,
)

data class TranscriptStep(
  val index: Int,
  val type: String,
  val status: String,
  val source: String,
  val model: String,
  val text: String,
  val createdAt: String = "",
  val errorId: String = "",
  val errorReason: String = "",
  val errorCode: Int = 0,
  val isInsufficientCredits: Boolean = false,
  val thinking: String = "",
  val thinkingDurationMs: Long = 0L,
  val media: List<MediaEntry> = emptyList(),
  val questions: List<HistoryQuestion> = emptyList(),
  val permissions: List<PermissionEntry> = emptyList(),
  val tools: List<ToolEntry> = emptyList(),
  val checklist: List<PlanStep> = emptyList(),
)

data class TaskErrorBanner(
  val stepIndex: Int,
  val message: String,
  val errorId: String = "",
  val reason: String = "",
  val errorCode: Int = 0,
  val isInsufficientCredits: Boolean = false,
  val createdAt: String = "",
)

data class PendingQuestion(
  val question: String,
  val multiSelect: Boolean,
  val options: List<QuestionOption>,
)

data class PendingInteraction(
  val kind: String,
  val trajectoryId: String,
  val stepIndex: Int,
  val questions: List<PendingQuestion> = emptyList(),
  val actionDescription: String = "",
  val target: String = "",
  val proposedCommandLine: String = "",
)

data class ArtifactSummary(
  val name: String,
  val size: Long,
  val modifiedAt: String,
)

data class ArtifactContent(
  val name: String,
  val size: Long,
  val text: String,
  val tooLarge: Boolean = false,
)

data class RevertFilePreview(
  val name: String,
  val path: String = "",
  val actionType: String = "",
  val added: Int = 0,
  val removed: Int = 0,
  val diff: String = "",
)

data class RevertPreviewState(
  val stepIndex: Int,
  val displayStepIndex: Int = stepIndex,
  val promptPreview: String,
  val restoreDraftOnConfirm: Boolean = true,
  val files: List<RevertFilePreview> = emptyList(),
  val loading: Boolean = false,
  val error: String = "",
)

data class QueuedMessage(
  val id: String,
  val content: String,
  val imageCount: Int = 0,
  val createdAt: String = "",
)

data class RunningTask(
  val id: String,
  val title: String = "",
  val description: String = "",
  val isDaemon: Boolean = false,
  val startedAt: String = "",
)

data class ModelOption(
  val id: String,
  val model: String = "",
  val label: String = "",
  val disabled: Boolean = false,
  val tagTitle: String = "",
  val remainingFraction: Double? = null,
  val isDefault: Boolean = false,
)

data class ModelVariant(
  val id: String,
  val model: String = "",
  val label: String = "",
  val thinkingSuffix: String = "",
  val thinkingDisplayName: String = "",
  val disabled: Boolean = false,
  val tagTitle: String = "",
  val isDefault: Boolean = false,
)

data class ModelGroup(
  val id: String,
  val displayName: String,
  val disabled: Boolean = false,
  val tagTitle: String = "",
  val variants: List<ModelVariant> = emptyList(),
)

data class QuotaBucket(
  val bucketId: String,
  val window: String = "",
  val displayName: String = "",
  val description: String = "",
  val remainingFraction: Double? = null,
  val resetTime: String = "",
)

data class UsageGroup(
  val displayName: String,
  val description: String = "",
  val buckets: List<QuotaBucket> = emptyList(),
)

data class ModelsCatalog(
  val models: List<ModelOption> = emptyList(),
  val groups: List<ModelGroup> = emptyList(),
  val defaultModel: String = "",
  val usageGroups: List<UsageGroup> = emptyList(),
  val usageDescription: String = "",
)

data class ContextEntry(
  val name: String,
  val path: String,
  val absolutePath: String = "",
)

data class SlashAction(
  val name: String,
  val description: String = "",
)

data class ContextCatalog(
  val folders: List<ContextEntry> = emptyList(),
  val files: List<ContextEntry> = emptyList(),
  val actions: List<SlashAction> = emptyList(),
)

data class TaskDetail(
  val summary: TaskSummary,
  val focus: String = "",
  val planSteps: List<PlanStep> = emptyList(),
  val transcriptSource: String = "",
  val steps: List<TranscriptStep> = emptyList(),
  val artifacts: List<ArtifactSummary> = emptyList(),
  val pendingInteractions: List<PendingInteraction> = emptyList(),
  val runningTasks: List<RunningTask> = emptyList(),
  val latestError: TaskErrorBanner? = null,
  val queuedMessages: List<QueuedMessage> = emptyList(),
)
