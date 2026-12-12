package com.example.antigravityremote.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.antigravityremote.ui.RemoteUiState
import com.example.antigravityremote.ui.components.AntigravityBottomBar
import com.example.antigravityremote.ui.components.AntigravityTopBar
import com.example.antigravityremote.ui.components.MainTab
import com.example.antigravityremote.ui.theme.AgyBlue
import com.example.antigravityremote.ui.theme.AgyBg
import com.example.antigravityremote.ui.theme.AgyBorder
import com.example.antigravityremote.ui.theme.AgyMuted
import com.example.antigravityremote.ui.theme.AgySurface
import com.example.antigravityremote.ui.theme.AgyText

@Composable
fun AutomationsScreen(
  state: RemoteUiState,
  onSelectTask: (String) -> Unit,
  onRunQuickPrompt: (String, String) -> Unit,
  onSelectTab: (MainTab) -> Unit,
) {
  val activeTasks = state.tasks.filter { it.needsAttention || it.status == "running" }
  val presets = listOf(
    "Git Status" to "Check git status and summarize uncommitted changes in the workspace.",
    "Run Tests" to "Run the project's test suite and report any failures.",
    "Project Summary" to "Summarize the current project structure and recent changes.",
  )

  Scaffold(
    containerColor = AgyBg,
    topBar = {
      AntigravityTopBar(title = "Automations")
    },
    bottomBar = {
      AntigravityBottomBar(activeTab = MainTab.Automations, onSelect = onSelectTab)
    },
  ) { padding ->
    LazyColumn(
      modifier = Modifier.fillMaxSize().padding(padding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      item {
        Text(
          "NEEDS ATTENTION / ACTIVE",
          color = AgyMuted,
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
          letterSpacing = 0.8.sp,
        )
      }

      if (activeTasks.isEmpty()) {
        item {
          Text("No tasks currently waiting or running.", color = AgyMuted, fontSize = 13.sp)
        }
      } else {
        items(activeTasks, key = { it.id }) { task ->
          Surface(
            color = AgySurface,
            border = BorderStroke(1.dp, AgyBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().clickable { onSelectTask(task.id) },
          ) {
            Row(
              modifier = Modifier.padding(14.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(task.title.ifBlank { task.id }, color = AgyText, fontSize = 14.sp, modifier = Modifier.weight(1f))
              Text(if (task.needsAttention) "Attention" else "Running", color = AgyBlue, fontSize = 12.sp)
            }
          }
        }
      }

      item {
        Spacer(Modifier.height(8.dp))
        Text(
          "QUICK ACTIONS",
          color = AgyMuted,
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
          letterSpacing = 0.8.sp,
        )
      }

      items(presets, key = { it.first }) { (title, prompt) ->
        Surface(
          color = AgySurface,
          border = BorderStroke(1.dp, AgyBorder),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !state.isBusy) { onRunQuickPrompt(prompt, title) },
        ) {
          Column(modifier = Modifier.padding(14.dp)) {
            Text("⚡  $title", color = AgyText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text(prompt, color = AgyMuted, fontSize = 12.sp)
          }
        }
      }
    }
  }
}
