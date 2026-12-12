package com.example.antigravityremote.ui.components

import com.example.antigravityremote.data.PermissionPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgyFormatTest {
  @Test
  fun formatResetCountdown_formatsDaysHoursAndMinutes() {
    val base = parseUtcIsoMillis("2026-12-11T18:45:00Z")!!
    assertEquals(
      "Resets in 6d 21h",
      formatResetCountdown("2026-12-18T16:30:00Z", nowMillis = base),
    )
    assertEquals(
      "Resets in 2h 45m",
      formatResetCountdown("2026-12-11T21:30:00Z", nowMillis = base),
    )
    assertEquals(
      "Resets soon",
      formatResetCountdown("2026-12-11T18:00:00Z", nowMillis = base),
    )
  }

  @Test
  fun appendComposerToken_addsSpacingCleanly() {
    assertEquals("/plan ", appendComposerToken("", "/plan"))
    assertEquals("check @app/src/ ", appendComposerToken("check", "@app/src/"))
    assertEquals("check @app/src/ ", appendComposerToken("check ", "@app/src/"))
  }

  @Test
  fun parseComposerTrigger_detectsMentionAndActionWithoutFalsePositives() {
    val mention = parseComposerTrigger("inspect @ser")!!
    assertEquals('@', mention.kind)
    assertEquals(8, mention.startIndex)
    assertEquals("ser", mention.query)
    assertEquals(
      "inspect @antigravity-remote/src/server.js ",
      applyComposerTrigger("inspect @ser", mention, "@antigravity-remote/src/server.js"),
    )

    val action = parseComposerTrigger("/pl")!!
    assertEquals('/', action.kind)
    assertEquals(0, action.startIndex)
    assertEquals("pl", action.query)

    val nestedMention = parseComposerTrigger("@folder/sub")!!
    assertEquals('@', nestedMention.kind)
    assertEquals("folder/sub", nestedMention.query)

    assertNull(parseComposerTrigger("foo@bar.com"))
    assertNull(parseComposerTrigger("src/index.js"))
    assertNull(parseComposerTrigger("/a/b"))
    assertNull(parseComposerTrigger("check "))
  }

  @Test
  fun permissionPresetFromId_mapsAllModesWithTurboFallback() {
    assertEquals(PermissionPreset.REQUEST_REVIEW, PermissionPreset.fromId("request_review"))
    assertEquals(PermissionPreset.DEFAULT, PermissionPreset.fromId("default"))
    assertEquals(PermissionPreset.AUTO, PermissionPreset.fromId("auto"))
    assertEquals(PermissionPreset.TURBO, PermissionPreset.fromId("turbo"))
    assertEquals(PermissionPreset.TURBO, PermissionPreset.fromId("unknown"))
  }
}
