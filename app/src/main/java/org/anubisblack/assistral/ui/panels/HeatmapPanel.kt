package org.anubisblack.assistral.ui.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.anubisblack.assistral.ui.theme.*
import org.anubisblack.assistral.vm.CabinUiState

/**
 * Heatmap de riesgo: matrix severidad × exposición del RiskEngine.
 * Verde = bajo, ámbar = medio, rojo = crítico/breaker abierto.
 */
@Composable
fun HeatmapPanel(state: CabinUiState) {
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("MAPA DE RIESGO", color = Gold, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))

        val rows = state.heatmap
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            rows.forEach { row ->
                Column(Modifier.padding(2.dp)) {
                    row.forEach { cell ->
                        val color = when {
                            state.breakerOpen -> Red
                            cell >= 3 -> Red
                            cell == 2 -> Amber
                            else -> Green
                        }
                        Box(
                            Modifier.size(34.dp).background(color.copy(alpha = 0.85f))
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Legend("verde: riesgo bajo · ámbar: medio · rojo: crítico")
        if (state.breakerOpen) {
            Spacer(Modifier.height(6.dp))
            Text("CIRCUIT BREAKER ABIERTO: acciones bloqueadas hasta reset manual.", color = Red, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(10.dp))
        Text("Comandos: risk · defi <acción> · breaker_reset", color = Dim, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Legend(text: String) {
    Text(text, color = Dim, style = MaterialTheme.typography.bodySmall)
}
