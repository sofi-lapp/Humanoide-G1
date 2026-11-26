package ar.habitat.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import ar.habitat.model.Mission
import ar.habitat.model.MissionStatus
import ar.habitat.model.Property
import ar.habitat.model.RobotState
import ar.habitat.model.RoomResult
import ar.habitat.model.Scenario

@Entity(tableName = "properties")
data class PropertyEntity(
    @PrimaryKey val id: String,
    val name: String,
    val address: String,
    val rooms: List<String>,
    val route: List<String>,
)

/**
 * Una inspección guarda una copia de la propiedad tal como era al iniciarla (`property_snapshot`): si después se
 * edita la ruta, el historial no cambia. La FK a `properties` asegura que no queden inspecciones huérfanas.
 */
@Entity(
    tableName = "missions",
    foreignKeys = [
        ForeignKey(
            entity = PropertyEntity::class,
            parentColumns = ["id"],
            childColumns = ["property_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("property_id")],
)
data class MissionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "property_id") val propertyId: String,
    @ColumnInfo(name = "property_snapshot") val property: Property,
    val scenario: Scenario,
    val status: MissionStatus,
    @ColumnInfo(name = "route_index") val routeIndex: Int,
    @ColumnInfo(name = "started_at_ms") val startedAtMs: Long,
    @ColumnInfo(name = "ended_at_ms") val endedAtMs: Long?,
    val rooms: Map<String, RoomResult>,
    /** Columna agregada en la versión 2 de la base (ver `MIGRATION_1_2`); null en las inspecciones anteriores. */
    val operator: String? = null,
)

/** Una sola fila: de qué fuente son los datos (demo o la URL de un backend), cuándo se guardaron y el último estado del robot. */
@Entity(tableName = "sync_info")
data class SyncInfoEntity(
    @PrimaryKey val id: Int = 1,
    @ColumnInfo(name = "source_key") val sourceKey: String,
    @ColumnInfo(name = "saved_at_ms") val savedAtMs: Long,
    @ColumnInfo(name = "last_battery") val lastBattery: Int,
    @ColumnInfo(name = "last_robot_state") val lastRobotState: RobotState,
)

fun Property.toEntity() = PropertyEntity(id, name, address, rooms, route)
fun PropertyEntity.toModel() = Property(id, name, address, rooms, route)

fun Mission.toEntity() = MissionEntity(id, property.id, property, scenario, status, index, startedAtMs, endedAtMs, rooms, operator)
fun MissionEntity.toModel() = Mission(id, property, scenario, status, rooms, routeIndex, startedAtMs, endedAtMs, operator)
