package org.anubisblack.assistral.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.anubisblack.assistral.ui.theme.Amber
import org.anubisblack.assistral.ui.theme.Dim
import org.anubisblack.assistral.ui.theme.Gold
import org.anubisblack.assistral.ui.theme.Ink
import org.anubisblack.assistral.ui.theme.Obsidian
import org.anubisblack.assistral.ui.theme.Obsidian2
import org.anubisblack.assistral.ui.theme.Red
import org.anubisblack.assistral.ui.theme.omegaFieldColors
import org.anubisblack.assistral.ui.cabin.Draft
import org.anubisblack.assistral.vm.CabinUiState
import org.anubisblack.assistral.vm.CabinViewModel

private fun lineColor(line: String): Color = when {
    line.startsWith("operador▸") -> Gold
    line.startsWith("error") || line.startsWith("rechazado") || line.startsWith("HITL bloque") -> Red
    line.startsWith("HITL") || line.startsWith("ocupado") -> Amber
    else -> Ink
}

/** Terminal de EJECUCIÓN: salida con autoscroll anclado abajo + entrada (borrador compartido con los menús) + MIC + DETENER. */
@Composable
fun TerminalPanel(state: CabinUiState, vm: CabinViewModel, draft: Draft) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }

    // Un menú dejó texto: enfoca el campo UNA vez por cambio (no cada vez que la terminal reaparece).
    LaunchedEffect(draft.focusTick) {
        if (draft.focusTick != draft.handledTick) {
            draft.handledTick = draft.focusTick
            runCatching { focus.requestFocus() }
        }
    }

    // reverseLayout: lo más nuevo abajo y SIEMPRE visible su final (respuestas largas incluidas).
    val shown = remember(state.terminal, state.streaming) {
        (if (state.streaming.isEmpty()) state.terminal else state.terminal + state.streaming).asReversed()
    }
    // Autoscroll solo si el operador ya estaba abajo: no le roba la lectura si subió a revisar algo.
    LaunchedEffect(shown) {
        if (listState.firstVisibleItemIndex <= 1) listState.scrollToItem(0)
    }

    fun send() {
        if (vm.submit(draft.text)) {
            draft.text = ""
            scope.launch { listState.scrollToItem(0) }
        }
    }

    Column(Modifier.fillMaxSize().padding(8.dp)) {
        LazyColumn(Modifier.weight(1f), state = listState, reverseLayout = true) {
            items(shown) { line ->
                Text(
                    line,
                    color = lineColor(line),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(vertical = 1.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = draft.text,
                onValueChange = { draft.text = it },
                placeholder = { Text("comando o pregunta… (help)") },
                modifier = Modifier.weight(1f).focusRequester(focus),
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                colors = omegaFieldColors()
            )
            Button(
                onClick = { vm.startVoiceInput() },
                enabled = !state.listening && !state.busy,
                contentPadding = PaddingValues(horizontal = 12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Obsidian2, contentColor = Gold,
                    disabledContainerColor = Obsidian2, disabledContentColor = Dim
                )
            ) { Text("◈ MIC") }
            if (state.busy) {
                Button(
                    onClick = { vm.stop() },
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Ink)
                ) { Text("DETENER") }
            } else {
                Button(
                    onClick = { send() },
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Obsidian)
                ) { Text("ENVÍO") }
            }
        }
        if (state.listening) {
            Spacer(Modifier.height(4.dp))
            Text("escuchando…", color = Dim, style = MaterialTheme.typography.labelSmall)
        }
    }
}
