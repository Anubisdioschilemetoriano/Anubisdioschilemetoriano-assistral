package org.anubisblack.assistral.ui.theme

import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable

/** Campos de texto de la cabina: borde oro al enfocar, texto marfil y placeholder atenuado (no blanco). */
@Composable
fun omegaFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Gold, unfocusedBorderColor = Line, cursorColor = Gold,
    focusedTextColor = Ink, unfocusedTextColor = Ink,
    focusedPlaceholderColor = Dim, unfocusedPlaceholderColor = Dim
)
