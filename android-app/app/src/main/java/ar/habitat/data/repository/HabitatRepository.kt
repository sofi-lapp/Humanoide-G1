package ar.habitat.data.repository

import ar.habitat.domain.DomainAction
import ar.habitat.model.DomainState
import ar.habitat.model.Mission
import ar.habitat.model.Property
import ar.habitat.model.RobotState
import kotlinx.coroutines.flow.StateFlow

/** De dónde sale el estado que se muestra: del robot en vivo o de lo guardado en el teléfono (sin conexión). */
enum class DataSource { Live, Cache }

data class RepoSnapshot(
    val state: DomainState,
    val serverNowMs: Long,
    val source: DataSource,
    val robotAdapter: String = "",
    /** Si se pueden usar las acciones del «Simulador de pruebas» (en demo, siempre). */
    val testActions: Boolean = true,
    /** Quién opera el robot (en demo, el nombre local). */
    val operator: String? = null,
)

/**
 * Única puerta del ViewModel a los datos. Hay dos implementaciones: [DemoHabitatRepository] (el dominio corre en
 * el teléfono) y [RemoteHabitatRepository] (decide el backend). El ViewModel no sabe cuál usa.
 */
interface HabitatRepository {
    val snapshots: StateFlow<RepoSnapshot?>

    /** Publica el primer estado. Falla solo si no hay servidor ni datos guardados para mostrar. */
    suspend fun start(): Result<DataSource>

    /** Envía una intención. El fallo vuelve al ViewModel: nunca se descarta en silencio. */
    suspend fun dispatch(action: DomainAction): Result<Unit>

    fun close()
}

/**
 * Lo que se guarda en el teléfono: propiedades, inspecciones y el último estado conocido del robot (para no mostrar
 * valores inventados sin conexión). Lo efímero (órdenes, alertas, eventos) no se guarda.
 */
data class CachedHistory(
    val properties: List<Property>,
    val missions: List<Mission>,
    val battery: Int,
    val robot: RobotState,
    val savedAtMs: Long,
)

interface HabitatCache {
    suspend fun load(): CachedHistory?
    suspend fun save(history: CachedHistory)
}
