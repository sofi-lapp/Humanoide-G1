package ar.habitat.domain

import ar.habitat.data.MockData
import ar.habitat.model.AlertKind
import ar.habitat.model.AlertSeverity
import ar.habitat.model.Command
import ar.habitat.model.CommandArgs
import ar.habitat.model.DomainState
import ar.habitat.model.MissionStatus
import ar.habitat.model.Property
import ar.habitat.model.RobotState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Las mismas reglas que `backend/habitat/domain.py` (tests en `backend/tests`). En modo demo este dominio decide;
 * conectado al backend, decide qué botones habilitar. Si divergen, la app habilita lo que el servidor rechaza.
 */
class HabitatDomainParityTest {
    private val t0 = 1_700_000_000_000L

    private fun ready(available: List<String>?): DomainState {
        val s = MockData.createDemoState(t0).copy(availableRooms = available)
        return HabitatDomain.transition(s, DomainAction.SetChecks(true, s.properties.first().id), t0)
    }

    private fun reasonFor(state: DomainState, rooms: List<String>) = HabitatDomain.disabledReason(
        state, Command.C01, t0, CommandArgs(property = Property(state.properties.first().id, "Prueba", "Calle de prueba 123", rooms)),
    )

    @Test fun `C01 rechaza ambientes que no existen en el plano cargado`() {
        val msg = reasonFor(ready(listOf("Living", "Cocina", "Baño")), listOf("Living", "Balcón", "Lavadero"))
        assertTrue(msg, msg.contains("Balcón") && msg.contains("Lavadero") && msg.contains("plano"))
    }

    @Test fun `los nombres se comparan sin tildes ni mayusculas`() {
        assertEquals("", reasonFor(ready(listOf("Living", "Baño", "Dormitorio 2")), listOf("living", "BANO", "dormitorio  2")))
    }

    @Test fun `la detencion no espera a otra orden pendiente`() {
        var s = ready(null)
        s = HabitatDomain.transition(s, DomainAction.SendCommand(Command.C01, CommandArgs(property = s.properties.first())), t0)
        repeat(6) { s = HabitatDomain.transition(s, DomainAction.Tick, t0 + 500L * (it + 1)) }
        s = HabitatDomain.transition(s, DomainAction.SendCommand(Command.C02), t0 + 3_000)
        assertEquals("", HabitatDomain.disabledReason(s, Command.C06, t0 + 3_000, CommandArgs(confirmed = true)))
        assertTrue(HabitatDomain.disabledReason(s, Command.C05, t0 + 3_000, CommandArgs(confirmed = true)).isNotBlank())
    }

    @Test fun `una orden no habilitada se rechaza con el motivo, como el backend`() {
        val s = ready(null)
        assertTrue(HabitatDomain.rejectionReason(s, DomainAction.SendCommand(Command.C02), t0).contains("inspección"))
        val invalida = Property("p-x", "X", "Calle 1", emptyList())
        assertTrue(HabitatDomain.rejectionReason(s, DomainAction.SaveProperty(invalida), t0).isNotBlank())
        assertEquals("", HabitatDomain.rejectionReason(s, DomainAction.SetChecks(true, s.properties.first().id), t0))
    }

    @Test fun `sin plano vale cualquier ambiente`() {
        assertEquals("", reasonFor(ready(null), listOf("Balcón")))
    }

    private fun returning(): Pair<DomainState, Long> {
        var t = t0
        var s = ready(null)
        s = HabitatDomain.transition(s, DomainAction.SendCommand(Command.C01, CommandArgs(property = s.properties.first())), t)
        while (HabitatDomain.activeMission(s)?.status != MissionStatus.Returning) {
            t += 500
            s = HabitatDomain.transition(s, DomainAction.Tick, t)
            check(t - t0 < 120_000) { "la inspección no llegó a regresar" }
        }
        return s to t
    }

    @Test fun `regreso bloqueado cierra incompleta con el robot detenido fuera de P`() {
        val (returning, t) = returning()
        val s = HabitatDomain.transition(returning, DomainAction.BlockPath, t)
        assertEquals(null, HabitatDomain.activeMission(s))
        assertEquals(MissionStatus.Incomplete, s.missions.last().status)
        assertEquals(RobotState.Stopped, s.robot)
        assertEquals("Fuera del punto seguro", s.location)
        assertTrue(s.alerts.any { it.active && it.severity == AlertSeverity.Critical && it.kind == AlertKind.RETURN_BLOCKED })

        val recovered = HabitatDomain.transition(s, DomainAction.Recover(presence = true), t)
        assertEquals(RobotState.Ready, recovered.robot)
        assertEquals("P", recovered.location)
        assertTrue(recovered.alerts.none { it.active && it.kind == AlertKind.RETURN_BLOCKED })
    }

    @Test fun `la recuperacion presencial deja el robot en P`() {
        var s = ready(null)
        s = HabitatDomain.transition(s, DomainAction.SendCommand(Command.C01, CommandArgs(property = s.properties.first())), t0)
        repeat(6) { s = HabitatDomain.transition(s, DomainAction.Tick, t0 + 500L * (it + 1)) }
        s = HabitatDomain.transition(s, DomainAction.SimulateFall, t0 + 4_000)
        s = HabitatDomain.transition(s, DomainAction.Recover(presence = true), t0 + 4_000)
        assertEquals("P", s.location)
    }

    @Test fun `reconectar durante el regreso informa la ubicacion real`() {
        val (returning, t) = returning()
        var s = HabitatDomain.transition(returning, DomainAction.SetNetwork(false), t)
        s = HabitatDomain.transition(s, DomainAction.SetNetwork(true), t + 3_000)
        assertEquals(MissionStatus.Incomplete, s.missions.last().status)
        assertEquals("P", s.location) // el robot del teléfono vuelve a P al instante, como SimulatedRobot
    }
    @Test fun `las reglas usan el tipo de alerta y no su texto`() {
        var s = ready(null)
        s = HabitatDomain.transition(s, DomainAction.SendCommand(Command.C01, CommandArgs(property = s.properties.first())), t0)
        repeat(4) { s = HabitatDomain.transition(s, DomainAction.Tick, t0 + 500L * (it + 1)) }
        s = HabitatDomain.transition(s, DomainAction.SetBattery(20), t0 + 2_000)
        assertTrue(s.alerts.any { it.active && it.kind == AlertKind.BATTERY_LOW })
        s = HabitatDomain.transition(s, DomainAction.SendCommand(Command.C02), t0 + 2_000)
        repeat(4) { s = HabitatDomain.transition(s, DomainAction.Tick, t0 + 2_000 + 500L * (it + 1)) }
        // El texto puede cambiar sin tocar las reglas: la batería baja no bloquea reanudar.
        s = s.copy(alerts = s.alerts.map { it.copy(text = "otro texto") })
        assertEquals("", HabitatDomain.disabledReason(s, Command.C03, t0 + 4_000))
        s = HabitatDomain.transition(s, DomainAction.SetBattery(80), t0 + 4_000)
        assertTrue(s.alerts.none { it.active && it.kind == AlertKind.BATTERY_LOW })
    }

    @Test fun `los motivos usan voseo, con el mismo texto que el backend`() {
        val s = MockData.createDemoState(t0)
        assertEquals("Completá las comprobaciones previas explícitas.", HabitatDomain.disabledReason(s, Command.C01, t0))
        assertEquals("Seleccioná una alerta existente.", HabitatDomain.disabledReason(s, Command.C07, t0))
    }
}
