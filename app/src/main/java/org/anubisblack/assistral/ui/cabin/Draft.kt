package org.anubisblack.assistral.ui.cabin

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Borrador de la línea de entrada, compartido entre los menús de los botones y la terminal.
 * Solo la terminal lee [text], así que teclear no recompone el resto de la cabina.
 */
@Stable
class Draft {
    var text by mutableStateOf("")

    /** Sube cada vez que un menú deja texto: la terminal enfoca el campo una sola vez por cambio. */
    var focusTick by mutableIntStateOf(0)
        private set

    /** Último tick ya atendido por la terminal (no es estado: no debe recomponer). */
    var handledTick: Int = 0

    fun prefill(t: String) {
        text = t
        focusTick++
    }
}
