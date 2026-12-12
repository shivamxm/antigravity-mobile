package com.example.antigravityremote.data

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val DISCOVERY_REQUEST = "AGY_DISCOVER"
private const val DEFAULT_DISCOVERY_PORT = 8788
private const val DEFAULT_BRIDGE_PORT = 8787

internal data class DiscoveryHit(
  val urls: List<String>,
  val primaryUrl: String,
  val tokenHint: String,
  val port: Int,
)

internal fun computeTokenHint(token: String): String {
  if (token.isBlank()) return ""
  val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
  return digest.take(4).joinToString("") { "%02x".format(it) }
}

internal fun parseDiscoveryPacket(jsonText: String, sourceHost: String): DiscoveryHit? {
  val serviceMatch = Regex(""""service"\s*:\s*"([^"]+)"""").find(jsonText)
  if (serviceMatch?.groupValues?.getOrNull(1) != "antigravity-remote") return null

  val port = Regex(""""port"\s*:\s*(\d+)""").find(jsonText)
    ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: DEFAULT_BRIDGE_PORT
  val primaryUrl = Regex(""""primaryUrl"\s*:\s*"([^"]*)"""").find(jsonText)
    ?.groupValues?.getOrNull(1).orEmpty().trim().trimEnd('/')
  val tokenHint = Regex(""""tokenHint"\s*:\s*"([^"]*)"""").find(jsonText)
    ?.groupValues?.getOrNull(1).orEmpty().trim()
  val urlsRaw = Regex(""""urls"\s*:\s*\[([^\]]*)]""").find(jsonText)
    ?.groupValues?.getOrNull(1).orEmpty()
  val urls = Regex(""""([^"]+)"""").findAll(urlsRaw)
    .map { it.groupValues[1].trim().trimEnd('/') }
    .filter { it.isNotBlank() }
    .toMutableList()

  if (primaryUrl.isNotBlank() && !urls.contains(primaryUrl)) {
    urls.add(0, primaryUrl)
  }
  val hostClean = sourceHost.trim().trimStart('/')
  if (hostClean.isNotBlank() && hostClean != "0.0.0.0") {
    val hostUrl = "http://$hostClean:$port"
    if (!urls.contains(hostUrl)) urls.add(hostUrl)
  }
  if (urls.isEmpty()) return null

  return DiscoveryHit(
    urls = urls,
    primaryUrl = primaryUrl.ifBlank { urls.first() },
    tokenHint = tokenHint,
    port = port,
  )
}

internal fun collectBroadcastAddresses(): List<InetAddress> {
  val targets = linkedSetOf<InetAddress>()
  runCatching { targets.add(InetAddress.getByName("255.255.255.255")) }
  runCatching {
    val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
    while (ifaces.hasMoreElements()) {
      val iface = ifaces.nextElement()
      if (!iface.isUp || iface.isLoopback) continue
      for (addr in iface.interfaceAddresses) {
        val bcast = addr.broadcast ?: continue
        targets.add(bcast)
      }
    }
  }
  return targets.toList()
}

suspend fun discoverBridgeUrls(
  token: String = "",
  discoveryPort: Int = DEFAULT_DISCOVERY_PORT,
  timeoutMs: Int = 900,
): List<String> = withContext(Dispatchers.IO) {
  val hint = computeTokenHint(token)
  val hits = mutableListOf<DiscoveryHit>()
  val targets = collectBroadcastAddresses()
  val requestBytes = DISCOVERY_REQUEST.toByteArray(Charsets.UTF_8)

  DatagramSocket().use { socket ->
    socket.broadcast = true
    socket.soTimeout = 250

    fun sendProbes() {
      for (addr in targets) {
        runCatching {
          socket.send(DatagramPacket(requestBytes, requestBytes.size, addr, discoveryPort))
        }
      }
    }

    sendProbes()
    var resent = false
    val start = System.currentTimeMillis()
    val buf = ByteArray(4096)

    while (System.currentTimeMillis() - start < timeoutMs) {
      val pkt = DatagramPacket(buf, buf.size)
      try {
        socket.receive(pkt)
        val body = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8)
        val parsed = parseDiscoveryPacket(body, pkt.address?.hostAddress.orEmpty())
        if (parsed != null) {
          hits.add(parsed)
          if (hint.isNotEmpty() && parsed.tokenHint == hint) break
        }
      } catch (_: SocketTimeoutException) {
        if (!resent) {
          resent = true
          sendProbes()
        }
      } catch (_: Exception) {
        break
      }
    }
  }

  val ordered = linkedSetOf<String>()
  val sortedHits = if (hint.isNotEmpty()) {
    hits.sortedByDescending { it.tokenHint == hint }
  } else {
    hits
  }
  for (h in sortedHits) {
    ordered.addAll(h.urls)
  }
  ordered.add("http://127.0.0.1:$DEFAULT_BRIDGE_PORT")
  ordered.toList()
}
