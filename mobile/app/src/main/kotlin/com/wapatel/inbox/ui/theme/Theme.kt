package com.wapatel.inbox.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val WaRail = Color(0xFF0B3B33)
val WaAccent = Color(0xFF0B7A62)
val WaAccentBright = Color(0xFF00A884)
val WaWallpaper = Color(0xFFEFEAE2)
val WaOutBubble = Color(0xFFD9FDD3)
val WaNoteBg = Color(0xFFFFF4D6)
val WaNoteText = Color(0xFF7A5300)
val WaBg = Color(0xFFF0F2F5)
val WaMuted = Color(0xFF54656F)
val WaBorder = Color(0xFFE2E6E9)

private val WaColors = lightColorScheme(
  primary = WaAccent,
  onPrimary = Color.White,
  primaryContainer = Color(0xFFD8F3EA),
  onPrimaryContainer = Color(0xFF0B5E4C),
  secondary = WaRail,
  onSecondary = Color.White,
  background = WaBg,
  onBackground = Color(0xFF111B21),
  surface = Color.White,
  onSurface = Color(0xFF111B21),
  surfaceVariant = WaBg,
  onSurfaceVariant = WaMuted,
  error = Color(0xFFC0392B),
)

@Composable
fun WAInboxTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = WaColors,
    typography = Typography(),
    content = content,
  )
}
