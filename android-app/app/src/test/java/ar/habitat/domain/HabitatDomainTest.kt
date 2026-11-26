package ar.habitat.domain

import ar.habitat.data.MockData
import ar.habitat.model.Command
import ar.habitat.model.CommandArgs
import ar.habitat.model.DomainState
import ar.habitat.model.MissionStatus
import ar.habitat.model.NextAction
import ar.habitat.model.TelemetryFreshness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitatDomainTest {
    private val now = 1_700_000_002_000L

    @Test fun `comprobaciones sin identidad no habilitan iniciar`() {
        val state = HabitatDomain.transition(MockData.createDemoState(now), DomainAction.SetChecks(true), now)
        assertFalse(state.checks)
    }

    @Test fun `informe abortado completo no es favorable`() {
        val mission = MockData.createDemoState(now).missions.first().copy(status = MissionStatus.Aborted)
        assertFalse(HabitatDomain.computeReport(mission).favorable)
    }

    @Test fun `identidad invalida distinta y orden activa fallan cerrado`() {
        var state = MockData.createDemoState(now)
        val first = state.properties.first()
        val second = state.properties[1]
        listOf(null, "", "missing").forEach { id ->
            assertFalse(HabitatDomain.transition(state, DomainAction.SetChecks(true, id), now).checks)
            assertTrue(HabitatDomain.rejectionReason(state, DomainAction.SetChecks(true, id), now).isNotBlank())
        }
        state = HabitatDomain.transition(state, DomainAction.SetChecks(true, first.id), now)
        assertEquals("", HabitatDomain.disabledReason(state, Command.C01, now, CommandArgs(property = first)))
        assertTrue(HabitatDomain.disabledReason(state, Command.C01, now, CommandArgs(property = second)).isNotBlank())
        val reset = HabitatDomain.transition(state, DomainAction.SetChecks(false, second.id), now)
        assertFalse(reset.checks)
        state = HabitatDomain.transition(state, DomainAction.SendCommand(Command.C01, CommandArgs(property = first)), now)
        assertTrue(HabitatDomain.rejectionReason(state, DomainAction.SetChecks(false, second.id), now).isNotBlank())
        assertEquals(first.id, HabitatDomain.transition(state, DomainAction.SetChecks(false, second.id), now).checksPropertyId)
        state = HabitatDomain.transition(state, DomainAction.Tick, now + 1000)
        assertFalse(state.checks)
        assertFalse(HabitatDomain.transition(state, DomainAction.SetChecks(true, first.id), now + 1000).checks)
    }

    @Test fun `dictamen global exige cierre y todos los ambientes completos`() {
        val mission = MockData.createDemoState(now).missions.first()
        assertTrue(HabitatDomain.computeReport(mission).favorable)
        listOf(MissionStatus.Aborted, MissionStatus.Cancelled, MissionStatus.Incomplete, MissionStatus.Running).forEach {
            assertFalse(HabitatDomain.computeReport(mission.copy(status = it)).favorable)
        }
        val name = mission.property.rooms.first()
        listOf(0f, 0.5f).forEach { coverage ->
            val partial = mission.copy(rooms = mission.rooms + (name to mission.rooms.getValue(name).copy(coverage = coverage)))
            val report = HabitatDomain.computeReport(partial)
            assertFalse(report.favorable)
            assertTrue(report.rooms.first().uniqueIds.isNotEmpty())
        }
        assertFalse(HabitatDomain.computeReport(mission.copy(rooms = mission.rooms - name)).favorable)
        val excess = mission.copy(rooms = mission.rooms + (name to mission.rooms.getValue(name).copy(ids = (1..6).map { "$it" })))
        assertEquals("desfavorable", HabitatDomain.computeReport(excess).verdict)
    }

    @Test fun `guardar ambientes desconocidos o duplicados falla antes de mutar`() {
        val state = MockData.createDemoState(now)
        val property = state.properties.first()
        listOf(listOf("Inventado"), listOf("Living", "Living"), emptyList()).forEach { rooms ->
            val action = DomainAction.SaveProperty(property.copy(rooms = rooms, route = rooms))
            assertTrue(HabitatDomain.rejectionReason(state, action, now).isNotBlank())
            assertEquals(state.properties, HabitatDomain.transition(state, action, now).properties)
        }
    }

    private fun running(): DomainState {
        val start = now - 2_000L
        var state = MockData.createDemoState(start)
        state = HabitatDomain.transition(state, DomainAction.SetChecks(true, state.properties.first().id), start)
        state = HabitatDomain.transition(
            state, DomainAction.SendCommand(Command.C01, CommandArgs(property = state.properties.first())), start,
        )
        return HabitatDomain.transition(state, DomainAction.Tick, start + 1_000L)
    }

    private fun guidance(state: DomainState): NextAction {
        val mission = HabitatDomain.activeMission(state)!!
        return HabitatDomain.deriveNextAction(
            state = state,
            latest = mission,
            fresh = TelemetryFreshness.Recent,
            telemetryAgeMs = 0,
            lastOrder = state.orders.lastOrNull(),
            activeRoom = mission.rooms[mission.property.route[mission.index]],
        )
    }

    private fun assertClearedGuidance(cause: DomainAction) {
        val stuck = HabitatDomain.transition(running(), cause, now)
        assertEquals(MissionStatus.Stuck, HabitatDomain.activeMission(stuck)!!.status)
        val cleared = HabitatDomain.transition(stuck, DomainAction.ClearPath(presence = true), now)
        val action = guidance(cleared)

        assertEquals("Causa despejada: el robot sigue detenido", action.title)
        assertTrue(action.body, action.body.contains("«Reanudar»"))
        assertFalse(action.body, action.body.contains("doble de lo previsto"))
        assertEquals(MissionStatus.Stuck, HabitatDomain.activeMission(cleared)!!.status)
        assertFalse(cleared.movement)
        assertEquals("", HabitatDomain.disabledReason(cleared, Command.C03, now))
    }

    @Test fun `despejar un paso pide reanudar sin inventar una demora`() {
        assertClearedGuidance(DomainAction.BlockPath)
    }

    @Test fun `resolver una demora pide reanudar sin informar una demora vigente`() {
        assertClearedGuidance(DomainAction.SetTimeRatio(2.5f))
    }

    @Test fun `un paso aun bloqueado conserva su advertencia`() {
        val state = HabitatDomain.transition(running(), DomainAction.BlockPath, now)
        assertEquals("Paso bloqueado: el robot está detenido", guidance(state).title)
        assertTrue(HabitatDomain.disabledReason(state, Command.C03, now).isNotBlank())
        assertFalse(state.movement)
    }

    @Test fun `una demora aun vigente conserva su advertencia`() {
        val state = HabitatDomain.transition(running(), DomainAction.SetTimeRatio(2.5f), now)
        assertEquals("Avance demorado: el robot está detenido", guidance(state).title)
        assertTrue(guidance(state).body.contains("doble de lo previsto"))
        assertTrue(HabitatDomain.disabledReason(state, Command.C03, now).isNotBlank())
        assertFalse(state.movement)
    }
}
