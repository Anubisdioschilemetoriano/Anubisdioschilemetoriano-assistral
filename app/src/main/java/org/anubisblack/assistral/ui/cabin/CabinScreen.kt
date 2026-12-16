package org.anubisblack.assistral.ui.cabin

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.anubisblack.assistral.hitl.HitlDialogs
import org.anubisblack.assistral.ui.panels.HeatmapPanel
import org.anubisblack.assistral.ui.panels.IndexPanel
import org.anubisblack.assistral.ui.panels.LogsPanel
import org.anubisblack.assistral.ui.panels.OrbitPanel
import org.anubisblack.assistral.ui.panels.TerminalPanel
import org.anubisblack.assistral.ui.settings.SettingsScreen
import org.anubisblack.assistral.ui.theme.Amber
import org.anubisblack.assistral.ui.theme.Dim
import org.anubisblack.assistral.ui.theme.Gold
import org.anubisblack.assistral.ui.theme.Green
import org.anubisblack.assistral.ui.theme.Line
import org.anubisblack.assistral.ui.theme.Obsidian
import org.anubisblack.assistral.ui.theme.Obsidian2
import org.anubisblack.assistral.ui.theme.Panel
import org.anubisblack.assistral.ui.theme.Panel2
import org.anubisblack.assistral.ui.theme.Red
import org.anubisblack.assistral.vm.CabinViewModel
import org.anubisblack.assistral.vm.UiEvent
import org.anubisblack.assistral.voice.STT
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// Renombrado: antes `Panel` chocaba con el color `Panel` del tema.
private enum class CabinPanel(val label: String, val seal: String) {
    INDEX("Índice", "▤"),
    ORBIT("Órbita", "◎"),
    TERMINAL("Terminal", "▸"),
    LOGS("Logs", "☰"),
    HEATMAP("Riesgo", "▩"),
    SETTINGS("Ajustes", "⚙")
}

/** LocalContext puede ser un ContextWrapper (p. ej. dentro de temas): se desenvuelve hasta la Activity. */
private fun Context.findFragmentActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is FragmentActivity) return c
        c = c.baseContext
    }
    return null
}

/** Cabina multi-panel: índice, órbita, terminal, logs, mapa de riesgo y ajustes. */
@Composable
fun CabinScreen(vm: CabinViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context.findFragmentActivity()
    var panelIx by rememberSaveable { mutableIntStateOf(CabinPanel.TERMINAL.ordinal) }
    val panel = CabinPanel.entries[panelIx.coerceIn(0, CabinPanel.entries.lastIndex)]

    // STT: Activity Result API (reemplaza startActivityForResult/onActivityResult).
    val sttLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        vm.onVoiceResult(if (res.resultCode == Activity.RESULT_OK) STT.extract(res.data) else null)
    }
    // Exportación de auditoría: el operador elige el destino (SAF), no hace falta ningún permiso.
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        vm.exportAuditTo(context.contentResolver, uri)
    }

    LaunchedEffect(Unit) {
        vm.events.collect { ev ->
            when (ev) {
                UiEvent.LaunchStt -> try {
                    sttLauncher.launch(STT.intent())
                } catch (_: Exception) {          // ActivityNotFoundException / SecurityException: sin reconocedor
                    vm.onVoiceUnavailable()
                }
                UiEvent.PickExportFile -> {
                    val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                    exportLauncher.launch("anubis-auditoria-$stamp.json")
                }
            }
        }
    }

    // Puerta HITL: confirmación o biometría según el modo. Sin actividad = BLOQUEADO (falla cerrado).
    val pending = state.pendingHitl
    LaunchedEffect(pending) {
        if (pending == null) return@LaunchedEffect
        if (activity == null) {
            vm.hitlResolved(false, "none", "no hay actividad para mostrar la aprobación")
        } else {
            HitlDialogs.approve(activity, pending.input, state.hitlMode) { d ->
                vm.hitlResolved(d.granted, d.method, d.reason)
            }
        }
    }

    Surface(color = Obsidian, modifier = Modifier.fillMaxSize()) {
        // safeDrawingPadding = barras del sistema + recorte + teclado: un solo sitio para todos los insets.
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            // Barra de estado soberana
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
                        "ANUBIS OMEGA · ${state.engineLabel}",
                        color = Gold, style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.busy) Text("…", color = Amber, style = MaterialTheme.typography.titleSmall)
                    if (state.breakerOpen) Text("BREAKER", color = Red, style = MaterialTheme.typography.titleSmall)
                }
            }
            HorizontalDivider(color = Line, thickness = 1.dp)

            Box(Modifier.weight(1f).fillMaxWidth().background(Obsidian)) {
                when (panel) {
                    CabinPanel.INDEX -> IndexPanel(state)
                    CabinPanel.ORBIT -> OrbitPanel(state)
                    CabinPanel.TERMINAL -> TerminalPanel(state, vm)
                    CabinPanel.LOGS -> LogsPanel(state)
                    CabinPanel.HEATMAP -> HeatmapPanel(state)
                    CabinPanel.SETTINGS -> SettingsScreen(vm)
                }
            }

            HorizontalDivider(color = Line, thickness = 1.dp)
            // Barra inferior: con 6 destinos cabe en vertical y en horizontal (el riel lateral se cortaba en apaisado).
            NavigationBar(containerColor = Obsidian2, tonalElevation = 0.dp) {
                CabinPanel.entries.forEach { p ->
                    NavigationBarItem(
                        selected = panel == p,
                        onClick = { panelIx = p.ordinal },
                        icon = { Text(p.seal) },
                        label = { Text(p.label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Gold, selectedTextColor = Gold,
                            unselectedIconColor = Dim, unselectedTextColor = Dim,
                            indicatorColor = Panel2
                        )
                    )
                }
            }
        }
    }
}
