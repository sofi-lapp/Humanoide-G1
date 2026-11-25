package ar.habitat.domain

import ar.habitat.model.Mission
import ar.habitat.model.MissionStatus
import ar.habitat.model.Property
import ar.habitat.model.RoomObstacles
import ar.habitat.model.RoomResult
import ar.habitat.model.Scenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** La tarjeta «Objetos en el ambiente» sigue la regla del informe: por ambiente, nunca la suma de la inspección. */
class RoomObstaclesTest {
    private val route = listOf("Living", "Cocina", "Baño")

    private fun ids(room: String, n: Int) = List(n) { "$room:objeto-${it + 1}" }

    private fun mission(status: MissionStatus, index: Int, counts: List<Int>) = Mission(
        id = "m-1",
        property = Property("p-1", "Depto", "Calle 123", route),
        scenario = Scenario.Normal,
        status = status,
        rooms = route.zip(counts).associate { (room, n) -> room to RoomResult(ids = ids(room, n) + ids(room, n)) },
        index = index,
        startedAtMs = 0L,
    )

    @Test fun `sin inspeccion no hay objetos`() {
        assertEquals(RoomObstacles(null, 0), HabitatDomain.roomObstacles(null))
    }

    @Test fun `en curso cuenta los objetos unicos del ambiente actual`() {
        val obstacles = HabitatDomain.roomObstacles(mission(MissionStatus.Running, index = 1, counts = listOf(5, 2, 0)))
        assertEquals(RoomObstacles("Cocina", 2), obstacles)
        assertFalse(obstacles.unfavorable)
    }

    @Test fun `seis en total repartidos entre ambientes no es desfavorable`() {
        val obstacles = HabitatDomain.roomObstacles(mission(MissionStatus.Returning, index = 3, counts = listOf(3, 3, 0)))
        assertEquals(3, obstacles.count)
        assertFalse(obstacles.unfavorable)
    }

    @Test fun `al terminar muestra el peor ambiente y avisa desde seis`() {
        val obstacles = HabitatDomain.roomObstacles(mission(MissionStatus.Completed, index = 3, counts = listOf(1, 6, 2)))
        assertEquals(RoomObstacles("Cocina", 6), obstacles)
        assertTrue(obstacles.unfavorable)
        // Mismo umbral que el veredicto del informe.
        assertEquals("desfavorable", HabitatDomain.roomVerdict(RoomResult(ids = ids("Cocina", 6))))
    }
}
