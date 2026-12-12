package com.example.antigravityremote.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.antigravityremote.data.SearchTaskHit
import com.example.antigravityremote.data.TaskSummary
import com.example.antigravityremote.ui.RemoteUiState
import com.example.antigravityremote.ui.components.AntigravityBottomBar
import com.example.antigravityremote.ui.components.AntigravityTopBar
import com.example.antigravityremote.ui.components.MainTab
import com.example.antigravityremote.ui.components.formatRelativeTime
import com.example.antigravityremote.ui.theme.AgyBg
import com.example.antigravityremote.ui.theme.AgyBlue
import com.example.antigravityremote.ui.theme.AgyBorder
import com.example.antigravityremote.ui.theme.AgyMuted
import com.example.antigravityremote.ui.theme.AgyRed
import com.example.antigravityremote.ui.theme.AgySurface
import com.example.antigravityremote.ui.theme.AgySurfaceAlt
import com.example.antigravityremote.ui.theme.AgyText

internal fun filterTasksLocally(tasks: List<TaskSummary>, query: String): List<TaskSummary> {
  val q = query.trim()
  if (q.isEmpty()) return tasks
  return tasks.filter { task ->
    task.title.contains(q, ignoreCase = true) ||
      task.preview.contains(q, ignoreCase = true) ||
      task.id.contains(q, ignoreCase = true)
  }
}

internal fun splitPinnedTasks(
  tasks: List<TaskSummary>,
  pinnedIds: Set<String>,
): Pair<List<TaskSummary>, List<TaskSummary>> {
  val pinned = tasks.filter { it.pinned || pinnedIds.contains(it.id) }
  val unpinned = tasks.filterNot { it.pinned || pinnedIds.contains(it.id) }
  return pinned to unpinned
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConversationListScreen(
  state: RemoteUiState,
  onSelectTask: (String) -> Unit,
  onCreateTask: (String, String, String) -> Unit,
  onRefresh: () -> Unit,
  onSearchQueryChange: (String) -> Unit = {},
  onTogglePin: (String) -> Unit = {},
  onStartInProject: (String) -> Unit = {},
  onSelectTab: (MainTab) -> Unit,
) {
  val isSearchActive = state.searchQuery.isNotBlank()
  val localMatches = remember(state.tasks, state.searchQuery) {
    filterTasksLocally(state.tasks, state.searchQuery)
  }
  val (pinnedTasks, unpinnedTasks) = remember(state.tasks, state.pinnedTaskIds) {
    splitPinnedTasks(state.tasks, state.pinnedTaskIds)
  }
  var pinnedSectionExpanded by remember { mutableStateOf(true) }
  var projectsSectionExpanded by remember { mutableStateOf(true) }
  var showAllProjects by remember { mutableStateOf(false) }
  var expandedProjects by remember { mutableStateOf(setOf<String>()) }
  val projectGroups = remember(unpinnedTasks) {
    unpinnedTasks
      .filter { it.workspaceName.isNotBlank() }
      .groupBy { it.workspacePath.ifBlank { it.workspaceName } }
      .entries
      .toList()
  }
  val standaloneTasks = remember(unpinnedTasks) {
    unpinnedTasks.filter { it.workspaceName.isBlank() }
  }

  Scaffold(
    containerColor = AgyBg,
    topBar = {
      AntigravityTopBar(
        title = "Antigravity",
        trailingText = "✎",
        onTrailingClick = { onSelectTab(MainTab.Chat) },
      )
    },
    bottomBar = {
      AntigravityBottomBar(activeTab = MainTab.Projects, onSelect = onSelectTab)
    },
  ) { padding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding),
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

      ConversationSearchBar(
        query = state.searchQuery,
        onQueryChange = onSearchQueryChange,
      )

      LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 12.dp),
      ) {
        if (isSearchActive) {
          if (localMatches.isNotEmpty()) {
            item {
              SectionHeader(title = "CONVERSATIONS", trailing = "↻", onTrailingClick = onRefresh)
            }
            itemsIndexed(localMatches, key = { _, t -> "local_${t.id}" }) { index, task ->
              ConversationRow(
                task = task,
                highlighted = index == 0 || task.id == state.selectedTaskId,
                isPinned = task.pinned || state.pinnedTaskIds.contains(task.id),
                onTogglePin = { onTogglePin(task.id) },
                onClick = { onSelectTask(task.id) },
              )
            }
          }

          if (state.isSearching && state.searchResults.isEmpty()) {
            item {
              Text(
                text = "Searching transcripts…",
                color = AgyMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
              )
            }
          }

          if (state.searchResults.isNotEmpty()) {
            item {
              SectionHeader(title = "TRANSCRIPT MATCHES", trailing = "", onTrailingClick = {})
            }
            items(state.searchResults, key = { hit -> "hit_${hit.id}" }) { hit ->
              SearchResultRow(
                hit = hit,
                highlighted = hit.id == state.selectedTaskId,
                onClick = { onSelectTask(hit.id) },
              )
            }
          }

          if (!state.isSearching && localMatches.isEmpty() && state.searchResults.isEmpty()) {
            item {
              Text(
                text = "No conversations match \"${state.searchQuery.trim()}\"",
                color = AgyMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
              )
            }
          }
        } else {
          if (pinnedTasks.isNotEmpty()) {
            item(key = "pinned_section_hdr") {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { pinnedSectionExpanded = !pinnedSectionExpanded }
                  .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    text = if (pinnedSectionExpanded) "▾" else "▸",
                    color = AgyMuted,
                    fontSize = 12.sp,
                  )
                  Text(
                    text = "PINNED (${pinnedTasks.size})",
                    color = AgyMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                  )
                }
              }
            }
            if (pinnedSectionExpanded) {
              itemsIndexed(pinnedTasks, key = { _, t -> "pin_${t.id}" }) { _, task ->
                ConversationRow(
                  task = task,
                  highlighted = task.id == state.selectedTaskId,
                  isPinned = true,
                  onTogglePin = { onTogglePin(task.id) },
                  onClick = { onSelectTask(task.id) },
                )
              }
            }
            item {
              HorizontalDivider(color = AgyBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))
            }
          }

          if (projectGroups.isNotEmpty()) {
            val maxInitialProjects = 5
            val visibleProjects = if (showAllProjects) projectGroups else projectGroups.take(maxInitialProjects)
            item(key = "projects_section_hdr") {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { projectsSectionExpanded = !projectsSectionExpanded }
                  .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    text = if (projectsSectionExpanded) "▾" else "▸",
                    color = AgyMuted,
                    fontSize = 12.sp,
                  )
                  Text(
                    text = "PROJECTS (${projectGroups.size})",
                    color = AgyMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                  )
                }
                Text(
                  text = "↻",
                  color = AgyMuted,
                  fontSize = 16.sp,
                  modifier = Modifier.clickable(onClick = onRefresh).padding(horizontal = 4.dp),
                )
              }
            }
            if (projectsSectionExpanded) {
              for ((wsPath, groupTasks) in visibleProjects) {
                val wsName = groupTasks.firstOrNull()?.workspaceName ?: wsPath
                val isExpanded = expandedProjects.contains(wsPath)
                item(key = "proj_hdr_$wsPath") {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .clickable {
                        expandedProjects = if (isExpanded) {
                          expandedProjects - wsPath
                        } else {
                          expandedProjects + wsPath
                        }
                      }
                      .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                      modifier = Modifier.weight(1f).padding(end = 8.dp),
                    ) {
                      Text(
                        text = if (isExpanded) "▾" else "▸",
                        color = AgyMuted,
                        fontSize = 13.sp,
                      )
                      Text(
                        text = "📁  $wsName",
                        color = if (isExpanded) AgyText else AgyMuted,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                      )
                      Text(
                        text = "${groupTasks.size}",
                        color = AgyMuted.copy(alpha = 0.7f),
                        fontSize = 11.sp,
                      )
                    }
                    Text(
                      text = "+",
                      color = AgyMuted,
                      fontSize = 16.sp,
                      modifier = Modifier
                        .clickable { onStartInProject(wsPath) }
                        .padding(horizontal = 4.dp),
                    )
                  }
                }
                if (isExpanded) {
                  itemsIndexed(groupTasks, key = { _, t -> "proj_${wsPath}_${t.id}" }) { _, task ->
                    ConversationRow(
                      task = task,
                      highlighted = task.id == state.selectedTaskId,
                      isPinned = false,
                      onTogglePin = { onTogglePin(task.id) },
                      onClick = { onSelectTask(task.id) },
                    )
                  }
                }
              }
              if (projectGroups.size > maxInitialProjects) {
                item(key = "projects_show_more") {
                  Text(
                    text = if (showAllProjects) {
                      "Show less"
                    } else {
                      "Show ${projectGroups.size - maxInitialProjects} more projects"
                    },
                    color = AgyBlue,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                      .fillMaxWidth()
                      .clickable { showAllProjects = !showAllProjects }
                      .padding(horizontal = 16.dp, vertical = 10.dp),
                  )
                }
              }
            }
            item {
              HorizontalDivider(color = AgyBorder.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))
            }
          }

          item {
            SectionHeader(title = "CONVERSATIONS", trailing = "+", onTrailingClick = { onSelectTab(MainTab.Chat) })
          }

          itemsIndexed(standaloneTasks, key = { _, t -> t.id }) { index, task ->
            ConversationRow(
              task = task,
              highlighted = (pinnedTasks.isEmpty() && projectGroups.isEmpty() && index == 0) || task.id == state.selectedTaskId,
              isPinned = false,
              onTogglePin = { onTogglePin(task.id) },
              onClick = { onSelectTask(task.id) },
            )
          }
        }
      }

      Surface(
        color = AgySurfaceAlt,
        border = BorderStroke(1.dp, AgyBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 10.dp)
          .clickable { onSelectTab(MainTab.Chat) },
      ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 13.dp)) {
          Text("+  New Conversation", color = AgyText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
      }
    }
  }
}

@Composable
private fun SectionHeader(
  title: String,
  trailing: String,
  onTrailingClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = title,
      color = AgyMuted,
      fontSize = 11.sp,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = 0.8.sp,
    )
    Text(
      text = trailing,
      color = AgyMuted,
      fontSize = 16.sp,
      modifier = Modifier.clickable(onClick = onTrailingClick).padding(horizontal = 4.dp),
    )
  }
}

@Composable
private fun ConversationRow(
  task: TaskSummary,
  highlighted: Boolean,
  isPinned: Boolean = false,
  onTogglePin: () -> Unit = {},
  onClick: () -> Unit,
) {
  Surface(
    color = if (highlighted) AgySurface else AgyBg,
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 13.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = if (isPinned) "★" else "☆",
        color = if (isPinned) AgyBlue else AgyMuted.copy(alpha = 0.65f),
        fontSize = 15.sp,
        modifier = Modifier
          .clickable(onClick = onTogglePin)
          .padding(end = 10.dp),
      )
      Text(
        text = task.title.ifBlank { task.preview }.ifBlank { task.id },
        color = AgyText,
        fontSize = 14.sp,
        fontWeight = if (highlighted) FontWeight.Medium else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(end = 12.dp),
      )
      if (task.needsAttention || task.status == "running") {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(AgyBlue))
      } else {
        Text(
          text = formatRelativeTime(task.modifiedAt),
          color = AgyMuted,
          fontSize = 12.sp,
        )
      }
    }
  }
}

@Composable
private fun ConversationSearchBar(
  query: String,
  onQueryChange: (String) -> Unit,
) {
  Surface(
    color = AgySurfaceAlt,
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, AgyBorder),
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 8.dp),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = "⌕",
        color = AgyMuted,
        fontSize = 16.sp,
      )
      Box(modifier = Modifier.weight(1f)) {
        if (query.isEmpty()) {
          Text(
            text = "Search conversations…",
            color = AgyMuted,
            fontSize = 13.sp,
          )
        }
        BasicTextField(
          value = query,
          onValueChange = onQueryChange,
          singleLine = true,
          textStyle = TextStyle(color = AgyText, fontSize = 13.sp),
          cursorBrush = SolidColor(AgyBlue),
          modifier = Modifier.fillMaxWidth(),
        )
      }
      if (query.isNotEmpty()) {
        Text(
          text = "✕",
          color = AgyMuted,
          fontSize = 13.sp,
          modifier = Modifier
            .clickable { onQueryChange("") }
            .padding(horizontal = 4.dp),
        )
      }
    }
  }
}

@Composable
private fun SearchResultRow(
  hit: SearchTaskHit,
  highlighted: Boolean,
  onClick: () -> Unit,
) {
  Surface(
    color = if (highlighted) AgySurface else AgyBg,
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 11.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = hit.title.ifBlank { hit.id },
          color = AgyText,
          fontSize = 14.sp,
          fontWeight = FontWeight.Medium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        if (hit.lastModifiedTime.isNotBlank()) {
          Text(
            text = formatRelativeTime(hit.lastModifiedTime),
            color = AgyMuted,
            fontSize = 12.sp,
          )
        }
      }
      if (hit.snippet.isNotBlank()) {
        Spacer(Modifier.height(3.dp))
        Text(
          text = hit.snippet,
          color = AgyMuted,
          fontSize = 12.sp,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
