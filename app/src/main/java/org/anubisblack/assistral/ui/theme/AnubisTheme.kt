package org.anubisblack.assistral.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Cámara negra · línea de oro fino · cornalina · marfil
val Obsidian = Color(0xFF070604)
val Obsidian2 = Color(0xFF0C0A07)
val Panel = Color(0xFF100E0A)
val Panel2 = Color(0xFF16130E)
val Line = Color(0xFF2A2418)
val Ink = Color(0xFFF3EAD7)
val Dim = Color(0xFFB5A27A)
val Gold = Color(0xFFD4AF37)
val GoldDark = Color(0xFFA67C1A)
val Carnelian = Color(0xFFC45C26)
val Red = Color(0xFFB33A3A)
val Amber = Color(0xFFD9A441)
val Green = Color(0xFF5A8F5A)
val Blue = Color(0xFF6A8A9A)

private val OmegaScheme = darkColorScheme(
    primary = Gold,
    onPrimary = Obsidian,
    secondary = Carnelian,
    onSecondary = Ink,
    background = Obsidian,
    onBackground = Ink,
    surface = Panel,
    onSurface = Ink,
    surfaceVariant = Panel2,
    onSurfaceVariant = Dim,
    outline = Line,
    error = Red
)

@Composable
fun AnubisTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = OmegaScheme, content = content)
}
