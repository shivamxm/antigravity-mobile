package com.example.antigravityremote.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.antigravityremote.MainActivity

object AgentNotificationHelper {
  const val CHANNEL_ID = "agy_agent_alerts"
  const val EXTRA_TASK_ID = "extra_task_id"

  fun ensureChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
      if (manager.getNotificationChannel(CHANNEL_ID) == null) {
        val channel = NotificationChannel(
          CHANNEL_ID,
          "Agent Alerts",
          NotificationManager.IMPORTANCE_HIGH,
        ).apply {
          description = "Alerts when an Antigravity agent finishes or needs approval"
        }
        manager.createNotificationChannel(channel)
      }
    }
  }

  private fun canPostNotifications(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= 33) {
      val granted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
      ) == PackageManager.PERMISSION_GRANTED
      if (!granted) return false
    }
    return NotificationManagerCompat.from(context).areNotificationsEnabled()
  }

  fun notifyTaskFinished(context: Context, taskId: String, title: String, preview: String) {
    val label = title.ifBlank { taskId }
    val body = preview.trim().ifBlank { "Agent completed its response." }
    post(
      context = context,
      taskId = taskId,
      notifId = (taskId.hashCode() and 0x7fffffff) xor 0x10000,
      title = "Finished · $label",
      body = body,
    )
  }

  fun notifyNeedsAttention(context: Context, taskId: String, title: String) {
    val label = title.ifBlank { taskId }
    post(
      context = context,
      taskId = taskId,
      notifId = (taskId.hashCode() and 0x7fffffff) xor 0x20000,
      title = "Needs your input · $label",
      body = "Waiting for permission approval or answer.",
    )
  }

  private fun post(
    context: Context,
    taskId: String,
    notifId: Int,
    title: String,
    body: String,
  ) {
    if (!canPostNotifications(context)) return
    ensureChannel(context)
    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(EXTRA_TASK_ID, taskId)
    }
    val pending = PendingIntent.getActivity(
      context,
      notifId,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.stat_notify_chat)
      .setContentTitle(title)
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setAutoCancel(true)
      .setContentIntent(pending)
      .build()
    try {
      NotificationManagerCompat.from(context).notify(notifId, notification)
    } catch (_: SecurityException) {
    }
  }
}
