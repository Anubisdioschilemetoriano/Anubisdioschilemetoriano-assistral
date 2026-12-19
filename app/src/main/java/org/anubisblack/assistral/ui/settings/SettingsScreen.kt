package org.anubisblack.assistral.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.anubisblack.assistral.ui.theme.Amber
import org.anubisblack.assistral.ui.theme.Dim
import org.anubisblack.assistral.ui.theme.Gold
import org.anubisblack.assistral.ui.theme.Ink
import org.anubisblack.assistral.ui.theme.Line
import org.anubisblack.assistral.ui.theme.Obsidian
import org.anubisblack.assistral.ui.theme.Obsidian2
import org.anubisblack.assistral.ui.theme.Panel2
import org.anubisblack.assistral.ui.theme.Red
import org.anubisblack.assistral.vm.CabinViewModel
import org.anubisblack.core.hitl.HitlMode

/**
 * Ajustes: AnubisCore a mano del operador. Núcleo, endpoint, clave, modelo, HITL y voz.
 * Nada se activa sin probarse antes; la API key se guarda cifrada (AndroidKeyStore).
 */
@Composable
fun SettingsScreen(vm: CabinViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // El tipo elegido arranca en el núcleo realmente activo (antes se deducía del texto de la etiqueta).
    var engine by remember(s.engineType) { mutableStateOf(s.engineType) }
    var url by remember { mutableStateOf(s.endpoint) }
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(s.model) }
    var status by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }

    fun launchOp(label: String, block: suspend () -> String) {
        if (working) return
        working = true
        status = label
        scope.launch {
            try { status = block() } finally { working = false }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("AJUSTES · ANUBISCORE", color = Gold, style = MaterialTheme.typography.titleMedium)

        Text("Núcleo", color = Dim, style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EngineChip("Ollama", engine == CabinViewModel.TYPE_OLLAMA) { engine = CabinViewModel.TYPE_OLLAMA }
            EngineChip("API /v1", engine == CabinViewModel.TYPE_OPENAI) { engine = CabinViewModel.TYPE_OPENAI }
            EngineChip("LOCAL", engine == CabinViewModel.TYPE_LOCAL) { engine = CabinViewModel.TYPE_LOCAL }
        }

        if (engine != CabinViewModel.TYPE_LOCAL) {
            Labeled("Endpoint") {
                OutlinedTextField(
                    url, { url = it }, Modifier.fillMaxWidth(), singleLine = true, colors = tfColors(),
                    placeholder = {
                        Text(
                            if (engine == CabinViewModel.TYPE_OLLAMA) "http://192.168.1.10:11434" else "https://api.openai.com/v1",
                            color = Dim
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, capitalization = KeyboardCapitalization.None)
                )
                Text(
                    "http:// solo en red local; los hosts públicos exigen https://",
                    color = Dim, style = MaterialTheme.typography.labelSmall
                )
            }
            if (engine == CabinViewModel.TYPE_OPENAI) {
                Labeled("API key (cifrada en este dispositivo)") {
                    OutlinedTextField(
                        key, { key = it }, Modifier.fillMaxWidth(), singleLine = true, colors = tfColors(),
                        visualTransformation = PasswordVisualTransformation(),
                        placeholder = { Text(if (s.hasApiKey) "•••• guardada (vacío = conservarla)" else "sk-…", color = Dim) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, capitalization = KeyboardCapitalization.None)
                    )
                }
            }
            Labeled("Modelo") {
                OutlinedTextField(
                    model, { model = it }, Modifier.fillMaxWidth(), singleLine = true, colors = tfColors(),
                    placeholder = { Text(if (engine == CabinViewModel.TYPE_OLLAMA) "qwen3:8b" else "nombre del modelo", color = Dim) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        launchOp("probando…") { vm.testCore(engine, url.trim(), key.trim(), model.trim()).also { if (it.startsWith("NÚCLEO OK")) key = "" } }
                    },
                    enabled = !working,
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Obsidian)
                ) { Text("PROBAR Y ACTIVAR") }
                Button(
                    onClick = { launchOp("detectando…") { vm.detectModels(engine, url.trim(), key.trim()) } },
                    enabled = !working,
                    colors = ButtonDefaults.buttonColors(containerColor = Obsidian2, contentColor = Gold)
                ) { Text("MODELOS") }
            }
            if (s.hasApiKey) {
                Button(
                    onClick = { vm.clearApiKey(); key = "" },
                    colors = ButtonDefaults.buttonColors(containerColor = Obsidian2, contentColor = Red)
                ) { Text("BORRAR API KEY") }
            }
        } else {
            Text("Modo LOCAL: sin LLM. Los comandos y el plan heurístico siguen funcionando.", color = Dim, style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = { status = vm.useLocal() },
                enabled = s.engineType != CabinViewModel.TYPE_LOCAL,
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Obsidian)
            ) { Text("ACTIVAR LOCAL") }
        }

        Text("HITL (aprobación humana de acciones destructivas)", color = Dim, style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // OFF ya no se ofrece: HITL perpetuo.
            listOf(HitlMode.CONFIRM, HitlMode.BIOMETRIC).forEach { m ->
                EngineChip(m.name, s.hitlMode == m) { vm.setHitl(m) }
            }
        }
        if (s.hitlMode == HitlMode.BIOMETRIC) {
            Text(
                "BIOMETRIC pide huella/rostro/PIN del dispositivo. Sin ellos configurados, las acciones destructivas quedan bloqueadas.",
                color = Dim, style = MaterialTheme.typography.labelSmall
            )
        }

        Text("Voz", color = Dim, style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EngineChip("TTS ON", s.voiceOn) { vm.setVoice(true) }
            EngineChip("TTS OFF", !s.voiceOn) { vm.setVoice(false) }
        }

        Button(
            onClick = { vm.resetConversation() },
            colors = ButtonDefaults.buttonColors(containerColor = Obsidian2, contentColor = Gold)
        ) { Text("REINICIAR CONVERSACIÓN") }

        if (status.isNotEmpty()) Text(status, color = Amber, style = MaterialTheme.typography.bodySmall)
        Text(
            "El núcleo no se inventa: o responde real, o la barra superior lo marca en rojo.",
            color = Dim, style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun EngineChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Obsidian2, labelColor = Dim,
            selectedContainerColor = Panel2, selectedLabelColor = Gold
        )
    )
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
