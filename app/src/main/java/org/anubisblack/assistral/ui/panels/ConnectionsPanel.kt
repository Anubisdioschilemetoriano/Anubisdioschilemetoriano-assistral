package org.anubisblack.assistral.ui.panels

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.anubisblack.assistral.ui.theme.Amber
import org.anubisblack.assistral.ui.theme.Blue
import org.anubisblack.assistral.ui.theme.Dim
import org.anubisblack.assistral.ui.theme.Gold
import org.anubisblack.assistral.ui.theme.Green
import org.anubisblack.assistral.ui.theme.Ink
import org.anubisblack.assistral.ui.theme.Line
import org.anubisblack.assistral.ui.theme.Panel
import org.anubisblack.assistral.ui.theme.Red
import org.anubisblack.assistral.vm.CabinUiState
import org.anubisblack.assistral.vm.CabinViewModel
import org.anubisblack.core.status.LinkState
import org.anubisblack.core.status.Status

/** Una fila del panel CONEXIONES. */
data class ConnInfo(val name: String, val link: LinkState, val detail: String, val latency: String, val sync: String)

/**
 * Conexiones del ecosistema. Solo hay dos reales: el núcleo (ping con latencia medida) y esta app.
 * Rea, Forja, Vigía, NEXUS, las skins y los canales privados figuran SIN CONFIGURAR porque no hay
 * ningún endpoint detrás: no se les inventa estado.
 */
fun connectionRows(s: CabinUiState): List<ConnInfo> = listOf(
    ConnInfo(
        "Anubis Black Omega (núcleo)",
        Status.engineLink(s.engineType == CabinViewModel.TYPE_LOCAL, s.engineOnline, s.engineLatencyMs),
        s.engineLabel,
        s.engineLatencyMs?.let { "$it ms" } ?: "—",
        s.engineSyncedAt ?: "—"
    ),
    ConnInfo("APK Android (esta app)", LinkState.ONLINE, "v${s.appVersion}", "local", "ahora"),
    ConnInfo("Repositorio Rea", LinkState.SIN_CONFIGURAR, "fase 2: lectura vía API de GitHub", "—", "—"),
    ConnInfo(
        "Forja · Vigía · NEXUS · skins · canales", LinkState.SIN_CONFIGURAR,
        "sin endpoint: solo existirán si configuras uno propio (fase 2)", "—", "—"
    )
)

fun linkLabel(l: LinkState): String = when (l) {
    LinkState.ONLINE -> "ONLINE"
    LinkState.DEGRADADO -> "DEGRADADO"
    LinkState.OFFLINE -> "OFFLINE"
    LinkState.SIN_COMPROBAR -> "SIN COMPROBAR"
    LinkState.LOCAL -> "LOCAL"
    LinkState.SIN_CONFIGURAR -> "SIN CONFIGURAR"
}

fun linkColor(l: LinkState): Color = when (l) {
    LinkState.ONLINE -> Green
    LinkState.DEGRADADO -> Amber
    LinkState.OFFLINE -> Red
    LinkState.LOCAL -> Blue
    LinkState.SIN_COMPROBAR, LinkState.SIN_CONFIGURAR -> Dim
}

/** CONEXIONES ANUBIS BLACK: estado, latencia y última sincronización + configuración del núcleo. */
@Composable
fun ConnectionsPanel(state: CabinUiState, vm: CabinViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("CONEXIONES ANUBIS BLACK", color = Gold, style = MaterialTheme.typography.titleMedium)
        connectionRows(state).forEach { ConnectionCard(it) }
        OutlinedButton(
            onClick = { vm.pingCore() },
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(1.dp, Gold),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Gold)
        ) { Text("COMPROBAR NÚCLEO", style = MaterialTheme.typography.labelMedium) }
        HorizontalDivider(color = Line, thickness = 1.dp)
        CoreConfigSection(vm)
    }
}

@Composable
private fun ConnectionCard(c: ConnInfo) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(4.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(c.name, color = Ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(linkLabel(c.link), color = linkColor(c.link), style = MaterialTheme.typography.labelMedium)
            }
            Text(c.detail, color = Dim, style = MaterialTheme.typography.bodySmall)
            Text("latencia ${c.latency} · última sync ${c.sync}", color = Dim, style = MaterialTheme.typography.labelSmall)
        }
    }
}
