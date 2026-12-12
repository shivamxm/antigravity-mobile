package com.example.antigravityremote.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AgyBg = Color(0xFF111214)
val AgySurface = Color(0xFF1A1B1E)
val AgySurfaceAlt = Color(0xFF232429)
val AgyBorder = Color(0xFF2B2D33)
val AgyText = Color(0xFFF2F3F5)
val AgyMuted = Color(0xFF8B8E95)
val AgyBlue = Color(0xFF5A9BFF)
val AgyBlueStrong = Color(0xFF4C8BF5)
val AgyGreen = Color(0xFF34D399)
val AgyAmber = Color(0xFFFBBF24)
val AgyRed = Color(0xFFF87171)

private val AgyDarkScheme = darkColorScheme(
  primary = AgyText,
  onPrimary = AgyBg,
  primaryContainer = AgySurfaceAlt,
  onPrimaryContainer = AgyText,
  secondary = AgyBlue,
  background = AgyBg,
  onBackground = AgyText,
  surface = AgySurface,
  onSurface = AgyText,
  surfaceVariant = AgySurfaceAlt,
  onSurfaceVariant = AgyMuted,
  outline = AgyBorder,
  error = AgyRed,
)

@Composable
fun AntigravityRemoteTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = AgyDarkScheme,
    typography = Typography,
    content = content,
  )
}
