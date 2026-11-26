package ar.habitat.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Migración real sobre SQLite del emulador: arma la base v1 con el esquema exportado (`app/schemas/1.json`), la
 * migra a v2 y Room valida que el resultado coincida con `2.json`. Si alguien cambia una entidad sin migrar, falla.
 */
@RunWith(AndroidJUnit4::class)
class HabitatMigrationTest {
    private val dbName = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), HabitatDatabase::class.java)

    @Test fun migra_de_1_a_2_sin_perder_el_historial() {
        helper.createDatabase(dbName, 1).apply {
            execSQL(
                "INSERT INTO properties (id, name, address, rooms, route) VALUES " +
                    "('p-1', 'Depto. Aráoz', 'Aráoz 2147, Palermo', '[\"Living\"]', '[\"Living\"]')",
            )
            execSQL(
                "INSERT INTO missions (id, property_id, property_snapshot, scenario, status, route_index, " +
                    "started_at_ms, ended_at_ms, rooms) VALUES ('m-1', 'p-1', " +
                    "'{\"id\":\"p-1\",\"name\":\"Depto. Aráoz\",\"address\":\"Aráoz 2147, Palermo\",\"rooms\":[\"Living\"],\"route\":[\"Living\"]}', " +
                    "'Normal', 'Completed', 1, 100, 200, '{\"Living\":{\"ids\":[\"silla-1\"],\"coverage\":1.0}}')",
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(dbName, 2, true, HabitatDatabase.MIGRATION_1_2)
        migrated.query("SELECT id, status, operator FROM missions").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals("m-1", c.getString(0))
            assertEquals("Completed", c.getString(1))
            assertEquals(true, c.isNull(2)) // las inspecciones previas no tienen operador
        }
        migrated.close()
    }

    @Test fun la_base_migrada_se_abre_con_room_y_lee_el_historial() = runTest {
        helper.createDatabase(dbName, 1).apply {
            execSQL("INSERT INTO properties (id, name, address, rooms, route) VALUES ('p-1', 'Casa', 'Calle 123', '[\"A\"]', '[\"A\"]')")
            execSQL(
                "INSERT INTO missions (id, property_id, property_snapshot, scenario, status, route_index, " +
                    "started_at_ms, ended_at_ms, rooms) VALUES ('m-1', 'p-1', " +
                    "'{\"id\":\"p-1\",\"name\":\"Casa\",\"address\":\"Calle 123\",\"rooms\":[\"A\"],\"route\":[\"A\"]}', " +
                    "'Normal', 'Completed', 1, 100, 200, '{}')",
            )
            close()
        }
        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), HabitatDatabase::class.java, dbName)
            .addMigrations(*HabitatDatabase.MIGRATIONS)
            .build()
        val mission = db.dao().missions().single().toModel()
        assertEquals("m-1", mission.id)
        assertNull(mission.operator)
        db.close()
    }
}
