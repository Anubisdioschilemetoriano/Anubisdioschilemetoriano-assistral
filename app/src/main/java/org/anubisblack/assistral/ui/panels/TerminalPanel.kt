package org.anubisblack.assistral.ui.panels

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.anubisblack.assistral.ui.theme.*
import org.anubisblack.assistral.vm.CabinViewModel

/** Terminal: la boca y el oído de la cabina. Salida + entrada + micrófono STT. */
@Composable
fun TerminalPanel(state: org.anubisblack.assistral.vm.CabinUiState, vm: CabinViewModel) {
    var input by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().padding(8.dp)) {
        // Salida estilo consola
        LazyColumn(Modifier.weight(1f), reverseLayout = false) {
            items(state.terminal) { line ->
                Text(
                    line,
                    color = if (line.startsWith(">")) Gold else Ink,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("comando… (help)", color = Dim) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Gold,
                    unfocusedBorderColor = Line,
                    cursorColor = Gold,
                    focusedTextColor = Ink,
                    unfocusedTextColor = Ink
                )
            )
            Spacer(Modifier.width(6.dp))
            // STT es-MX: reconocimiento de voz del sistema Android
            Button(onClick = { vm.startVoiceInput() }, colors = ButtonDefaults.buttonColors(containerColor = Obsidian2, contentColor = Gold)) {
                Text("◈ MIC")
            }
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = { vm.submit(input); input = "" },
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Obsidian)
            ) { Text("ENVÍO") }
        }
        if (state.listening) {
            Spacer(Modifier.height(4.dp))
            Text("escuchando…", color = Dim, style = MaterialTheme.typography.labelSmall)
        }
    }
}
