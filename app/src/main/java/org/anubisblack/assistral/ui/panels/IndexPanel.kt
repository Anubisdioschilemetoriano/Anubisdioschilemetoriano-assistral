package org.anubisblack.assistral.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.anubisblack.assistral.ui.theme.Dim
import org.anubisblack.assistral.ui.theme.Gold
import org.anubisblack.assistral.ui.theme.Ink
import org.anubisblack.assistral.ui.theme.Panel
import org.anubisblack.assistral.vm.CabinUiState

/** Índice de módulos: las 4 capas del sistema en una sola vista, con su estado real. */
@Composable
fun IndexPanel(state: CabinUiState) {
    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("ÍNDICE DE MÓDULOS", color = Gold, style = MaterialTheme.typography.titleMedium) }
        item { ModuleCard("① RAZONAMIENTO", state.engineLabel, "Plan con el núcleo activo o heurístico LOCAL. Comando: plan <objetivo>") }
        item { ModuleCard("② EJECUCIÓN", "Lista blanca + HITL", "Solo comandos registrados; los destructivos piden aprobación. Comandos: help · tools · tool") }
        item { ModuleCard("③ RIESGO", if (state.breakerOpen) "BREAKER ABIERTO" else "Límites activos", "DeFi solo dry-run: nunca firma ni transmite. Comandos: risk · defi · breaker_reset") }
        item { ModuleCard("④ AUDITORÍA", "${state.logCount} eventos recientes", "Registro local con rotación, exportable a JSON (con aprobación). Comandos: audit · audit_export") }
        item { ModuleCard("◈ VOZ", if (state.voiceOn) "TTS activo" else "TTS silencio", "Botón MIC en Terminal: dictado es-MX con el reconocedor del sistema") }
        item { ModuleCard("◈ ANUBISCORE", "Ollama · API /v1 · LOCAL", "Configura el núcleo en Ajustes; se prueba antes de activarse") }
    }
}

@Composable
private fun ModuleCard(title: String, value: String, desc: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(title, color = Gold, style = MaterialTheme.typography.titleSmall)
            Text(value, color = Ink, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(2.dp))
            Text(desc, color = Dim, style = MaterialTheme.typography.bodySmall)
        }
    }
}
