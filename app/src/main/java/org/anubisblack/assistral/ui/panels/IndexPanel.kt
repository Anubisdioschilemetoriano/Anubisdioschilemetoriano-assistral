package org.anubisblack.assistral.ui.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.anubisblack.assistral.ui.theme.*
import org.anubisblack.assistral.vm.CabinViewModel

/** Índice de módulos: las 4 capas del sistema en una sola vista. */
@Composable
fun IndexPanel(state: org.anubisblack.assistral.vm.CabinUiState, vm: CabinViewModel) {
    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("ÍNDICE DE MÓDULOS", color = Gold, style = MaterialTheme.typography.titleMedium) }
        item { ModuleCard("① RAZONAMIENTO", state.engineLabel, "Planificación con AnubisCore. Comando: plan <objetivo>") }
        item { ModuleCard("② EJECUCIÓN", "Lista blanca + HITL", "Solo comandos aprobados. Dry-run en acciones sensibles. Comando: tools") }
        item { ModuleCard("③ RIESGO", if (state.breakerOpen) "BREAKER ABIERTO" else "Límites activos", "Exposición, notional, slippage. Comando: risk / defi <acción>") }
        item { ModuleCard("④ AUDITORÍA", "${state.logCount} eventos", "Registro append-only exportable a JSON. Comando: audit_export") }
        item { ModuleCard("◈ VOZ", if (state.voiceOn) "TTS activo" else "TTS silencio", "Botón micrófono en Terminal: dictado es-MX") }
        item { ModuleCard("◈ ANUBISCORE", "Multi-núcleo", "Ollama local/LAN o API OpenAI-compatible. Configurar en Ajustes") }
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
