package com.example.antigravityremote.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.antigravityremote.data.ComposerDraft
import com.example.antigravityremote.data.LocalImageAttachment
import com.example.antigravityremote.data.readCompressedImageAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.antigravityremote.ui.RemoteUiState
import com.example.antigravityremote.ui.components.AddContextSheet
import com.example.antigravityremote.ui.components.AntigravityBottomBar
import com.example.antigravityremote.ui.components.AntigravityComposer
import com.example.antigravityremote.ui.components.AntigravityTopBar
import com.example.antigravityremote.ui.components.AntigravityTriangleLogo
import com.example.antigravityremote.ui.components.MainTab
import com.example.antigravityremote.ui.components.appendComposerToken
import com.example.antigravityremote.ui.theme.AgyBg
import com.example.antigravityremote.ui.theme.AgyBorder
import com.example.antigravityremote.ui.theme.AgyMuted
import com.example.antigravityremote.ui.theme.AgySurface
import com.example.antigravityremote.ui.theme.AgySurfaceAlt
import com.example.antigravityremote.ui.theme.AgyText

@Composable
fun HomeWelcomeScreen(
  state: RemoteUiState,
  onContinueLast: () -> Unit,
  onBrowseProjects: () -> Unit,
  onStartNew: (String, String, List<LocalImageAttachment>) -> Unit,
  onModelChange: (String) -> Unit,
  onWorkspaceChange: (String) -> Unit = {},
  onCreateProject: (String) -> Unit = {},
  onPermissionModeChange: (String) -> Unit = {},
  onLoadDraft: suspend () -> ComposerDraft = { ComposerDraft() },
  onSaveDraft: (String, List<LocalImageAttachment>) -> Unit = { _, _ -> },
  onSelectTab: (MainTab) -> Unit,
) {
  var prompt by remember { mutableStateOf("") }
  val attachments = remember { mutableStateListOf<LocalImageAttachment>() }
  var draftLoaded by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    val draft = onLoadDraft()
    if (prompt.isEmpty() && attachments.isEmpty()) {
      prompt = draft.text
      attachments.addAll(draft.attachments)
    }
    draftLoaded = true
  }
  LaunchedEffect(draftLoaded, prompt, attachments.toList()) {
    if (draftLoaded) {
      onSaveDraft(prompt, attachments.toList())
    }
  }
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val photoPicker = rememberLauncherForActivityResult(
    ActivityResultContracts.PickMultipleVisualMedia(4),
  ) { uris ->
    if (uris.isNotEmpty()) {
      scope.launch {
        val loaded = withContext(Dispatchers.IO) {
          uris.mapNotNull { readCompressedImageAttachment(context, it) }
        }
        for (item in loaded) {
          if (attachments.size < 4) attachments.add(item)
        }
      }
    }
  }
  val name = state.health?.userName?.takeIf { it.isNotBlank() } ?: "there"

  Scaffold(
    containerColor = AgyBg,
    modifier = Modifier.fillMaxSize().imePadding(),
    topBar = {
      AntigravityTopBar(title = "Antigravity")
    },
    bottomBar = {
      AntigravityBottomBar(activeTab = MainTab.Chat, onSelect = onSelectTab)
    },
  ) { padding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      Box(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth(),
        contentAlignment = Alignment.Center,
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.padding(horizontal = 24.dp),
        ) {
          AntigravityTriangleLogo(size = 38.dp, color = AgySurfaceAlt)
          Spacer(Modifier.height(18.dp))
          Text(
            text = "Welcome back, $name.\nWhere should we pick up?",
            color = AgyText,
            fontSize = 20.sp,
            lineHeight = 27.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
          )
          Spacer(Modifier.height(24.dp))
          Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(),
          ) {
            WelcomeActionPill(
              text = "Continue last conversation",
              enabled = state.tasks.isNotEmpty(),
              onClick = onContinueLast,
            )
          }
        }
      }

      var showAddContext by remember { mutableStateOf(false) }

      AntigravityComposer(
        text = prompt,
        onTextChange = { prompt = it },
        selectedModel = state.selectedModel,
        onModelChange = onModelChange,
        models = state.models,
        modelsCatalog = state.modelsCatalog,
        contextCatalog = state.contextCatalog,
        selectedWorkspace = state.selectedWorkspace,
        onWorkspaceChange = onWorkspaceChange,
        onCreateProject = onCreateProject,
        onPlusClick = { showAddContext = true },
        onSend = {
          val p = prompt.trim()
          val imgs = attachments.toList()
          if (p.isNotEmpty() || imgs.isNotEmpty()) {
            prompt = ""
            attachments.clear()
            onSaveDraft("", emptyList())
            onStartNew(p, state.selectedModel, imgs)
          }
        },
        enabled = !state.isBusy,
        attachments = attachments,
        onRemoveAttachment = { idx ->
          if (idx in attachments.indices) attachments.removeAt(idx)
        },
        voiceServerUrl = state.serverUrl,
        voiceToken = state.token,
      )

      if (showAddContext) {
        AddContextSheet(
          contextCatalog = state.contextCatalog,
          onUploadPhotos = {
            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
          },
          onInsertToken = { token ->
            prompt = appendComposerToken(prompt, token)
          },
          onDismiss = { showAddContext = false },
        )
      }
    }
  }
}

@Composable
private fun WelcomeActionPill(
  text: String,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  Surface(
    color = AgySurface,
    border = BorderStroke(1.dp, AgyBorder),
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier
      .fillMaxWidth()
      .clickable(enabled = enabled, onClick = onClick),
  ) {
    Text(
      text = text,
      color = if (enabled) AgyMuted else AgyMuted.copy(alpha = 0.45f),
      fontSize = 14.sp,
      modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
    )
  }
}
