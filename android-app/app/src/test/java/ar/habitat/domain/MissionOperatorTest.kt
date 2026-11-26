package ar.habitat.domain

import ar.habitat.data.MockData
import ar.habitat.data.remote.HabitatNetwork
import ar.habitat.model.Command
import ar.habitat.model.CommandArgs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Trazabilidad: cada inspección guarda quién la inició (misma regla que `backend/habitat/domain.py`). */
class MissionOperatorTest {
    private val t0 = 1_700_000_000_000L

    private fun started(args: CommandArgs): ar.habitat.model.Mission {
        var s = HabitatDomain.transition(MockData.createDemoState(t0), DomainAction.SetChecks(true, args.property?.id), t0)
        s = HabitatDomain.transition(s, DomainAction.SendCommand(Command.C01, args), t0)
        s = HabitatDomain.transition(s, DomainAction.Tick, t0 + 1_000) // el robot acepta la orden
        return s.missions.last()
    }

    @Test fun `C01 registra el operador de la orden`() {
        val prop = MockData.createDemoState(t0).properties.first()
        assertEquals("Martina", started(CommandArgs(property = prop, operator = "Martina")).operator)
    }

    @Test fun `sin operador la inspeccion queda sin nombre`() {
        val prop = MockData.createDemoState(t0).properties.first()
        assertNull(started(CommandArgs(property = prop)).operator)
        assertNull(MockData.createDemoState(t0).missions.first().operator)
    }

    @Test fun `un estado del backend anterior al campo se lee con operador null`() {
        val json = """{"id":"m-1","property":{"id":"p","name":"Casa","address":"Calle 123","rooms":["A"],"route":["A"]},
            "scenario":"Normal","status":"Completed","rooms":{},"index":1,"startedAtMs":1}"""
        val adapter = HabitatNetwork().moshi.adapter(ar.habitat.model.Mission::class.java)
        assertNull(adapter.fromJson(json)!!.operator)
        assertEquals("Ana", adapter.fromJson(json.replace("\"index\"", "\"operator\":\"Ana\",\"index\""))!!.operator)
    }
}
