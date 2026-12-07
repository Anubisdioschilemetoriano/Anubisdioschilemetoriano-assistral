package org.anubisblack.assistral.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.anubisblack.assistral.ui.theme.*
import org.anubisblack.assistral.vm.CabinViewModel

/**
 * Ajustes: AnubisCore a mano del operador. Núcleo, endpoint, clave, modelo,
 * HITL y voz. Todo persiste y todo se prueba antes de usarse.
 */
@Composable
fun SettingsScreen(vm: CabinViewModel) {
    val s by vm.state.collectAsState()
    val scope = rememberCoroutineScope()
    var engine by remember(s.engineLabel) { mutableStateOf(if (s.engineLabel.startsWith("Ollama")) "ollama" else if (s.engineLabel == "LOCAL") "local" else "openai") }
    var url by remember { mutableStateOf(s.endpoint) }
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(s.model) }
    var status by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("AJUSTES · ANUBISCORE", color = Gold, style = MaterialTheme.typography.titleMedium)

        Text("Núcleo", color = Dim, style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = engine == "ollama", onClick = { engine = "ollama" }, label = { Text("Ollama", color = Ink) })
            FilterChip(selected = engine == "openai", onClick = { engine = "openai" }, label = { Text("API /v1", color = Ink) })
            FilterChip(selected = engine == "local", onClick = { engine = "local" }, label = { Text("LOCAL", color = Ink) })
        }

        if (engine != "local") {
            Labeled("Endpoint") { OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), singleLine = true, colors = tfColors()) }
            if (engine == "openai") {
                Labeled("API key (queda en el dispositivo)") { OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), singleLine = true, colors = tfColors()) }
            }
            Labeled("Modelo") { OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), singleLine = true, colors = tfColors()) }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    scope.launch {
                        status = "probando…"
                        status = vm.testCore(engine, url.trim(), key.trim(), model.trim())
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Obsidian)) { Text("PROBAR") }
                Button(onClick = {
                    scope.launch {
                        status = "detectando…"
                        status = vm.detectModels(engine, url.trim(), key.trim())
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = Obsidian2, contentColor = Gold)) { Text("DETECTAR MODELOS") }
            }
        } else {
            Text("Modo LOCAL: heurística sin red. Sin LLM, sin excusas.", color = Dim, style = MaterialTheme.typography.bodySmall)
        }

        Text("HITL (Human-in-the-Loop)", color = Dim, style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            org.anubisblack.core.hitl.HitlMode.entries.forEach { m ->
                FilterChip(
                    selected = s.hitlMode == m,
                    onClick = { vm.setHitl(m) },
                    label = { Text(m.name, color = Ink) }
                )
            }
        }

        Text("Voz", color = Dim, style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = s.voiceOn, onClick = { vm.setVoice(true) }, label = { Text("TTS ON", color = Ink) })
            FilterChip(selected = !s.voiceOn, onClick = { vm.setVoice(false) }, label = { Text("TTS OFF", color = Ink) })
        }

        if (status.isNotEmpty()) Text(status, color = Amber, style = MaterialTheme.typography.bodySmall)
        Text(
            "El núcleo no se inventa: o responde real o cae a LOCAL y lo dice en la barra.",
            color = Dim, style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun Labeled(label: String, field: @Composable () -> Unit) {
    Column {
        Text(label, color = Dim, style = MaterialTheme.typography.labelSmall)
        field()
    }
}

@Composable
private fun tfColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Gold, unfocusedBorderColor = Line, cursorColor = Gold,
    focusedTextColor = Ink, unfocusedTextColor = Ink
)
