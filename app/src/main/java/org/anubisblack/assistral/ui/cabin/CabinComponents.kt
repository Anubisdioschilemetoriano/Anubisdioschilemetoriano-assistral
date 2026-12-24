package org.anubisblack.assistral.ui.cabin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.anubisblack.assistral.ui.panels.connectionRows
import org.anubisblack.assistral.ui.panels.linkColor
import org.anubisblack.assistral.ui.theme.Amber
import org.anubisblack.assistral.ui.theme.Dim
import org.anubisblack.assistral.ui.theme.Gold
import org.anubisblack.assistral.ui.theme.Green
import org.anubisblack.assistral.ui.theme.Ink
import org.anubisblack.assistral.ui.theme.Line
import org.anubisblack.assistral.ui.theme.Panel
import org.anubisblack.assistral.ui.theme.Panel2
import org.anubisblack.assistral.ui.theme.Red
import org.anubisblack.assistral.ui.theme.omegaFieldColors
import org.anubisblack.assistral.vm.CabinUiState
import org.anubisblack.core.cabin.CabinAction
import org.anubisblack.core.cabin.CabinPanel
import org.anubisblack.core.cabin.CommandButtonSpec
import org.anubisblack.core.chat.ChatSession
import org.anubisblack.core.status.AgentState
import org.anubisblack.core.status.Status

private fun agentColor(a: AgentState): Color = when (a) {
    AgentState.ACTIVO -> Amber
    AgentState.ERROR -> Red
    AgentState.IDLE -> Green
}

/** Botón del panel de comandos con su propio menú. Las entradas sin motor salen atenuadas con el motivo. */
@Composable
fun CommandButton(
    spec: CommandButtonSpec,
    compact: Boolean,
    onAction: (CabinAction) -> Unit,
    modifier: Modifier = Modifier
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(
            onClick = { open = true },
            modifier = if (compact) Modifier else Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, if (spec.live) Gold else Line),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = if (spec.live) Gold else Dim)
        ) {
            Text(
                if (compact) spec.short else spec.label,
                style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            spec.entries.forEach { e ->
                val action = e.action
                DropdownMenuItem(
                    enabled = action != null,
                    onClick = {
                        open = false
                        if (action != null) onAction(action)
                    },
                    text = {
                        Column(Modifier.widthIn(max = 260.dp)) {
                            Text(
                                e.label,
                                color = if (action != null) Ink else Dim,
                                style = MaterialTheme.typography.labelLarge
                            )
                            e.hint?.let {
                                Text(it, color = Dim, style = MaterialTheme.typography.labelSmall, maxLines = 3)
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun TitleBar(state: CabinUiState) {
    Surface(color = Panel) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val (dot, dotColor) = when (state.engineOnline) {
                true -> "●" to Green
                false -> "●" to Red
                null -> "○" to Dim
            }
            Text(dot, color = dotColor, style = MaterialTheme.typography.titleSmall)
            Text(
                "ANUBIS BLACK OMEGA",
                color = Gold, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (state.busy) Text("…", color = Amber, style = MaterialTheme.typography.titleSmall)
            if (state.breakerOpen) Text("BREAKER", color = Red, style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun StatusChip(label: String, value: String, valueColor: Color) {
    Row(
        Modifier.border(BorderStroke(1.dp, Line), RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Dim, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
        Text(
            value, color = valueColor, style = MaterialTheme.typography.labelMedium,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 160.dp)
        )
    }
}

/** Estado permanente en versión teléfono: franja de chips (en pantallas anchas es el panel derecho). */
@Composable
fun StatusStrip(state: CabinUiState) {
    Row(
        Modifier.fillMaxWidth().background(Panel).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        StatusChip("AGENTE", state.agentState.name, agentColor(state.agentState))
        StatusChip("MEMORIA", "${state.memoryCount}", Ink)
        StatusChip("NÚCLEO", state.engineLabel, Ink)
        StatusChip("AUTONOMÍA", "SEMI", Gold)
        StatusChip("HITL", state.hitlMode.name, Ink)
        StatusChip("ÚLT.", state.lastAction, Ink)
    }
}

@Composable
private fun StatusRow(label: String, value: String, color: Color) {
    Column {
        Text(label, color = Dim, style = MaterialTheme.typography.labelSmall)
        Text(value, color = color, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Panel derecho (pantallas anchas): agente, memoria, conexiones, última acción y autonomía. */
@Composable
fun StatusPanel(state: CabinUiState, modifier: Modifier = Modifier) {
    val conns = connectionRows(state)
    Column(
        modifier.background(Panel).verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("ESTADO", color = Gold, style = MaterialTheme.typography.titleSmall)
        StatusRow("AGENTE", state.agentState.name, agentColor(state.agentState))
        StatusRow("MEMORIA CARGADA", "${state.memoryCount} notas", Ink)
        StatusRow("NÚCLEO", state.engineLabel, Ink)
        Column {
            Text("CONEXIONES ACTIVAS", color = Dim, style = MaterialTheme.typography.labelSmall)
            Text("${conns.count { Status.isActive(it.link) }}/${conns.size}", color = Ink, style = MaterialTheme.typography.bodyMedium)
            conns.forEach { c ->
                Text("● ${c.name}", color = linkColor(c.link), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        StatusRow("ÚLTIMA ACCIÓN", state.lastAction, Ink)
        StatusRow("REA", "fase 2 · sin acciones", Dim)
        StatusRow("AUTONOMÍA", "SEMI · HITL perpetuo", Gold)
        StatusRow("HITL", state.hitlMode.name, Ink)
        if (state.breakerOpen) StatusRow("BREAKER", "ABIERTO", Red)
    }
}

/** Pestañas del área central en pantallas anchas. */
@Composable
fun PanelTabs(selected: CabinPanel, onSelect: (CabinPanel) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Panel).horizontalScroll(rememberScrollState())) {
        CabinPanel.entries.forEach { p ->
            val sel = p == selected
            Text(
                "${p.seal} ${p.label}",
                color = if (sel) Gold else Dim,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1, softWrap = false,
                modifier = Modifier
                    .clickable { onSelect(p) }
                    .background(if (sel) Panel2 else Color.Transparent)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

/** INTEGRAR › Inyectar prompt de sistema. La validación (vacío / longitud) la hace el núcleo. */
@Composable
fun PromptDialog(
    initial: String,
    custom: Boolean,
    onApply: (String) -> String?,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    val length = text.trim().length
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel2, titleContentColor = Gold, textContentColor = Ink,
        title = { Text("INYECTAR PROMPT DE SISTEMA", style = MaterialTheme.typography.titleSmall) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Cambia solo las instrucciones del oráculo (LLM). No altera la lista blanca, el HITL ni los límites de riesgo. " +
                        "No pegues claves aquí: el texto se guarda en el dispositivo.",
                    color = Dim, style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 5, maxLines = 10,
                    colors = omegaFieldColors()
                )
                Text(
                    "$length/${ChatSession.MAX_SYSTEM_PROMPT}",
                    color = if (length > ChatSession.MAX_SYSTEM_PROMPT) Red else Dim,
                    style = MaterialTheme.typography.labelSmall
                )
                error?.let { Text(it, color = Red, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val err = onApply(text)
                if (err == null) onDismiss() else error = err
            }) { Text("APLICAR", color = Gold) }
        },
        dismissButton = {
            Row {
                if (custom) TextButton(onClick = { onReset(); onDismiss() }) { Text("DE FÁBRICA", color = Dim) }
                TextButton(onClick = onDismiss) { Text("CANCELAR", color = Dim) }
            }
        }
    )
}
