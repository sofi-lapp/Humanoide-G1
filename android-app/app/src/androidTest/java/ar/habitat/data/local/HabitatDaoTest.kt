package ar.habitat.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import ar.habitat.data.MockData
import ar.habitat.data.repository.CachedHistory
import ar.habitat.model.Mission
import ar.habitat.model.Property
import ar.habitat.model.RobotState
import ar.habitat.model.MissionStatus
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Corre sobre SQLite real (en memoria) en el emulador: valida FK, cascada, conversores y la transacción. */
@RunWith(AndroidJUnit4::class)
class HabitatDaoTest {
    private lateinit var db: HabitatDatabase
    private lateinit var cache: RoomHabitatCache
    private val demo = MockData.createDemoState(1_000L)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), HabitatDatabase::class.java).build()
        cache = RoomHabitatCache(db.dao(), "demo")
    }

    @After fun tearDown() = db.close()

    private fun history(properties: List<Property>, missions: List<Mission>, savedAtMs: Long) =
        CachedHistory(properties, missions, battery = 64, robot = RobotState.Busy, savedAtMs = savedAtMs)

    @Test fun recuerda_el_ultimo_estado_conocido_del_robot() = runTest {
        cache.save(history(demo.properties, demo.missions, 1L))
        val loaded = cache.load()!!
        assertEquals(64, loaded.battery)
        assertEquals(RobotState.Busy, loaded.robot)
    }

    @Test fun guarda_y_recupera_propiedades_e_historial_completos() = runTest {
        cache.save(history(demo.properties, demo.missions, 5_000L))
        val loaded = cache.load()!!
        assertEquals(demo.properties, loaded.properties)
        assertEquals(demo.missions.map { it.id }, loaded.missions.map { it.id })
        assertEquals(demo.missions.first().rooms, loaded.missions.first().rooms) // conversor del mapa de ambientes
        assertEquals(5_000L, loaded.savedAtMs)
    }

    @Test fun editar_una_propiedad_no_borra_sus_inspecciones() = runTest {
        // Con @Insert(REPLACE) la fila se borra y se reinserta, y la cascada de la FK se lleva las inspecciones.
        cache.save(history(demo.properties, demo.missions, 1L))
        val editada = demo.properties.first().copy(name = "Depto. Aráoz (editado)")
        cache.save(history(listOf(editada) + demo.properties.drop(1), demo.missions, 2L))
        val loaded = cache.load()!!
        assertEquals("Depto. Aráoz (editado)", loaded.properties.first().name)
        assertEquals(demo.missions.size, loaded.missions.size)
    }

    @Test fun el_historial_conserva_la_ruta_que_tenia_la_propiedad_al_inspeccionar() = runTest {
        cache.save(history(demo.properties, demo.missions, 1L))
        val original = demo.missions.first().property
        val nuevaRuta = demo.properties.first().copy(route = original.route.reversed())
        cache.save(history(listOf(nuevaRuta) + demo.properties.drop(1), demo.missions, 2L))
        assertEquals(original.route, cache.load()!!.missions.first().property.route)
    }

    @Test fun los_datos_de_otro_backend_no_se_mezclan() = runTest {
        cache.save(history(demo.properties, demo.missions, 1L))
        val otro = RoomHabitatCache(db.dao(), "http://otro-robot:8000")
        assertNull(otro.load())
        otro.save(history(demo.properties.take(1), emptyList(), 2L))
        assertNull(cache.load()) // al cambiar de fuente se reemplaza todo, en una sola transacción
        assertEquals(1, otro.load()!!.properties.size)
    }

    @Test fun estado_de_la_inspeccion_se_guarda_como_enum() = runTest {
        val abortada = demo.missions.first().copy(id = "m-x", status = MissionStatus.Aborted, endedAtMs = 9L)
        cache.save(history(demo.properties, listOf(abortada), 1L))
        val loaded = cache.load()!!.missions.single()
        assertEquals(MissionStatus.Aborted, loaded.status)
        assertEquals(9L, loaded.endedAtMs)
    }

    @Test fun guarda_y_recupera_quien_opero_la_inspeccion() = runTest {
        val operada = demo.missions.first().copy(id = "m-op", operator = "Martina")
        cache.save(history(demo.properties, listOf(operada, demo.missions[1]), 1L))
        val loaded = cache.load()!!.missions
        assertEquals("Martina", loaded.first { it.id == "m-op" }.operator)
        assertNull(loaded.first { it.id == demo.missions[1].id }.operator)
    }
}
