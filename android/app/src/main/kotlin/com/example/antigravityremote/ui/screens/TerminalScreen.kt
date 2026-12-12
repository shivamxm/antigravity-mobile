package com.example.antigravityremote.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.antigravityremote.ui.RemoteUiState
import com.example.antigravityremote.ui.components.AntigravityBottomBar
import com.example.antigravityremote.ui.components.AntigravityTopBar
import com.example.antigravityremote.ui.components.MainTab
import com.example.antigravityremote.ui.theme.AgyBg
import com.example.antigravityremote.ui.theme.AgyBlue
import com.example.antigravityremote.ui.theme.AgyBorder
import com.example.antigravityremote.ui.theme.AgyGreen
import com.example.antigravityremote.ui.theme.AgyMuted
import com.example.antigravityremote.ui.theme.AgyRed
import com.example.antigravityremote.ui.theme.AgySurface
import com.example.antigravityremote.ui.theme.AgySurfaceAlt
import com.example.antigravityremote.ui.theme.AgyText
import kotlinx.coroutines.delay

@Composable
fun TerminalScreen(
  state: RemoteUiState,
  onRefresh: () -> Unit,
  onCreateTerminal: (String, String, String) -> Unit,
  onSelectTerminal: (String) -> Unit,
  onPollActive: () -> Unit,
  onSendInput: (String, String, Boolean, String) -> Unit,
  onCloseTerminal: (String) -> Unit,
  onClearOutput: (String) -> Unit,
  onKillHostProcess: (Int) -> Unit = {},
  onRefreshBridgeLogs: () -> Unit = {},
  onSelectTab: (MainTab) -> Unit,
) {
  var commandInput by remember { mutableStateOf("") }
  val history = remember { mutableStateListOf<String>() }
  var historyIdx by remember { mutableIntStateOf(-1) }

  LaunchedEffect(state.configured) {
    if (state.configured) onRefresh()
  }

  val activeTerminal = state.terminals.firstOrNull { it.id == state.activeTerminalId }
    ?: state.terminals.firstOrNull()
  val activeId = activeTerminal?.id
  val activeOutput = if (activeId != null) state.terminalOutputs[activeId].orEmpty() else ""

  LaunchedEffect(activeId, state.configured) {
    if (!state.configured || activeId == null) return@LaunchedEffect
    while (true) {
      onPollActive()
      delay(600L)
    }
  }

  val outputScroll = rememberScrollState()
  LaunchedEffect(activeOutput.length, activeId) {
    outputScroll.animateScrollTo(outputScroll.maxValue)
  }

  fun submitCommand() {
    val tid = activeId ?: return
    val cmd = commandInput
    if (cmd.isNotBlank() && history.firstOrNull() != cmd) {
      history.add(0, cmd)
      if (history.size > 30) history.removeAt(history.lastIndex)
    }
    historyIdx = -1
    commandInput = ""
    onSendInput(tid, cmd, true, "")
  }

  Scaffold(
    containerColor = AgyBg,
    topBar = {
      AntigravityTopBar(
        title = "Terminal",
        trailingText = "+",
        onTrailingClick = { onCreateTerminal("", "", "") },
      )
    },
    bottomBar = {
      AntigravityBottomBar(activeTab = MainTab.Terminal, onSelect = onSelectTab)
    },
  ) { padding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding)
        .imePadding(),
    ) {
      if (state.errorBanner.isNotBlank()) {
        Surface(color = AgyRed.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
          Text(
            text = state.errorBanner,
            color = AgyRed,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
          )
        }
      }

      if (state.terminals.isNotEmpty()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          for (term in state.terminals) {
            val selected = term.id == activeId
            Surface(
              color = if (selected) AgySurface else AgySurfaceAlt,
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, if (selected) AgyBlue.copy(alpha = 0.7f) else AgyBorder),
              modifier = Modifier.clickable { onSelectTerminal(term.id) },
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Box(
                  modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (term.running) AgyGreen else AgyMuted),
                )
                Text(
                  text = term.title.ifBlank { term.shell.ifBlank { "Shell" } },
                  color = if (selected) AgyText else AgyMuted,
                  fontSize = 12.sp,
                  fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "✕",
                  color = AgyMuted,
                  fontSize = 11.sp,
                  modifier = Modifier
                    .clickable { onCloseTerminal(term.id) }
                    .padding(start = 2.dp),
                )
              }
            }
          }
        }
        HorizontalDivider(color = AgyBorder)
      }

      if (activeTerminal == null) {
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(24.dp),
          contentAlignment = Alignment.Center,
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = if (state.isCreatingTerminal) "Opening terminal…" else "No open terminals",
              color = AgyText,
              fontSize = 16.sp,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = if (state.isCreatingTerminal) "Starting PowerShell session…" else "Tap below to start a PowerShell session.",
              color = AgyMuted,
              fontSize = 13.sp,
            )
            if (!state.isCreatingTerminal) {
              Spacer(Modifier.height(4.dp))
              Button(
                onClick = { onCreateTerminal("", "", "") },
                colors = ButtonDefaults.buttonColors(containerColor = AgyBlue, contentColor = Color.White),
              ) {
                Text("Open Terminal")
              }
            }
          }
        }
      } else {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(AgySurfaceAlt)
            .padding(horizontal = 12.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "${activeTerminal.shell} • ${activeTerminal.cwd}",
            color = AgyMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
          )
          Text(
            text = if (activeTerminal.running) "running" else "exited (${activeTerminal.exitCode ?: 0})",
            color = if (activeTerminal.running) AgyGreen else AgyMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
          )
        }

        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .background(Color(0xFF0D0F13))
            .verticalScroll(outputScroll)
            .padding(12.dp),
        ) {
          SelectionContainer {
            Text(
              text = activeOutput.ifEmpty { "Waiting for output…" },
              color = Color(0xFFE6EDF3),
              fontSize = 12.sp,
              lineHeight = 17.sp,
              fontFamily = FontFamily.Monospace,
            )
          }
        }

        HorizontalDivider(color = AgyBorder)

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .background(AgyBg)
            .padding(horizontal = 12.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          TerminalQuickChip("Ctrl+C", tint = AgyRed) {
            onSendInput(activeTerminal.id, "", false, "SIGINT")
          }
          if (history.isNotEmpty()) {
            TerminalQuickChip("↑") {
              val nextIdx = (historyIdx + 1).coerceAtMost(history.lastIndex)
              historyIdx = nextIdx
              commandInput = history[nextIdx]
            }
            TerminalQuickChip("↓") {
              if (historyIdx > 0) {
                historyIdx--
                commandInput = history[historyIdx]
              } else {
                historyIdx = -1
                commandInput = ""
              }
            }
          }
          TerminalQuickChip("Clear") {
            onClearOutput(activeTerminal.id)
          }
          TerminalQuickChip("git status") {
            onSendInput(activeTerminal.id, "git status", true, "")
          }
          TerminalQuickChip("npm test") {
            onSendInput(activeTerminal.id, "npm test", true, "")
          }
          TerminalQuickChip("ls") {
            onSendInput(activeTerminal.id, "ls", true, "")
          }
        }

        Surface(
          color = AgySurfaceAlt,
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, AgyBorder),
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = ">",
              color = AgyBlue,
              fontSize = 14.sp,
              fontFamily = FontFamily.Monospace,
              fontWeight = FontWeight.Bold,
            )
            Box(modifier = Modifier.weight(1f)) {
              if (commandInput.isEmpty()) {
                Text(
                  text = if (activeTerminal.running) "Run command…" else "Terminal exited",
                  color = AgyMuted,
                  fontSize = 13.sp,
                  fontFamily = FontFamily.Monospace,
                )
              }
              BasicTextField(
                value = commandInput,
                onValueChange = { commandInput = it },
                enabled = activeTerminal.running,
                singleLine = true,
                textStyle = TextStyle(
                  color = AgyText,
                  fontSize = 13.sp,
                  fontFamily = FontFamily.Monospace,
                ),
                cursorBrush = SolidColor(AgyBlue),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submitCommand() }),
                modifier = Modifier.fillMaxWidth(),
              )
            }
            Surface(
              color = if (activeTerminal.running) AgyBlue else AgySurface,
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.clickable(enabled = activeTerminal.running) { submitCommand() },
            ) {
              Text(
                text = "Run",
                color = if (activeTerminal.running) Color.White else AgyMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun TerminalQuickChip(
  label: String,
  tint: Color = AgyText,
  onClick: () -> Unit,
) {
  Surface(
    color = AgySurface,
    shape = RoundedCornerShape(8.dp),
    border = BorderStroke(1.dp, AgyBorder),
    modifier = Modifier.clickable(onClick = onClick),
  ) {
    Text(
      text = label,
      color = tint,
      fontSize = 11.sp,
      fontFamily = FontFamily.Monospace,
      modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
    )
  }
}
