package ar.habitat.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

@Dao
abstract class HabitatDao {
    // ORDER BY rowid conserva el orden de la lista del dominio (que usa la última inspección como la más reciente).
    // @Upsert no cambia el rowid de una fila existente, así que editar no reordena.
    @Query("SELECT * FROM properties ORDER BY rowid")
    abstract suspend fun properties(): List<PropertyEntity>

    @Query("SELECT * FROM missions ORDER BY rowid")
    abstract suspend fun missions(): List<MissionEntity>

    @Query("SELECT * FROM sync_info WHERE id = 1")
    abstract suspend fun syncInfo(): SyncInfoEntity?

    // @Upsert y no @Insert(REPLACE): REPLACE borra la fila y la vuelve a insertar, y el ON DELETE CASCADE de la FK
    // se llevaría puestas todas las inspecciones de la propiedad.
    @Upsert
    abstract suspend fun upsertProperties(items: List<PropertyEntity>)

    @Upsert
    abstract suspend fun upsertMissions(items: List<MissionEntity>)

    @Upsert
    abstract suspend fun upsertSyncInfo(info: SyncInfoEntity)

    /** Borra todo: las inspecciones caen por la FK en cascada. */
    @Query("DELETE FROM properties")
    abstract suspend fun clear()

    /** Todo o nada: si falla a mitad de camino no quedan propiedades nuevas con inspecciones viejas. */
    @Transaction
    open suspend fun save(sourceKey: String, properties: List<PropertyEntity>, missions: List<MissionEntity>, info: SyncInfoEntity) {
        if (syncInfo()?.sourceKey != sourceKey) clear() // datos de otro backend: no se mezclan
        upsertProperties(properties)
        val known = properties.mapTo(HashSet()) { it.id }
        upsertMissions(missions.filter { it.propertyId in known })
        upsertSyncInfo(info.copy(sourceKey = sourceKey))
    }
}
