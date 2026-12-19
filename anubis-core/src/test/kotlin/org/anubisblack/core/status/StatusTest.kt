package org.anubisblack.core.status

import org.anubisblack.core.chat.ChatSession
import org.anubisblack.core.reasoning.PromptVault
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StatusTest {
    @Test fun agenteActivoGanaSobreErrorYSinNadaEsIdle() {
        assertEquals(AgentState.ACTIVO, Status.agent(busy = true, lastOperationFailed = true))
        assertEquals(AgentState.ACTIVO, Status.agent(busy = true, lastOperationFailed = false))
        assertEquals(AgentState.ERROR, Status.agent(busy = false, lastOperationFailed = true))
        assertEquals(AgentState.IDLE, Status.agent(busy = false, lastOperationFailed = false))
    }

    @Test fun enlaceDelNucleoSegunPingYLatencia() {
        assertEquals(LinkState.LOCAL, Status.engineLink(isLocal = true, online = true, latencyMs = 10))
        assertEquals(LinkState.SIN_COMPROBAR, Status.engineLink(false, null, null))
        assertEquals(LinkState.OFFLINE, Status.engineLink(false, false, null))
        assertEquals(LinkState.ONLINE, Status.engineLink(false, true, 120))
        assertEquals(LinkState.ONLINE, Status.engineLink(false, true, null))
        assertEquals(LinkState.ONLINE, Status.engineLink(false, true, Status.DEGRADED_LATENCY_MS - 1))
        assertEquals(LinkState.DEGRADADO, Status.engineLink(false, true, Status.DEGRADED_LATENCY_MS))
    }

    @Test fun activoIncluyeDegradadoYLocalPeroNoOfflineNiSinConfigurar() {
        assertTrue(Status.isActive(LinkState.ONLINE)); assertTrue(Status.isActive(LinkState.DEGRADADO)); assertTrue(Status.isActive(LinkState.LOCAL))
        for (s in listOf(LinkState.OFFLINE, LinkState.SIN_COMPROBAR, LinkState.SIN_CONFIGURAR)) assertFalse(Status.isActive(s))
    }

    @Test fun elPromptPorDefectoCabeEnElLimiteParaPoderRestablecerlo() {
        assertTrue(PromptVault.GUARDIAN.length <= ChatSession.MAX_SYSTEM_PROMPT, "GUARDIAN mide ${PromptVault.GUARDIAN.length}")
    }
}
