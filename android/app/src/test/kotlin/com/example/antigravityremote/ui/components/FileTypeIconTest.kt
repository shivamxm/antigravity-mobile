package com.example.antigravityremote.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FileTypeIconTest {
  @Test
  fun detectFileIconKind_identifiesExtensionsAndStripsLineRanges() {
    assertEquals(FileIconKind.KOTLIN, detectFileIconKind("TaskDetailScreen.kt #L215-250"))
    assertEquals(FileIconKind.JS, detectFileIconKind("src/interactions.js"))
    assertEquals(FileIconKind.JS_TEST, detectFileIconKind("interactions.test.js #L1-85"))
    assertEquals(FileIconKind.IMAGE, detectFileIconKind("phone_v20_running.png"))
    assertEquals(FileIconKind.GRADLE, detectFileIconKind("app/build.gradle.kts"))
    assertNull(detectFileIconKind(".kt"))
    assertNull(detectFileIconKind(".png"))
    assertNull(detectFileIconKind("npm test"))
    assertNull(detectFileIconKind("update_steps"))
  }
}
