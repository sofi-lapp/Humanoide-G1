package ar.habitat.data.repository

import ar.habitat.domain.DomainAction
import ar.habitat.domain.HabitatDomain
import ar.habitat.model.AlertItem
import ar.habitat.model.AlertSeverity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Resultado de abrir una conexión; la capa de UI decide cómo explicarlo al operador. */
sealed interface OpenOutcome {
    data object Opened : OpenOutcome

    /** La fábrica rechazó los datos (por ejemplo, una dirección inválida para el cliente de red). */
    data class CreateFailed(val error: Throwable) : OpenOutcome

    /** El repositorio se creó pero no logró arrancar (sin red, otro operador, etc.). */
    data class StartFailed(val error: Throwable) : OpenOutcome
}

/**
 * Conexión con el robot con vida de proceso, no de pantalla. La posee `AppContainer`: recrear la Activity o el
 * ViewModel no cierra el repositorio, no reabre la sesión de operador ni reinicia la deduplicación de alertas.
 *
 * Mientras la Activity no está, sigue avisando alertas críticas y pidiendo el monitoreo en primer plano. No sabe nada
 * de la UI: solo expone [state] y operaciones suspendibles. Un proceso nuevo siempre empieza desconectado.
 */
class InspectionConnection(
    private val repositories: RepositoryFactory,
    private val settings: SettingsStore,
    private val notifier: AlertNotifier,
    private val monitoring: InspectionMonitoring,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class State(
        val connected: Boolean = false,
        /** Vacía en modo demo. */
        val remoteUrl: String = "",
        /** Último estado recibido del repositorio actual; null sin conexión. */
        val snapshot: RepoSnapshot? = null,
        /** Diferencia entre el reloj del servidor y el del teléfono, medida cuando llegó [snapshot]. */
        val clockOffsetMs: Long = 0L,
        /** Cuántas veces falló pedir o liberar el monitoreo: la UI lo avisa al operador. */
        val monitoringFailures: Int = 0,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var repository: HabitatRepository? = null
    private var snapshotsJob: Job? = null
    private val opening = Mutex()

    /**
     * Alertas ya vistas (por id): cada crítica se notifica una sola vez aunque lleguen estados repetidos o se
     * reconecte. El primer estado de cada conexión solo siembra el conjunto: lo histórico no se notifica.
     */
    private val seenAlertIds = mutableSetOf<String>()
    private var alertsSeeded = false

    /** Los enlaces perdidos o viejos mantienen el monitoreo; solo desconectar o una misión terminal lo libera. */
    val monitoringRequired: Boolean
        get() = _state.value.let { it.connected && it.remoteUrl.isNotEmpty() && it.snapshot?.state?.let(HabitatDomain::activeMission) != null }

    /**
     * Abre (o reemplaza) la conexión. Corre en el scope del proceso: si quien llama se cancela a mitad (ViewModel
     * destruido), la apertura termina igual y no deja un repositorio huérfano. [url] nula = modo demo.
     */
    suspend fun open(url: String?, operator: String, pairingCode: String?): OpenOutcome =
        scope.async { opening.withLock { openLocked(url, operator, pairingCode) } }.await()

    private suspend fun openLocked(url: String?, operator: String, pairingCode: String?): OpenOutcome {
        val repo = try {
            if (url == null) repositories.demo(operator)
            else repositories.remote(url, operator, pairingCode, settings.deviceId())
        } catch (error: IllegalArgumentException) {
            disconnect() // sin dejar la conexión anterior viva mientras la UI dice «desconectado»
            return OpenOutcome.CreateFailed(error)
        }
        repo.start().exceptionOrNull()?.let { error ->
            repo.close()
            disconnect()
            return OpenOutcome.StartFailed(error)
        }
        repository?.close()
        repository = repo
        snapshotsJob?.cancel()
        alertsSeeded = false // conexión nueva: su primer estado siembra, no notifica
        if (url != null) settings.saveServerUrl(url)
        _state.update { it.copy(connected = true, remoteUrl = url.orEmpty(), snapshot = null, clockOffsetMs = 0L) }
        // El primer estado se procesa acá mismo: quien llama ya lo encuentra en [state].
        val initial = repo.snapshots.value
        initial?.let(::onSnapshot)
        snapshotsJob = scope.launch {
            repo.snapshots.filterNotNull().collect { if (it !== initial) onSnapshot(it) }
        }
        return OpenOutcome.Opened
    }

    /** Cierra la conexión actual. Quien llama decide si corresponde (nunca con una inspección activa). */
    fun disconnect() {
        repository?.close()
        repository = null
        snapshotsJob?.cancel()
        snapshotsJob = null
        _state.update { State(monitoringFailures = it.monitoringFailures) }
        updateMonitoring()
    }

    /** Toda intención pasa por el repositorio; sin conexión devuelve un fallo en vez de descartarla. */
    suspend fun dispatch(action: DomainAction): Result<Unit> =
        repository?.dispatch(action) ?: Result.failure(IllegalStateException("Sin conexión"))

    private fun onSnapshot(snapshot: RepoSnapshot) {
        // Solo el estado en vivo avisa: lo guardado en el teléfono es historia.
        if (snapshot.source == DataSource.Live) notifyNewCriticals(snapshot.state.alerts) else alertsSeeded = false
        val offset = if (snapshot.source == DataSource.Live) snapshot.serverNowMs - clock() else 0L
        _state.update { it.copy(snapshot = snapshot, clockOffsetMs = offset) }
        updateMonitoring()
    }

    private fun notifyNewCriticals(alerts: List<AlertItem>) {
        val fresh = alerts.filter { seenAlertIds.add(it.id) }
        if (!alertsSeeded) {
            alertsSeeded = true
            return
        }
        fresh.filter { it.severity == AlertSeverity.Critical && it.active && !it.acknowledged }
            .forEach(notifier::notifyCritical)
    }

    private fun updateMonitoring() {
        runCatching { monitoring.setActive(monitoringRequired) }
            .onFailure { _state.update { it.copy(monitoringFailures = it.monitoringFailures + 1) } }
    }
}
