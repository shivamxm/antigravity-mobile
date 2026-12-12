package com.example.antigravityremote

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.example.antigravityremote.data.AgentNotificationHelper
import com.example.antigravityremote.ui.RemoteViewModel
import com.example.antigravityremote.ui.theme.AntigravityRemoteTheme

class MainActivity : ComponentActivity() {
  private val viewModel: RemoteViewModel by viewModels()
  private val notifPermissionLauncher = registerForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) { }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    AgentNotificationHelper.ensureChannel(this)
    requestNotificationPermissionIfNeeded()
    handleIncomingIntent(intent)
    enableEdgeToEdge()
    setContent {
      AntigravityRemoteTheme {
        Surface(
          modifier = Modifier.fillMaxSize(),
          color = MaterialTheme.colorScheme.background,
        ) {
          MainNavigation(viewModel = viewModel)
        }
      }
    }
  }

  override fun onStart() {
    super.onStart()
    viewModel.setAppForeground(true)
  }

  override fun onStop() {
    viewModel.setAppForeground(false)
    super.onStop()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleIncomingIntent(intent)
  }

  private fun requestNotificationPermissionIfNeeded() {
    if (Build.VERSION.SDK_INT >= 33) {
      val granted = ContextCompat.checkSelfPermission(
        this,
        Manifest.permission.POST_NOTIFICATIONS,
      ) == PackageManager.PERMISSION_GRANTED
      if (!granted) {
        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }

  private fun handleIncomingIntent(intent: Intent?) {
    val taskId = intent?.getStringExtra(AgentNotificationHelper.EXTRA_TASK_ID)
    if (!taskId.isNullOrBlank()) {
      viewModel.openTaskFromNotification(taskId)
      return
    }
    val dataString = intent?.dataString ?: return
    val parsed = viewModel.applyPairingInput(dataString) ?: return
    viewModel.connect(parsed.first, parsed.second)
  }
}
