package com.example.antigravityremote

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable data object Connect : NavKey

@Serializable data object HomeWelcome : NavKey

@Serializable data object TaskList : NavKey

@Serializable data object TerminalRoute : NavKey

@Serializable data object Automations : NavKey

@Serializable data class TaskDetailRoute(val taskId: String) : NavKey
