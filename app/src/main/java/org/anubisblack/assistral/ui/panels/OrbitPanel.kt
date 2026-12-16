package org.anubisblack.assistral.ui.panels

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import org.anubisblack.assistral.ui.theme.Dim
import org.anubisblack.assistral.ui.theme.Gold
import org.anubisblack.assistral.ui.theme.Line
import org.anubisblack.assistral.vm.CabinUiState
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private data class Orbiter(val tag: String, val active: Boolean, val ring: Int)

/**
 * Órbita AnubisCore: el núcleo al centro y los módulos alrededor. Cada punto refleja estado real:
 * RZN = hay un plan emitido, EXE = lista blanca, RSK = breaker cerrado, AUD = hay eventos,
 * VOX = TTS activo, CORE = hay un LLM activo (en LOCAL queda apagado).
 */
@Composable
fun OrbitPanel(state: CabinUiState) {
    val orbiters = listOf(
        Orbiter("RZN", state.planSteps > 0, 1),
        Orbiter("EXE", true, 2),
        Orbiter("RSK", !state.breakerOpen, 3),
        Orbiter("AUD", state.logCount > 0, 4),
        Orbiter("VOX", state.voiceOn, 5),
        Orbiter("CORE", state.engineType != "local", 6)
    )
    Column(Modifier.fillMaxSize().padding(8.dp)) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val maxR = min(size.width, size.height) / 2.4f
            orbiters.forEach { o ->
                drawCircle(color = Line, radius = maxR * o.ring / 6.5f, center = c, style = Stroke(1.5f))
            }
            drawCircle(color = Gold, radius = 26f, center = c, style = Stroke(3f))
            drawCircle(color = Gold.copy(alpha = 0.15f), radius = 26f, center = c)
            orbiters.forEachIndexed { i, o ->
                val angle = Math.PI * 2 * i / orbiters.size + Math.PI / 6
                val r = maxR * o.ring / 6.5f
                val p = Offset(c.x + (r * cos(angle)).toFloat(), c.y + (r * sin(angle)).toFloat())
                drawCircle(color = if (o.active) Gold else Dim.copy(alpha = 0.4f), radius = 12f, center = p)
                if (o.active) drawCircle(color = Gold.copy(alpha = 0.25f), radius = 20f, center = p)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            orbiters.forEach { o ->
                Text(o.tag, color = if (o.active) Gold else Dim, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
