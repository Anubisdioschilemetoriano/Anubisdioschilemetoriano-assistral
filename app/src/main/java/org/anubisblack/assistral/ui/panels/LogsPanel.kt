package org.anubisblack.assistral.ui.panels

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.anubisblack.assistral.ui.theme.*
import org.anubisblack.assistral.vm.CabinUiState

/** Logs: trazabilidad cruda. Cada evento con timestamp y severidad. */
@Composable
fun LogsPanel(state: CabinUiState) {
    LazyColumn(Modifier.fillMaxSize().padding(8.dp)) {
        items(state.logs.asReversed()) { e ->
            val sevColor = when (e.sev.uppercase()) {
                "ERROR", "FATAL" -> Red
                "WARN" -> Amber
                else -> Dim
            }
            Column(Modifier.padding(vertical = 2.dp)) {
                Text("${e.ts} · ${e.sev} · ${e.tag}", color = sevColor, style = MaterialTheme.typography.labelSmall)
                Text(e.msg, color = Ink, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
