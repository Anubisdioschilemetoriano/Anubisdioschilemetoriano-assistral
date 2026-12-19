package org.anubisblack.assistral.ui.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.anubisblack.assistral.ui.theme.Amber
import org.anubisblack.assistral.ui.theme.Dim
import org.anubisblack.assistral.ui.theme.Gold
import org.anubisblack.assistral.ui.theme.Green
import org.anubisblack.assistral.ui.theme.Red
import org.anubisblack.assistral.vm.CabinUiState
import org.anubisblack.core.risk.RiskHeatmap

/**
 * Mapa de calor REAL: se calcula con los eventos de auditoría (RiskHeatmap.build). Filas = tipo de
 * evento, columnas = tramos de tiempo (antiguo → reciente). Verde sin incidentes · ámbar WARN · rojo BLOCK/ERROR.
 */
@Composable
fun HeatmapPanel(state: CabinUiState) {
    Column(Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState())) {
        Text("MAPA DE RIESGO", color = Gold, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Spacer(Modifier.width(64.dp))
            listOf("antiguo", "", "", "reciente").forEach { h ->
                Box(Modifier.width(44.dp)) { Text(h, color = Dim, style = MaterialTheme.typography.labelSmall) }
            }
        }
        state.heatmap.forEachIndexed { r, row ->
            Row(
                Modifier.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    RiskHeatmap.ROW_LABELS.getOrElse(r) { "?" },
                    color = Dim, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.width(64.dp)
                )
                row.forEach { level ->
                    val color = when {
                        level >= 3 -> Red
                        level == 2 -> Amber
                        else -> Green
                    }
                    Box(Modifier.size(44.dp, 34.dp).background(color.copy(alpha = 0.85f)))
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text("verde: sin incidentes · ámbar: avisos · rojo: bloqueos o errores", color = Dim, style = MaterialTheme.typography.bodySmall)
        if (state.breakerOpen) {
            Spacer(Modifier.height(8.dp))
            Text(
                "CIRCUIT BREAKER ABIERTO: las acciones DeFi quedan bloqueadas hasta `breaker_reset` (con aprobación).",
                color = Red, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(10.dp))
        Text("Comandos: risk · defi <acción> <monto> <slippage%> <cadena> · breaker_reset", color = Dim, style = MaterialTheme.typography.bodySmall)
    }
}
