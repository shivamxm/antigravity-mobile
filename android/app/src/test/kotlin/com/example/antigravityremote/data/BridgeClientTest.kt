package com.example.antigravityremote.data

import com.example.antigravityremote.ui.screens.filterTasksLocally
import com.example.antigravityremote.ui.screens.splitPinnedTasks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BridgeClientTest {
  @Test
  fun parsePairingInput_parsesJsonPayload() {
    val parsed = BridgeClient.parsePairingInput(
      """{"primaryUrl":"http://10.173.212.12:8787/","token":"abc123"}"""
    )
    assertEquals("http://10.173.212.12:8787" to "abc123", parsed)
  }

  @Test
  fun parsePairingInput_parsesDeepLinkUri() {
    val parsed = BridgeClient.parsePairingInput(
      "agy://pair?url=http%3A%2F%2F10.173.212.12%3A8787&token=tok_xyz"
    )
    assertEquals("http://10.173.212.12:8787" to "tok_xyz", parsed)
  }

  @Test
  fun parsePairingInput_rejectsInvalidInput() {
    assertNull(BridgeClient.parsePairingInput("not a pairing payload"))
  }

  @Test
  fun mergeUpsertSteps_updatesExistingAndInsertsNewSorted() {
    val existing = listOf(
      TranscriptStep(index = 0, type = "USER_INPUT", status = "DONE", source = "USER_EXPLICIT", model = "", text = "hi"),
      TranscriptStep(index = 1, type = "PLANNER_RESPONSE", status = "GENERATING", source = "MODEL", model = "", text = "hel"),
    )
    val incoming = listOf(
      TranscriptStep(index = 1, type = "PLANNER_RESPONSE", status = "DONE", source = "MODEL", model = "", text = "hello world"),
      TranscriptStep(index = 2, type = "ERROR_MESSAGE", status = "DONE", source = "SYSTEM", model = "", text = "Stopped"),
    )
    val merged = BridgeClient.mergeUpsertSteps(existing, incoming)
    assertEquals(3, merged.size)
    assertEquals("hello world", merged[1].text)
    assertEquals("DONE", merged[1].status)
    assertEquals(2, merged[2].index)
  }

  @Test
  fun truncateSteps_removesRevertedStepsWhilePreservingFreshEcho() {
    val steps = listOf(
      TranscriptStep(index = 0, type = "USER_INPUT", status = "DONE", source = "USER_EXPLICIT", model = "", text = "one"),
      TranscriptStep(index = 4, type = "PLANNER_RESPONSE", status = "DONE", source = "MODEL", model = "", text = "two"),
      TranscriptStep(index = 8, type = "USER_INPUT", status = "DONE", source = "USER_EXPLICIT", model = "", text = "three"),
      TranscriptStep(index = 1000001, type = "USER_INPUT", status = "DONE", source = "USER_EXPLICIT", model = "", text = "echo"),
    )
    val truncated = BridgeClient.truncateSteps(steps, totalSteps = 5)
    assertEquals(listOf(0, 4, 1000001), truncated.map { it.index })
  }

  @Test
  fun filterTasksLocally_matchesTitlePreviewAndIdCaseInsensitively() {
    val tasks = listOf(
      TaskSummary("id-1", "Voice Mode", "relay test", 10, "idle", false, false, ""),
      TaskSummary("id-2", "Revert Fix", "step index out of bounds", 5, "idle", false, false, ""),
    )
    assertEquals(listOf("id-1"), filterTasksLocally(tasks, "VOICE").map { it.id })
    assertEquals(listOf("id-2"), filterTasksLocally(tasks, "bounds").map { it.id })
    assertEquals(listOf("id-2"), filterTasksLocally(tasks, "id-2").map { it.id })
    assertEquals(emptyList<String>(), filterTasksLocally(tasks, "nonexistent").map { it.id })
    assertEquals(2, filterTasksLocally(tasks, "   ").size)
  }

  @Test
  fun splitPinnedTasks_separatesPinnedAndUnpinnedPreservingOrder() {
    val tasks = listOf(
      TaskSummary("id-1", "One", "", 1, "idle", false, false, ""),
      TaskSummary("id-2", "Two", "", 2, "idle", false, false, "", pinned = true),
      TaskSummary("id-3", "Three", "", 3, "idle", false, false, ""),
    )
    val (pinned, unpinned) = splitPinnedTasks(tasks, setOf("id-1"))
    assertEquals(listOf("id-1", "id-2"), pinned.map { it.id })
    assertEquals(listOf("id-3"), unpinned.map { it.id })
  }
}
