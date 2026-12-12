package com.example.antigravityremote.data

import android.content.Context

class ConnectionStore(context: Context) {
  private val prefs = context.getSharedPreferences("agy_remote_prefs", Context.MODE_PRIVATE)

  var serverUrl: String
    get() = prefs.getString("server_url", "") ?: ""
    set(value) {
      prefs.edit().putString("server_url", value.trim().trimEnd('/')).apply()
    }

  var token: String
    get() = prefs.getString("token", "") ?: ""
    set(value) {
      prefs.edit().putString("token", value.trim()).apply()
    }

  var permissionMode: String
    get() = prefs.getString("permission_mode", PermissionPreset.TURBO.id) ?: PermissionPreset.TURBO.id
    set(value) {
      prefs.edit().putString("permission_mode", PermissionPreset.fromId(value).id).apply()
    }

  var voiceName: String
    get() = prefs.getString("voice_name", "Fola")?.takeIf { it.isNotBlank() } ?: "Fola"
    set(value) {
      prefs.edit().putString("voice_name", value.ifBlank { "Fola" }).apply()
    }

  var voiceChosen: Boolean
    get() = prefs.getBoolean("voice_chosen", false)
    set(value) {
      prefs.edit().putBoolean("voice_chosen", value).apply()
    }

  var pinnedTaskIds: Set<String>
    get() = prefs.getStringSet("pinned_task_ids", emptySet())?.toSet() ?: emptySet()
    set(value) {
      prefs.edit().putStringSet("pinned_task_ids", value.toSet()).apply()
    }

  var lastWorkspace: String
    get() = prefs.getString("last_workspace", "") ?: ""
    set(value) {
      prefs.edit().putString("last_workspace", value).apply()
    }

  var lastTaskId: String
    get() = prefs.getString("last_task_id", "") ?: ""
    set(value) {
      prefs.edit().putString("last_task_id", value).apply()
    }

  var lastTab: String
    get() = prefs.getString("last_tab", "Chat") ?: "Chat"
    set(value) {
      prefs.edit().putString("last_tab", value).apply()
    }

  fun clear() {
    prefs.edit().clear().apply()
  }
}
