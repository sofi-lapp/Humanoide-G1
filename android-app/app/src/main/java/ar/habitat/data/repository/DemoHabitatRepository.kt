package ar.habitat.data.repository

import ar.habitat.data.MockData
import ar.habitat.domain.DomainAction
import ar.habitat.domain.HabitatDomain
import ar.habitat.model.DomainState
import ar.habitat.model.MissionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Modo demo: el dominio corre en el teléfono, sin backend. Propiedades e historial se guardan en [cache], así que
 * sobreviven a cerrar la app. Es dueño de [scope].
 */
class DemoHabitatRepository(
    private val cache: HabitatCache,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val seed: (Long) -> DomainState = MockData::createDemoState,
    private val tickMs: Long = 500L,
    /** Sin backend no hay sesión: el nombre solo se muestra. */
    private val operator: String = "",
) : HabitatRepository {
    private val _snapshots = MutableStateFlow<RepoSnapshot?>(null)
    override val snapshots: StateFlow<RepoSnapshot?> = _snapshots.asStateFlow()
    private val history = HistoryWriter(cache, clock)

    override suspend fun start(): Result<DataSource> {
        val now = clock()
        val cached = cache.load()
        val initial = if (cached == null) seed(now) else restore(seed(now), cached, now)
        publish(initial, now)
        scope.launch {
            while (isActive) {
                delay(tickMs)
                apply(DomainAction.Tick)
            }
        }
        return Result.success(DataSource.Live)
    }

    override suspend fun dispatch(action: DomainAction): Result<Unit> {
        val current = _snapshots.value?.state
        val reason = if (current == null) "" else HabitatDomain.rejectionReason(current, action, clock())
        // Igual que el backend: lo que el dominio no ejecutaría vuelve como error, no como éxito silencioso.
        if (reason.isNotBlank()) return Result.failure(IllegalStateException(reason))
        apply(withOperator(action))
        return Result.success(Unit)
    }

    override fun close() = scope.cancel()

    private suspend fun apply(action: DomainAction) {
        val current = _snapshots.value?.state ?: return
        val now = clock()
        publish(HabitatDomain.transition(current, action, now), now)
    }

    private suspend fun publish(state: DomainState, now: Long) {
        _snapshots.value = RepoSnapshot(state, now, DataSource.Live, operator = operator.ifBlank { null })
        history.save(state)
    }

    /** Como hace el backend con su sesión: la orden lleva quién la envió (así C01 registra quién inspeccionó). */
    private fun withOperator(action: DomainAction): DomainAction =
        if (action is DomainAction.SendCommand && operator.isNotBlank()) {
            action.copy(args = action.args.copy(operator = operator))
        } else {
            action
        }

    private fun restore(seed: DomainState, cached: CachedHistory, now: Long): DomainState = seed.copy(
        properties = cached.properties,
        // Misma regla que el backend al reiniciarse: una inspección que estaba viva no tiene garantía sobre el robot.
        missions = cached.missions.map {
            if (it.status.isTerminal) it else it.copy(status = MissionStatus.Aborted, endedAtMs = now)
        },
    )
}
