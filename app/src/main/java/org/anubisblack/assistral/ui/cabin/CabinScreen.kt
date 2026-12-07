package org.anubisblack.assistral.ui.cabin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.anubisblack.assistral.MainActivity
import org.anubisblack.assistral.hitl.HitlDialogs
import org.anubisblack.assistral.ui.theme.*
import org.anubisblack.assistral.ui.panels.*
import org.anubisblack.assistral.ui.settings.SettingsScreen
import org.anubisblack.assistral.util.AuditExporter
import org.anubisblack.assistral.vm.CabinViewModel
import org.anubisblack.assistral.voice.STT

private enum class Panel(val label: String) {
    INDEX("Índice"), ORBIT("Órbita"), TERMINAL("Terminal"),
    LOGS("Logs"), HEATMAP("Riesgo"), SETTINGS("Ajustes")
}

/** Cabina multi-panel: índice de módulos, órbita, terminal, logs, heatmap y ajustes. */
@Composable
fun CabinScreen(vm: CabinViewModel) {
    val state by vm.state.collectAsState()
    val activity = LocalContext.current as? MainActivity
    var panel by remember { mutableStateOf(Panel.TERMINAL) }

    // STT: el evento del VM lanza el reconocedor es-MX del sistema
    LaunchedEffect(Unit) {
        vm.voiceEvents.collect {
            val act = activity
            if (act != null && STT.isAvailable(act)) {
                act.startActivityForResult(STT.intent(), STT.REQUEST_CODE)
            } else {
                vm.onVoiceResult(null)
                vm.log("STT no disponible en este dispositivo")
            }
        }
    }

    // Export de auditoría vía SAF
    LaunchedEffect(Unit) {
        vm.exportEvents.collect {
            activity?.let { AuditExporter.launchCreate(it) }
        }
    }

    // Puerta HITL: confirmación o biometría, según el modo del operador
    LaunchedEffect(state.pendingHitl?.action) {
        val pending = state.pendingHitl ?: return@LaunchedEffect
        val act = activity ?: return@LaunchedEffect
        HitlDialogs.approve(act, pending.action, state.hitlMode) { decision ->
            vm.hitlResolved(decision.granted)
        }
    }

    Surface(color = Obsidian, modifier = Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            // Riel de navegación: línea de oro fino sobre cámara negra
            NavigationRail(
                containerColor = Obsidian2,
                contentColor = Ink
            ) {
                Panel.entries.forEach { p ->
                    NavigationRailItem(
                        selected = panel == p,
                        onClick = { panel = p },
                        icon = { Text(sealOf(p), color = if (panel == p) Gold else Dim) },
                        label = { Text(p.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            HorizontalDivider(color = Line, thickness = 1.dp)

            Column(Modifier.fillMaxSize().background(Obsidian)) {
                // Barra de estado soberana
                Surface(color = Panel, tonalElevation = 0.dp) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            "ANUBIS BLACK OMEGA · ${state.engineLabel}",
                            color = Gold, style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(Modifier.width(16.dp))
                        if (state.breakerOpen) {
                            Text("CIRCUIT BREAKER ABIERTO", color = Red, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
                HorizontalDivider(color = Line, thickness = 1.dp)

                Box(Modifier.weight(1f)) {
                    when (panel) {
                        Panel.INDEX -> IndexPanel(state, vm)
                        Panel.ORBIT -> OrbitPanel(state)
                        Panel.TERMINAL -> TerminalPanel(state, vm)
                        Panel.LOGS -> LogsPanel(state)
                        Panel.HEATMAP -> HeatmapPanel(state)
                        Panel.SETTINGS -> SettingsScreen(vm)
                    }
                }
            }
        }
    }
}

private fun sealOf(p: Panel): String = when (p) {
    Panel.INDEX -> "▤"; Panel.ORBIT -> "◎"; Panel.TERMINAL -> "▸"
    Panel.LOGS -> "☰"; Panel.HEATMAP -> "▩"; Panel.SETTINGS -> "⚙"
}
