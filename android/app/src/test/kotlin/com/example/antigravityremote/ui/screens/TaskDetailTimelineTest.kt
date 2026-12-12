package com.example.antigravityremote.ui.screens

import com.example.antigravityremote.data.PendingInteraction
import com.example.antigravityremote.data.TaskDetail
import com.example.antigravityremote.data.TaskSummary
import com.example.antigravityremote.data.ToolEntry
import com.example.antigravityremote.data.TranscriptStep
import com.example.antigravityremote.data.VoiceTranscriptAccumulator
import com.example.antigravityremote.data.appendVoiceCaption
import com.example.antigravityremote.ui.OPTIMISTIC_STEP_INDEX_BASE
import com.example.antigravityremote.ui.OptimisticEcho
import com.example.antigravityremote.ui.RevertGuard
import com.example.antigravityremote.ui.mergeOptimisticTaskDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskDetailTimelineTest {
  @Test
  fun uniqueChatKeys_deduplicatesCollidingKeys() {
    val step = TranscriptStep(
      index = 1338,
      type = "USER_INPUT",
      status = "DONE",
      source = "USER_EXPLICIT",
      model = "",
      text = "hello",
    )
    val keys = uniqueChatKeys(listOf(ChatItem.Message(step), ChatItem.Message(step)))
    assertEquals(listOf("msg-1338-USER_EXPLICIT", "msg-1338-USER_EXPLICIT#1"), keys)
  }

  @Test
  fun buildTimeline_preservesLiveCommandForRunningTaskIdsAcrossTurns() {
    val steps = listOf(
      TranscriptStep(
        index = 1,
        type = "PLANNER_RESPONSE",
        status = "DONE",
        source = "MODEL",
        model = "",
        text = "",
        tools = listOf(ToolEntry(name = "run_command", detail = "Start bridge", command = "node src/index.js --lan")),
      ),
      TranscriptStep(
        index = 2,
        type = "GENERIC",
        status = "RUNNING",
        source = "MODEL",
        model = "",
        text = "Tool is running as a background task with task id: conv-1/task-2",
      ),
      TranscriptStep(
        index = 3,
        type = "USER_INPUT",
        status = "DONE",
        source = "USER_EXPLICIT",
        model = "",
        text = "Next prompt",
      ),
    )
    val timeline = buildTimeline(
      steps = steps,
      isRunning = false,
      runningTaskIds = setOf("conv-1/task-2"),
    )
    val firstGroup = timeline.items.first { it is ChatItem.WorkedGroup } as ChatItem.WorkedGroup
    val cmdRow = firstGroup.entries.first { it is GroupEntry.ToolRow } as GroupEntry.ToolRow
    assertTrue(cmdRow.isLiveCommand)
  }

  @Test
  fun buildTimeline_emitsErrorNoticeOutsideWorkedGroup() {
    val steps = listOf(
      TranscriptStep(
        index = 1,
        type = "PLANNER_RESPONSE",
        status = "DONE",
        source = "MODEL",
        model = "",
        text = "",
        tools = listOf(ToolEntry(name = "run_command", detail = "Check env", command = "echo hi")),
      ),
      TranscriptStep(
        index = 2,
        type = "ERROR_MESSAGE",
        status = "DONE",
        source = "SYSTEM",
        model = "",
        text = "Your AI credits balance is too low to continue.",
        errorId = "err-2008",
        errorCode = 429,
        isInsufficientCredits = true,
      ),
    )
    val timeline = buildTimeline(steps = steps, isRunning = false)
    assertEquals(2, timeline.items.size)
    assertTrue(timeline.items[0] is ChatItem.WorkedGroup)
    val err = timeline.items[1] as ChatItem.ErrorNotice
    assertEquals("err-2008", err.step.errorId)
    assertTrue(err.step.isInsufficientCredits)
  }

  @Test
  fun mergeOptimisticTaskDetail_holdsEchoAndDismissesInteractionUntilPersisted() {
    val summary = TaskSummary(
      id = "t1",
      title = "Test",
      preview = "",
      steps = 1,
      status = "idle",
      needsAttention = true,
      killed = false,
      modifiedAt = "",
    )
    val echo = OptimisticEcho(
      key = "opt-1",
      minStepIndex = 2,
      step = TranscriptStep(index = 1000001, type = "USER_INPUT", status = "DONE", source = "USER_EXPLICIT", model = "", text = "hi there"),
      createdAtMs = 1000L,
      expiresAtMs = 9000L,
    )
    val echoes = mutableListOf(echo)
    val dismissed = mutableMapOf(5 to 6000L)
    val staleServer = TaskDetail(
      summary = summary,
      steps = emptyList(),
      pendingInteractions = listOf(PendingInteraction(kind = "permission", trajectoryId = "tr1", stepIndex = 5)),
    )
    val duringRace = mergeOptimisticTaskDetail(staleServer, echoes, dismissed, nowMs = 2000L)
    assertEquals(1, duringRace.steps.size)
    assertEquals("hi there", duringRace.steps[0].text)
    assertEquals("running", duringRace.summary.status)
    assertEquals(0, duringRace.pendingInteractions.size)

    val syncedServer = TaskDetail(
      summary = summary.copy(status = "running", needsAttention = false),
      steps = listOf(TranscriptStep(index = 2, type = "USER_INPUT", status = "DONE", source = "USER_EXPLICIT", model = "", text = "hi there")),
      pendingInteractions = emptyList(),
    )
    val afterSync = mergeOptimisticTaskDetail(syncedServer, echoes, dismissed, nowMs = 2500L)
    assertEquals(1, afterSync.steps.size)
    assertEquals(2, afterSync.steps[0].index)
    assertTrue(echoes.isEmpty())
    assertTrue(dismissed.isEmpty())
  }

  @Test
  fun mergeOptimisticTaskDetail_echoNeverMatchesItselfDuringPatchBeforeServerSync() {
    val summary = TaskSummary(
      id = "t1",
      title = "Test",
      preview = "",
      steps = 1,
      status = "running",
      needsAttention = false,
      killed = false,
      modifiedAt = "",
    )
    val echoStep = TranscriptStep(
      index = OPTIMISTIC_STEP_INDEX_BASE + 1,
      type = "USER_INPUT",
      status = "DONE",
      source = "USER_EXPLICIT",
      model = "",
      text = "hello   world",
    )
    val echoes = mutableListOf(
      OptimisticEcho(
        key = "opt-1",
        minStepIndex = 1,
        step = echoStep,
        createdAtMs = 1000L,
        expiresAtMs = 26000L,
      )
    )
    val dismissed = mutableMapOf<Int, Long>()

    // Simulate an SSE patch right after send: status="running", no new real USER_INPUT yet,
    // while `base.steps` still carried the synthetic echoStep at >= 1_000_000.
    val patchedBeforeRealStep = TaskDetail(
      summary = summary,
      steps = listOf(
        TranscriptStep(index = 0, type = "USER_INPUT", status = "DONE", source = "USER_EXPLICIT", model = "", text = "prev"),
        echoStep,
      ),
    )
    val (afterPatch, _) = mergeOptimisticTaskDetail(patchedBeforeRealStep, echoes, dismissed, null, nowMs = 1200L)
    assertEquals(2, afterPatch.steps.size)
    assertFalse(echoes.isEmpty())

    // Simulate a poll returning empty post-step snapshot before LS creates step 1: echo MUST stay!
    val pollWithoutNewStep = TaskDetail(
      summary = summary,
      steps = listOf(
        TranscriptStep(index = 0, type = "USER_INPUT", status = "DONE", source = "USER_EXPLICIT", model = "", text = "prev"),
      ),
    )
    val (afterPoll, _) = mergeOptimisticTaskDetail(pollWithoutNewStep, echoes, dismissed, null, nowMs = 1500L)
    assertEquals(2, afterPoll.steps.size)
    assertEquals("hello   world", afterPoll.steps[1].text)
    assertFalse(echoes.isEmpty())

    // Once real step 1 arrives (even with collapsed whitespace), echo is retired cleanly without duplicates.
    val realArrived = TaskDetail(
      summary = summary,
      steps = listOf(
        TranscriptStep(index = 0, type = "USER_INPUT", status = "DONE", source = "USER_EXPLICIT", model = "", text = "prev"),
        TranscriptStep(index = 1, type = "USER_INPUT", status = "DONE", source = "USER_EXPLICIT", model = "", text = "hello world"),
      ),
    )
    val (afterReal, _) = mergeOptimisticTaskDetail(realArrived, echoes, dismissed, null, nowMs = 1800L)
    assertEquals(2, afterReal.steps.size)
    assertEquals(1, afterReal.steps[1].index)
    assertTrue(echoes.isEmpty())
  }

  @Test
  fun mergeOptimisticTaskDetail_revertGuardClampsStalePatchUntilShrunk() {
    val summary = TaskSummary(
      id = "t1",
      title = "Test",
      preview = "",
      steps = 3,
      status = "running",
      needsAttention = false,
      killed = false,
      modifiedAt = "",
    )
    val echoes = mutableListOf<OptimisticEcho>()
    val dismissed = mutableMapOf<Int, Long>()
    val guard = RevertGuard(maxStepIndex = 1, expiresAtMs = 6000L)

    val stalePatchDuringRevert = TaskDetail(
      summary = summary,
      steps = listOf(
        TranscriptStep(index = 0, type = "USER_INPUT", status = "DONE", source = "USER_EXPLICIT", model = "", text = "keep"),
        TranscriptStep(index = 1, type = "PLANNER_RESPONSE", status = "DONE", source = "MODEL", model = "", text = "keep reply"),
        TranscriptStep(index = 2, type = "USER_INPUT", status = "DONE", source = "USER_EXPLICIT", model = "", text = "reverted prompt"),
      ),
    )
    val (clamped, keptGuard) = mergeOptimisticTaskDetail(stalePatchDuringRevert, echoes, dismissed, guard, nowMs = 1200L)
    assertEquals(listOf(0, 1), clamped.steps.map { it.index })
    assertEquals("idle", clamped.summary.status)
    assertTrue(keptGuard != null)

    val shrunkFromServer = TaskDetail(
      summary = summary.copy(status = "idle"),
      steps = stalePatchDuringRevert.steps.take(2),
    )
    val (settled, clearedGuard) = mergeOptimisticTaskDetail(shrunkFromServer, echoes, dismissed, keptGuard, nowMs = 1500L)
    assertEquals(listOf(0, 1), settled.steps.map { it.index })
    assertNull(clearedGuard)
  }

  @Test
  fun buildTimeline_derivesLiveFocusLabelFromToolsAndPreservesGroupStartTime() {
    val steps = listOf(
      TranscriptStep(
        index = 0,
        type = "USER_INPUT",
        status = "DONE",
        source = "USER_EXPLICIT",
        model = "",
        text = "fix it",
        createdAt = "2026-12-12T06:00:00Z",
      ),
      TranscriptStep(
        index = 1,
        type = "PLANNER_RESPONSE",
        status = "DONE",
        source = "MODEL",
        model = "",
        text = "",
        createdAt = "2026-12-12T06:00:05Z",
        tools = listOf(ToolEntry(name = "read_file", detail = "src/liveStream.js #L1-95")),
      ),
      TranscriptStep(
        index = 2,
        type = "PLANNER_RESPONSE",
        status = "DONE",
        source = "MODEL",
        model = "",
        text = "",
        createdAt = "2026-12-12T06:05:19Z",
        tools = listOf(ToolEntry(name = "edit_file", detail = "app/ui/RemoteViewModel.kt")),
      ),
    )
    val timeline = buildTimeline(steps = steps, isRunning = true)
    val liveGroup = timeline.items.last() as ChatItem.WorkedGroup
    assertTrue(liveGroup.isLiveTrailing)
    assertEquals("Editing RemoteViewModel.kt", liveGroup.focusLabel)
    assertTrue(liveGroup.focusStartMs != null)
  }

  @Test
  fun buildTimeline_surfacesThinkingInLiveGroupAndStandaloneBeforeProse() {
    val liveThinkingOnly = buildTimeline(
      steps = listOf(
        TranscriptStep(
          index = 0,
          type = "USER_INPUT",
          status = "DONE",
          source = "USER_EXPLICIT",
          model = "",
          text = "think please",
        ),
        TranscriptStep(
          index = 1,
          type = "PLANNER_RESPONSE",
          status = "GENERATING",
          source = "MODEL",
          model = "",
          text = "",
          thinking = "Evaluating options...",
          createdAt = "2026-12-12T06:00:02Z",
        ),
      ),
      isRunning = true,
    )
    val liveGroup = liveThinkingOnly.items.last() as ChatItem.WorkedGroup
    assertEquals("Thinking", liveGroup.focusLabel)
    assertTrue(liveGroup.entries.single() is GroupEntry.ThoughtRow)

    val replyWithThought = buildTimeline(
      steps = listOf(
        TranscriptStep(
          index = 0,
          type = "USER_INPUT",
          status = "DONE",
          source = "USER_EXPLICIT",
          model = "",
          text = "hi",
        ),
        TranscriptStep(
          index = 1,
          type = "PLANNER_RESPONSE",
          status = "DONE",
          source = "MODEL",
          model = "",
          text = "Hello!",
          thinking = "Simple greeting, reply concisely.",
          thinkingDurationMs = 9239L,
        ),
      ),
      isRunning = false,
    )
    assertEquals(3, replyWithThought.items.size)
    val thinkBlock = replyWithThought.items[1] as ChatItem.ThinkingBlock
    assertEquals(9239L, thinkBlock.step.thinkingDurationMs)
    assertEquals("Hello!", (replyWithThought.items[2] as ChatItem.Message).step.text)
  }

  @Test
  fun voiceTranscriptAccumulator_mergesDraftAndFinalOntoPrefix() {
    var acc = VoiceTranscriptAccumulator(prefix = "Fix")
    acc = acc.applyUpdate("the audio", isFinal = false)
    assertEquals("Fix the audio", acc.renderedText())

    acc = acc.applyUpdate("the audio bug", isFinal = true)
    assertEquals("Fix the audio bug", acc.renderedText())

    acc = acc.applyUpdate("now", isFinal = false)
    assertEquals("Fix the audio bug now", acc.renderedText())
  }

  @Test
  fun cleanUserPromptText_stripsVoiceInstructionsAndTalkerXml() {
    val wrapped = """
      <voice_instructions>
      Some instructions here.
      </voice_instructions>
      <talker_agent_context>
      [2026-12-11T23:55:34-08:00] user: "Hello."
      [2026-12-11T23:55:42-08:00] user: "Create a new file."
      [2026-12-11T23:55:44-08:00] talker: "To help you set this up,"
      </talker_agent_context>
    """.trimIndent()
    assertEquals("\uD83C\uDF99 Create a new file.", cleanUserPromptText(wrapped))
    assertEquals("plain prompt", cleanUserPromptText("plain prompt"))
  }

  @Test
  fun appendVoiceCaption_insertsSpaceAfterPunctuationBeforeWord() {
    var out = appendVoiceCaption("", "To set up this new file,")
    out = appendVoiceCaption(out, "I'll handle that right away.")
    out = appendVoiceCaption(out, "What filename would you like?")
    assertEquals(
      "To set up this new file, I'll handle that right away. What filename would you like?",
      out,
    )
  }
}
