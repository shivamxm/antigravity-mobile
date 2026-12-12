package com.example.antigravityremote

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.example.antigravityremote.data.ComposerDraft
import com.example.antigravityremote.ui.RemoteViewModel
import com.example.antigravityremote.ui.components.MainTab
import com.example.antigravityremote.ui.screens.AutomationsScreen
import com.example.antigravityremote.ui.screens.ConnectScreen
import com.example.antigravityremote.ui.screens.ConversationListScreen
import com.example.antigravityremote.ui.screens.HomeWelcomeScreen
import com.example.antigravityremote.ui.screens.TaskDetailScreen
import com.example.antigravityremote.ui.screens.TerminalScreen

@Composable
fun MainNavigation(viewModel: RemoteViewModel) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val initialKeys: List<NavKey> = if (!state.configured) {
    listOf(Connect)
  } else {
    val baseRoute: NavKey = when (viewModel.savedLastTab) {
      MainTab.Projects.name -> TaskList
      MainTab.Terminal.name -> TerminalRoute
      MainTab.Automations.name -> Automations
      else -> HomeWelcome
    }
    val savedTaskId = viewModel.savedLastTaskId
    if (savedTaskId.isNotBlank()) {
      listOf(baseRoute, TaskDetailRoute(savedTaskId))
    } else {
      listOf(baseRoute)
    }
  }
  val backStack = rememberNavBackStack(*initialKeys.toTypedArray())

  LaunchedEffect(state.configured) {
    if (state.configured && backStack.lastOrNull() == Connect && backStack.size == 1) {
      backStack.clear()
      backStack.add(HomeWelcome)
    }
  }

  LaunchedEffect(state.pendingNotificationTaskId, state.configured) {
    val targetId = state.pendingNotificationTaskId
    if (state.configured && !targetId.isNullOrBlank()) {
      viewModel.consumePendingNotificationTask()
      val top = backStack.lastOrNull()
      if (top !is TaskDetailRoute || top.taskId != targetId) {
        backStack.add(TaskDetailRoute(targetId))
      }
    }
  }

  fun switchTab(tab: MainTab) {
    viewModel.clearSelection()
    if (tab != MainTab.Settings) {
      viewModel.setLastTab(tab.name)
    }
    val target: NavKey = when (tab) {
      MainTab.Chat -> HomeWelcome
      MainTab.Projects -> TaskList
      MainTab.Terminal -> TerminalRoute
      MainTab.Automations -> Automations
      MainTab.Settings -> Connect
    }
    if (backStack.lastOrNull() != target) {
      backStack.clear()
      backStack.add(target)
    }
  }

  NavDisplay(
    backStack = backStack,
    onBack = {
      if (backStack.lastOrNull() is TaskDetailRoute) {
        viewModel.clearSelection()
      }
      if (backStack.size > 1) {
        backStack.removeLastOrNull()
      }
    },
    entryProvider = entryProvider {
      entry<Connect> {
        ConnectScreen(
          state = state,
          onConnect = { url, token ->
            viewModel.connect(url, token) {
              backStack.clear()
              backStack.add(HomeWelcome)
            }
          },
          onParsePairing = { viewModel.applyPairingInput(it) },
          onDiscoverLan = { onFound, onNotFound -> viewModel.findLanBridge(onFound, onNotFound) },
          onSelectTab = { switchTab(it) },
        )
      }
      entry<HomeWelcome> {
        HomeWelcomeScreen(
          state = state,
          onContinueLast = {
            val firstId = state.tasks.firstOrNull()?.id
            if (firstId != null) {
              viewModel.selectTask(firstId)
              backStack.add(TaskDetailRoute(firstId))
            }
          },
          onBrowseProjects = { switchTab(MainTab.Projects) },
          onStartNew = { prompt, model, images ->
            viewModel.createTask(prompt, "", model, images) { id ->
              backStack.add(TaskDetailRoute(id))
            }
          },
          onModelChange = viewModel::setSelectedModel,
          onWorkspaceChange = viewModel::setSelectedWorkspace,
          onCreateProject = { name -> viewModel.createProject(name) },
          onPermissionModeChange = viewModel::setPermissionMode,
          onLoadDraft = { viewModel.loadDraft("home") },
          onSaveDraft = { text, imgs -> viewModel.saveDraft("home", text, imgs) },
          onSelectTab = { switchTab(it) },
        )
      }
      entry<TaskList> {
        ConversationListScreen(
          state = state,
          onSelectTask = { id ->
            viewModel.selectTask(id)
            backStack.add(TaskDetailRoute(id))
          },
          onCreateTask = { prompt, title, model ->
            viewModel.createTask(prompt, title, model) { id ->
              backStack.add(TaskDetailRoute(id))
            }
          },
          onRefresh = viewModel::refreshAll,
          onSearchQueryChange = viewModel::setSearchQuery,
          onTogglePin = viewModel::togglePinTask,
          onStartInProject = { wsPath ->
            viewModel.setSelectedWorkspace(wsPath)
            switchTab(MainTab.Chat)
          },
          onSelectTab = { switchTab(it) },
        )
      }
      entry<TerminalRoute> {
        TerminalScreen(
          state = state,
          onRefresh = { viewModel.refreshTerminals() },
          onCreateTerminal = viewModel::createTerminal,
          onSelectTerminal = viewModel::selectTerminal,
          onPollActive = viewModel::pollActiveTerminal,
          onSendInput = viewModel::sendTerminalInput,
          onCloseTerminal = viewModel::closeTerminal,
          onClearOutput = viewModel::clearTerminalOutput,
          onKillHostProcess = viewModel::killHostProcess,
          onRefreshBridgeLogs = viewModel::refreshBridgeLogs,
          onSelectTab = { switchTab(it) },
        )
      }
      entry<Automations> {
        AutomationsScreen(
          state = state,
          onSelectTask = { id ->
            viewModel.selectTask(id)
            backStack.add(TaskDetailRoute(id))
          },
          onRunQuickPrompt = { prompt, title ->
            viewModel.createTask(prompt, title, state.selectedModel) { id ->
              backStack.add(TaskDetailRoute(id))
            }
          },
          onSelectTab = { switchTab(it) },
        )
      }
      entry<TaskDetailRoute> { route ->
        LaunchedEffect(route.taskId) {
          if (state.selectedTaskId != route.taskId) {
            viewModel.selectTask(route.taskId)
          }
        }
        TaskDetailScreen(
          state = state,
          onBack = {
            viewModel.clearSelection()
            if (backStack.size > 1) backStack.removeLastOrNull()
          },
          onRefresh = viewModel::refreshAll,
          onModelChange = viewModel::setSelectedModel,
          onPermissionModeChange = viewModel::setPermissionMode,
          onVoiceChange = viewModel::setSelectedVoice,
          onSendReply = viewModel::sendReply,
          onAbort = viewModel::abortCurrentTask,
          onSendQueuedNow = viewModel::sendQueuedNow,
          onEditQueuedMessage = viewModel::editQueuedMessage,
          onDeleteQueuedMessage = viewModel::deleteQueuedMessage,
          onSubmitOption = viewModel::submitOption,
          onSubmitMulti = viewModel::submitMultiResponses,
          onSkipInteraction = viewModel::skipInteraction,
          onSubmitPermission = viewModel::submitPermission,
          onSubmitRunCommand = viewModel::submitRunCommand,
          onOpenArtifact = viewModel::openArtifact,
          onCloseArtifact = viewModel::closeArtifact,
          onClearError = viewModel::clearError,
          onRequestRevert = viewModel::openRevertPreview,
          onConfirmRevert = viewModel::confirmRevert,
          onDismissRevert = viewModel::dismissRevertPreview,
          onLoadDraft = { id -> viewModel.loadDraft("task:$id") },
          onSaveDraft = { id, text, imgs -> viewModel.saveDraft("task:$id", text, imgs) },
          onOpenTerminal = {
            val title = state.selectedTask?.summary?.title?.take(20).orEmpty().ifBlank { "Terminal" }
            viewModel.createTerminal(
              title = title,
              cwd = state.selectedWorkspace,
              conversationId = route.taskId,
            )
            switchTab(MainTab.Terminal)
          },
        )
      }
    },
  )
}
