package org.anubisblack.assistral.ui.cabin

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.anubisblack.assistral.hitl.HitlDialogs
import org.anubisblack.assistral.ui.panels.ConnectionsPanel
import org.anubisblack.assistral.ui.panels.HeatmapPanel
import org.anubisblack.assistral.ui.panels.LogsPanel
import org.anubisblack.assistral.ui.panels.OrbitPanel
import org.anubisblack.assistral.ui.panels.TerminalPanel
import org.anubisblack.assistral.ui.theme.Dim
import org.anubisblack.assistral.ui.theme.Gold
import org.anubisblack.assistral.ui.theme.Line
import org.anubisblack.assistral.ui.theme.Obsidian
import org.anubisblack.assistral.ui.theme.Obsidian2
import org.anubisblack.assistral.ui.theme.Panel
import org.anubisblack.assistral.ui.theme.Panel2
import org.anubisblack.assistral.vm.CabinUiState
import org.anubisblack.assistral.vm.CabinViewModel
import org.anubisblack.assistral.vm.ExportKind
import org.anubisblack.assistral.vm.UiEvent
import org.anubisblack.assistral.voice.STT
import org.anubisblack.core.cabin.CABIN_BUTTONS
import org.anubisblack.core.cabin.CabinAction
import org.anubisblack.core.cabin.CabinPanel
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Por debajo de este ancho (teléfono en vertical) el panel de comandos pasa a franja y el estado a chips. */
private val WIDE_BREAKPOINT = 720.dp

/** LocalContext puede ser un ContextWrapper (p. ej. dentro de temas): se desenvuelve hasta la Activity. */
private fun Context.findFragmentActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is FragmentActivity) return c
        c = c.baseContext
    }
    return null
}

/**
 * Cabina ANUBIS BLACK OMEGA: panel de comandos (un botón con menú por función) + área de ejecución
 * + estado permanente. Ancho: tres columnas. Teléfono vertical: franja de botones arriba, chips de
 * estado y pestañas abajo. Sin burbujas de chat ni menús genéricos.
 */
@Composable
fun CabinScreen(vm: CabinViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context.findFragmentActivity()
    var panelIx by rememberSaveable { mutableIntStateOf(CabinPanel.EXECUTION.ordinal) }
    val panel = CabinPanel.entries[panelIx.coerceIn(0, CabinPanel.entries.lastIndex)]
    val draft = remember { Draft() }
    var showPrompt by rememberSaveable { mutableStateOf(false) }

    // STT: Activity Result API (reemplaza startActivityForResult/onActivityResult).
    val sttLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        vm.onVoiceResult(if (res.resultCode == Activity.RESULT_OK) STT.extract(res.data) else null)
    }
    // Un selector por tipo de exportación: el resultado nunca puede acabar en el archivo equivocado,
    // ni siquiera si el proceso se recrea mientras el selector está abierto.
    val auditExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        vm.exportTo(ExportKind.AUDIT, context.contentResolver, uri)
    }
    val memoryExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        vm.exportTo(ExportKind.MEMORY, context.contentResolver, uri)
    }

    LaunchedEffect(Unit) {
        vm.events.collect { ev ->
            when (ev) {
                UiEvent.LaunchStt -> try {
                    sttLauncher.launch(STT.intent())
                } catch (_: Exception) {          // ActivityNotFoundException / SecurityException: sin reconocedor
                    vm.onVoiceUnavailable()
                }
                is UiEvent.PickExportFile -> {
                    val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                    when (ev.kind) {
                        ExportKind.AUDIT -> auditExport.launch("anubis-auditoria-$stamp.json")
                        ExportKind.MEMORY -> memoryExport.launch("anubis-memoria-$stamp.json")
                    }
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

    fun onAction(a: CabinAction) {
        when (a) {
            is CabinAction.Run -> { panelIx = CabinPanel.EXECUTION.ordinal; vm.submit(a.command) }
            is CabinAction.Prefill -> { panelIx = CabinPanel.EXECUTION.ordinal; draft.prefill(a.text) }
            is CabinAction.Show -> panelIx = a.panel.ordinal
            CabinAction.PingCore -> { panelIx = CabinPanel.CONNECTIONS.ordinal; vm.pingCore() }
            CabinAction.ResetChat -> vm.resetConversation()
            CabinAction.InjectPrompt -> showPrompt = true
            CabinAction.ResetPrompt -> vm.resetSystemPrompt()
        }
    }

    if (showPrompt) {
        PromptDialog(
            initial = vm.currentSystemPrompt(),
            custom = state.systemPromptCustom,
            onApply = { vm.injectSystemPrompt(it) },
            onReset = { vm.resetSystemPrompt() },
            onDismiss = { showPrompt = false }
        )
    }

    Surface(color = Obsidian, modifier = Modifier.fillMaxSize()) {
        // safeDrawingPadding = barras del sistema + recorte + teclado: un solo sitio para todos los insets.
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (maxWidth >= WIDE_BREAKPOINT) {
                Column(Modifier.fillMaxSize()) {
                    TitleBar(state)
                    HorizontalDivider(color = Line, thickness = 1.dp)
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        Column(
                            Modifier.width(196.dp).fillMaxHeight().background(Panel).verticalScroll(rememberScrollState()).padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CABIN_BUTTONS.forEach { spec ->
                                CommandButton(spec, compact = false, onAction = { onAction(it) }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        VerticalRule()
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            PanelTabs(panel) { panelIx = it.ordinal }
                            HorizontalDivider(color = Line, thickness = 1.dp)
                            Box(Modifier.weight(1f).fillMaxWidth()) { CenterArea(panel, state, vm, draft) }
                        }
                        VerticalRule()
                        StatusPanel(state, Modifier.width(232.dp).fillMaxHeight())
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    TitleBar(state)
                    StatusStrip(state)
                    HorizontalDivider(color = Line, thickness = 1.dp)
                    Row(
                        Modifier.fillMaxWidth().background(Obsidian2).horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CABIN_BUTTONS.forEach { spec -> CommandButton(spec, compact = true, onAction = { onAction(it) }) }
                    }
                    HorizontalDivider(color = Line, thickness = 1.dp)
                    Box(Modifier.weight(1f).fillMaxWidth()) { CenterArea(panel, state, vm, draft) }
                    HorizontalDivider(color = Line, thickness = 1.dp)
                    NavigationBar(containerColor = Obsidian2, tonalElevation = 0.dp) {
                        CabinPanel.entries.forEach { p ->
                            NavigationBarItem(
                                selected = panel == p,
                                onClick = { panelIx = p.ordinal },
                                icon = { Text(p.seal) },
                                label = { Text(p.short, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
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
    }
}

@Composable
private fun CenterArea(panel: CabinPanel, state: CabinUiState, vm: CabinViewModel, draft: Draft) {
    Box(Modifier.fillMaxSize().background(Obsidian)) {
        when (panel) {
            CabinPanel.EXECUTION -> TerminalPanel(state, vm, draft)
            CabinPanel.LOGS -> LogsPanel(state)
            CabinPanel.HEATMAP -> HeatmapPanel(state)
            CabinPanel.ORBIT -> OrbitPanel(state)
            CabinPanel.CONNECTIONS -> ConnectionsPanel(state, vm)
        }
    }
}

@Composable
private fun VerticalRule() {
    Box(Modifier.width(1.dp).fillMaxHeight().background(Line))
}
