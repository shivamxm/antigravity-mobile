package com.example.antigravityremote.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BridgeDiscoveryTest {
  @Test
  fun parseDiscoveryPacket_extractsUrlsAndMatchesTokenHint() {
    val token = "0123456789abcdef0123456789abcdef0123456789abcdef"
    val hint = computeTokenHint(token)
    assertEquals(8, hint.length)

    val json = """
      {
        "service": "antigravity-remote",
        "port": 8787,
        "urls": ["http://192.168.1.50:8787"],
        "primaryUrl": "http://192.168.1.50:8787",
        "tokenHint": "$hint"
      }
    """.trimIndent()

    val parsed = parseDiscoveryPacket(json, "192.168.1.50")
    assertNotNull(parsed)
    assertEquals(hint, parsed!!.tokenHint)
    assertEquals(listOf("http://192.168.1.50:8787"), parsed.urls)
  }

  @Test
  fun parseDiscoveryPacket_ignoresNonBridgeResponses() {
    assertNull(parseDiscoveryPacket("""{"service":"other"}""", "10.0.0.2"))
  }
}
