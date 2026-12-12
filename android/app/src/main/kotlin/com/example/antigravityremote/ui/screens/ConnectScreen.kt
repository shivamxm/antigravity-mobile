package com.example.antigravityremote.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.antigravityremote.ui.RemoteUiState
import com.example.antigravityremote.ui.components.AntigravityBottomBar
import com.example.antigravityremote.ui.components.AntigravityTopBar
import com.example.antigravityremote.ui.components.MainTab
import com.example.antigravityremote.ui.theme.AgyBg
import com.example.antigravityremote.ui.theme.AgyBorder
import com.example.antigravityremote.ui.theme.AgyGreen
import com.example.antigravityremote.ui.theme.AgyMuted
import com.example.antigravityremote.ui.theme.AgyRed
import com.example.antigravityremote.ui.theme.AgySurface
import com.example.antigravityremote.ui.theme.AgyText
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ConnectScreen(
  state: RemoteUiState,
  onConnect: (String, String) -> Unit,
  onParsePairing: (String) -> Pair<String, String>?,
  onDiscoverLan: ((String) -> Unit, () -> Unit) -> Unit = { _, onNotFound -> onNotFound() },
  onSelectTab: ((MainTab) -> Unit)? = null,
) {
  var url by remember(state.serverUrl) {
    mutableStateOf(state.serverUrl)
  }
  var token by remember(state.token) { mutableStateOf(state.token) }
  var pairingPaste by remember { mutableStateOf("") }
  var showToken by remember { mutableStateOf(false) }
  var scanStatus by remember { mutableStateOf("") }
  val context = LocalContext.current

  fun startQrScan() {
    scanStatus = ""
    val options = GmsBarcodeScannerOptions.Builder()
      .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
      .enableAutoZoom()
      .build()
    GmsBarcodeScanning.getClient(context, options)
      .startScan()
      .addOnSuccessListener { barcode ->
        val raw = barcode.rawValue ?: ""
        val parsed = onParsePairing(raw)
        if (parsed != null) {
          url = parsed.first
          token = parsed.second
          onConnect(parsed.first, parsed.second)
        } else {
          scanStatus = "QR scanned, but it wasn't an Antigravity pairing code."
        }
      }
      .addOnFailureListener { err ->
        scanStatus = err.message ?: "QR scanner unavailable"
      }
  }

  Scaffold(
    containerColor = AgyBg,
    topBar = {
      AntigravityTopBar(title = "Settings")
    },
    bottomBar = {
      if (state.configured && onSelectTab != null) {
        AntigravityBottomBar(activeTab = MainTab.Settings, onSelect = onSelectTab)
      }
    },
  ) { padding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding)
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      if (state.errorBanner.isNotBlank()) {
        Card(
          colors = CardDefaults.cardColors(containerColor = AgyRed.copy(alpha = 0.14f)),
        ) {
          Text(
            text = state.errorBanner,
            color = AgyRed,
            modifier = Modifier.padding(12.dp),
            fontSize = 13.sp,
          )
        }
      }

      Card(
        colors = CardDefaults.cardColors(containerColor = AgySurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, AgyBorder),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text("Scan & Pair", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
          Text(
            "Open Token in http://127.0.0.1:8787 on your PC (or run 'npm run start:lan') and scan the QR code.",
            color = AgyMuted,
            fontSize = 12.sp,
          )
          Button(
            onClick = { startQrScan() },
            enabled = !state.isBusy,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Scan QR Code")
          }
          if (scanStatus.isNotBlank()) {
            Text(scanStatus, color = AgyRed, fontSize = 12.sp)
          }
          OutlinedTextField(
            value = pairingPaste,
            onValueChange = { value ->
              pairingPaste = value
              onParsePairing(value)?.let { (parsedUrl, parsedToken) ->
                url = parsedUrl
                token = parsedToken
              }
            },
            label = { Text("Or paste pairing URI / JSON") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }

      OutlinedTextField(
        value = url,
        onValueChange = { url = it },
        label = { Text("Bridge URL") },
        placeholder = { Text("http://10.x.x.x:8787") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        AssistChip(
          onClick = {
            scanStatus = "Searching Wi-Fi LAN…"
            onDiscoverLan(
              { foundUrl ->
                url = foundUrl
                scanStatus = ""
                if (token.isNotBlank()) onConnect(foundUrl, token)
              },
              {
                scanStatus = "No bridge found on Wi-Fi LAN (is npm run start:lan running?)"
              },
            )
          },
          label = { Text("Find Wi-Fi LAN") },
        )
        AssistChip(
          onClick = { url = "http://10.0.2.2:8787" },
          label = { Text("Emulator") },
        )
        AssistChip(
          onClick = { url = "http://127.0.0.1:8787" },
          label = { Text("USB ADB") },
        )
      }

      OutlinedTextField(
        value = token,
        onValueChange = { token = it },
        label = { Text("Bearer Token (.agy-remote-token)") },
        singleLine = true,
        visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
          TextButton(onClick = { showToken = !showToken }) {
            Text(if (showToken) "Hide" else "Show")
          }
        },
        modifier = Modifier.fillMaxWidth(),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = { onConnect(url, token) },
          enabled = !state.isBusy && url.isNotBlank() && token.isNotBlank(),
          modifier = Modifier.weight(1f),
        ) {
          if (state.isBusy) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.height(18.dp))
          } else {
            Text("Connect")
          }
        }
      }

      state.health?.let { hub ->
        val statusMsg = if (hub.pid != null) {
          "Connected (${if (hub.headless) "Headless" else "IDE"}) • PID ${hub.pid} • v${hub.version}"
        } else {
          "Bridge reachable • Antigravity offline"
        }
        Text(
          statusMsg,
          color = if (hub.pid != null) AgyGreen else AgyMuted,
          fontSize = 12.sp,
        )
      }

      Spacer(Modifier.height(4.dp))
      Text(
        "Tip: On your laptop, run 'npm run start:lan' to allow Wi-Fi connections, or use 'adb reverse tcp:8787 tcp:8787' over USB.",
        color = AgyMuted,
        fontSize = 12.sp,
      )
    }
  }
}
