package org.anubisblack.assistral.ui.panels

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import org.anubisblack.assistral.ui.theme.Dim
import org.anubisblack.assistral.ui.theme.Gold
import org.anubisblack.assistral.ui.theme.Line
import org.anubisblack.assistral.vm.CabinUiState

/**
 * Órbita AnubisCore: el núcleo al centro y los módulos girando a su alrededor.
 * Diagrama vivo: el estado real del sistema, no decoración.
 */
@Composable
fun OrbitPanel(state: CabinUiState) {
    val orbiters = listOf(
        Triple("RZN", state.planSteps > 0, 1),
        Triple("EXE", true, 2),
        Triple("RSK", !state.breakerOpen, 3),
        Triple("AUD", state.logCount > 0, 4),
        Triple("VOX", state.voiceOn, 5),
        Triple("CORE", true, 6)
    )
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val maxR = minOf(size.width, size.height) / 2.4f
        // órbitas
        orbiters.forEach { (_, _, ring) ->
            drawCircle(color = Line, radius = maxR * ring / 6.5f, center = c, style = Stroke(1.5f))
        }
        // núcleo
        drawCircle(color = Gold, radius = 26f, center = c, style = Stroke(3f))
        drawCircle(color = Gold.copy(alpha = 0.15f), radius = 26f, center = c)
        // módulos
        orbiters.forEachIndexed { i, (name, active, ring) ->
            val angle = Math.PI * 2 * i / orbiters.size + Math.PI / 6
            val r = maxR * ring / 6.5f
            val p = Offset(c.x + (r * Math.cos(angle)).toFloat(), c.y + (r * Math.sin(angle)).toFloat())
            drawCircle(color = if (active) Gold else Dim.copy(alpha = 0.4f), radius = 12f, center = p)
            if (active) drawCircle(color = Gold.copy(alpha = 0.25f), radius = 20f, center = p)
        }
    }
}
