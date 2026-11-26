package ar.habitat.domain

import ar.habitat.data.MockData
import ar.habitat.domain.ParityContract.canon
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File

/**
 * Paridad con el backend: corre cada escena de `contract/parity` sobre [HabitatDomain] y compara, paso a paso, con
 * lo que produjo `backend/habitat/domain.py` (la referencia). Si divergen, la app habilita lo que el servidor rechaza
 * o la demo se comporta distinto de lo real.
 */
@RunWith(Parameterized::class)
class DomainParityFixturesTest(private val name: String, private val file: File) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun scenarios(): List<Array<Any>> = ParityContract.dir
            .listFiles { f -> f.isFile && f.extension == "json" }!!
            .sorted()
            .map { arrayOf(it.nameWithoutExtension, it) }
    }

    @Suppress("UNCHECKED_CAST")
    @Test fun `el dominio Kotlin reproduce la escena del backend`() {
        val scenario = ParityContract.read(file)
        val t0 = (scenario["t0"] as Number).toLong()
        val initial = scenario["initial"] as Map<String, Any?>?
        var state = MockData.createDemoState(t0).let { seed ->
            if (initial?.containsKey("availableRooms") == true) seed.copy(availableRooms = initial["availableRooms"] as List<String>?) else seed
        }
        val seedMissions = state.missions.mapTo(HashSet()) { it.id }
        val seedOrders = state.orders.mapTo(HashSet()) { it.id }
        val steps = scenario["steps"] as List<Map<String, Any?>>
        steps.forEachIndexed { i, step ->
            val now = t0 + (step["at_ms"] as Number).toLong()
            val action = step["action"] as Map<String, Any?>
            state = HabitatDomain.transition(state, ParityContract.toAction(action), now)
            val expected = canon(step["expect"] ?: return@forEachIndexed) as Map<String, Any?>
            val actual = canon(ParityContract.view(state, now, seedMissions, seedOrders, scenario["probeProperty"] as String?)) as Map<String, Any?>
            if (expected != actual) {
                // El primer paso que diverge: los siguientes suelen ser consecuencia.
                val diffs = (expected.keys + actual.keys).filter { expected[it] != actual[it] }
                    .joinToString("\n") { "  $it:\n    backend: ${expected[it]}\n    app:     ${actual[it]}" }
                fail("$name: paso $i (${action["type"]} @ ${step["at_ms"]} ms) diverge:\n$diffs")
            }
        }
    }
}

/** Las dos semillas demo (`seed.demo_state` y [MockData.createDemoState]) tienen que ser el mismo estado. */
class DemoSeedParityTest {
    @Test fun `la semilla demo es la misma que la del backend`() {
        val backend = canon(ParityContract.read(File(ParityContract.dir, "seed/demo_state.json")))
        val app = canon(ParityContract.toJsonValue(MockData.createDemoState(1_700_000_000_000L)))
        assertEquals(backend, app)
    }
}
