package com.example.antigravityremote.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DraftStoreTest {
  @Test
  fun serializeAndDeserializeRoundTripsTextAndAttachments() {
    val attachments = listOf(
      LocalImageAttachment(
        uriString = "content://media/1",
        mimeType = "image/jpeg",
        name = "shot.jpg",
        base64Data = "AQIDBA==",
      ),
    )
    val json = serializeDraftJson("check this bug", attachments)
    val restored = deserializeDraftJson(json) { null }

    assertEquals("check this bug", restored.text)
    assertEquals(1, restored.attachments.size)
    assertEquals("shot.jpg", restored.attachments[0].name)
    assertEquals("AQIDBA==", restored.attachments[0].base64Data)
    assertEquals("content://media/1", restored.attachments[0].uriString)
  }

  @Test
  fun deserializeHandlesBlankOrCorruptJsonGracefully() {
    assertEquals(ComposerDraft(), deserializeDraftJson("") { null })
    assertEquals(ComposerDraft(), deserializeDraftJson("{broken") { null })
  }
}
