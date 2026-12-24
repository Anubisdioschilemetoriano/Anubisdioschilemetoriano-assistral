package org.anubisblack.assistral.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

// Paleta del spec ANUBIS BLACK OMEGA: obsidiana · oro · carnelian · marfil.
val Obsidian = Color(0xFF070604)
val Obsidian2 = Color(0xFF0C0A07)
val Panel = Color(0xFF100E0A)
val Panel2 = Color(0xFF16130E)
val Line = Color(0xFF2A2418)
val Ink = Color(0xFFF5F0E6)          // marfil
val Dim = Color(0xFFB5A27A)
val Gold = Color(0xFFC9A227)
val GoldDark = Color(0xFFA67C1A)
val Carnelian = Color(0xFFB03A2E)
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
    // Los menús desplegables y diálogos toman estos contenedores: sin esto salen en gris Material.
    surfaceContainer = Panel2,
    surfaceContainerHigh = Panel2,
    surfaceContainerHighest = Panel2,
    outline = Line,
    error = Red
)

private fun TextStyle.mono(weight: FontWeight? = null) =
    copy(fontFamily = FontFamily.Monospace, fontWeight = weight ?: fontWeight)

/** Tipografía monoespaciada técnica; los títulos con peso alto. */
private val OmegaTypography = Typography().let { t ->
    t.copy(
        displayLarge = t.displayLarge.mono(FontWeight.Black),
        displayMedium = t.displayMedium.mono(FontWeight.Black),
        displaySmall = t.displaySmall.mono(FontWeight.Black),
        headlineLarge = t.headlineLarge.mono(FontWeight.Black),
        headlineMedium = t.headlineMedium.mono(FontWeight.Black),
        headlineSmall = t.headlineSmall.mono(FontWeight.Black),
        titleLarge = t.titleLarge.mono(FontWeight.Black),
        titleMedium = t.titleMedium.mono(FontWeight.ExtraBold),
        titleSmall = t.titleSmall.mono(FontWeight.ExtraBold),
        bodyLarge = t.bodyLarge.mono(),
        bodyMedium = t.bodyMedium.mono(),
        bodySmall = t.bodySmall.mono(),
        labelLarge = t.labelLarge.mono(FontWeight.Bold),
        labelMedium = t.labelMedium.mono(FontWeight.Bold),
        labelSmall = t.labelSmall.mono(FontWeight.Bold)
    )
}

@Composable
fun AnubisTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = OmegaScheme, typography = OmegaTypography, content = content)
}
