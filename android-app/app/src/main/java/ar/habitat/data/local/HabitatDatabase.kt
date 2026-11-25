package ar.habitat.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import ar.habitat.data.repository.CachedHistory
import ar.habitat.data.repository.HabitatCache

@Database(
    entities = [PropertyEntity::class, MissionEntity::class, SyncInfoEntity::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class HabitatDatabase : RoomDatabase() {
    abstract fun dao(): HabitatDao

    companion object {
        /** Un archivo por modo: la demo y el cache del backend no se pisan. */
        fun open(context: Context, name: String): HabitatDatabase =
            Room.databaseBuilder(context.applicationContext, HabitatDatabase::class.java, name).build()
    }
}

/** [HabitatCache] sobre Room. `sourceKey` identifica de dónde son los datos ("demo" o la URL del backend). */
class RoomHabitatCache(private val dao: HabitatDao, private val sourceKey: String) : HabitatCache {
    override suspend fun load(): CachedHistory? {
        val info = dao.syncInfo()?.takeIf { it.sourceKey == sourceKey } ?: return null
        return CachedHistory(
            properties = dao.properties().map { it.toModel() },
            missions = dao.missions().map { it.toModel() },
            battery = info.lastBattery,
            robot = info.lastRobotState,
            savedAtMs = info.savedAtMs,
        )
    }

    override suspend fun save(history: CachedHistory) = dao.save(
        sourceKey,
        history.properties.map { it.toEntity() },
        history.missions.map { it.toEntity() },
        SyncInfoEntity(sourceKey = sourceKey, savedAtMs = history.savedAtMs, lastBattery = history.battery, lastRobotState = history.robot),
    )
}
