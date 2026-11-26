package ar.habitat.ui.state

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ar.habitat.HabitatApplication
import ar.habitat.data.MockData
import ar.habitat.data.remote.DiscoveredRobot
import ar.habitat.data.remote.HabitatNetwork
import ar.habitat.data.remote.RobotDiscovery
import ar.habitat.data.repository.AlertNotifier
import ar.habitat.data.repository.DataSource
import ar.habitat.data.repository.HabitatRepository
import ar.habitat.data.repository.RepoSnapshot
import ar.habitat.data.repository.RepositoryFactory
import ar.habitat.data.repository.SettingsStore
import ar.habitat.domain.DomainAction
import ar.habitat.domain.HabitatDomain
import ar.habitat.model.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class PropertySheetMode {
    Closed,
    Create,
    Edit,
}

data class HabitatUiState(
    val connected: Boolean = false,
    val screen: Screen = Screen.Properties,
    val domain: DomainState = MockData.createDemoState(),
    val nowMs: Long = System.currentTimeMillis(),
    val selectedPropertyId: String = "",
    val propertySheetMode: PropertySheetMode = PropertySheetMode.Closed,
    val editingProperty: Property? = null,
    val pendingDialog: PendingDialog? = null,
    val dialogPresenceChecked: Boolean = false,
    val recoveryPresenceChecked: Boolean = false,
    val selectedAlertId: String? = null,
    val popupAlert: AlertItem? = null,
    val reportMissionId: String? = null,
    val missionViewId: String = "",
    val showSimulator: Boolean = false,
    val checkItems: List<Boolean> = List(MockData.prechecks.size) { false },
    /** URL del backend; vacía en modo demo (dominio local simulado en el teléfono). */
    val remoteUrl: String = "",
    val connecting: Boolean = false,
    val connectError: String = "",
    /** Live: estado en vivo. Cache: lo guardado en el teléfono, sin conexión (solo lectura). */
    val dataSource: DataSource = DataSource.Live,
    /** Orden o acción que no llegó; se muestra hasta que el operador la descarta. */
    val actionError: String? = null,
    /** Backends encontrados en la red local (mDNS) mientras se está en la pantalla de conexión. */
    val discoveredRobots: List<DiscoveredRobot> = emptyList(),
    /** Todavía buscando; pasado el tiempo de espera sin resultados, la pantalla lo dice y ofrece la dirección manual. */
    val discovering: Boolean = false,
    /** Si el backend acepta las acciones del «Simulador de pruebas»; si no, el panel no se muestra. */
    val testActionsEnabled: Boolean = true,
    /** Última URL de backend usada, recordada entre sesiones. */
    val savedServerUrl: String = "",
    /** Quién opera desde este teléfono: se pide al conectar, se recuerda y encabeza el panel. */
    val operatorName: String = "",
    /** Código de emparejamiento guardado (opcional). */
    val pairingCode: String = "",
    /** null mientras DataStore no respondió: así la explicación del permiso no aparece y desaparece al arrancar. */
    val notificationsPromptDone: Boolean? = null,
) {
    val isRemote: Boolean
        get() = remoteUrl.isNotEmpty()

    /** Ambientes que se pueden elegir: los del plano cargado si el backend los publica; si no, la lista genérica. */
    val roomOptions: List<String>
        get() = domain.availableRooms ?: MockData.roomOptions

    val selectedProperty: Property?
        get() = domain.properties.find { it.id == selectedPropertyId } ?: domain.properties.firstOrNull()

    val activeMission: Mission?
        get() = HabitatDomain.activeMission(domain)

    val viewedMission: Mission?
        get() = domain.missions.find { it.id == missionViewId }

    val latestMission: Mission?
        get() = activeMission ?: viewedMission ?: domain.missions.lastOrNull()

    val reportMission: Mission?
        get() = domain.missions.find { it.id == reportMissionId }

    val selectedAlert: AlertItem?
        get() = domain.alerts.find { it.id == selectedAlertId }

    val locked: Boolean
        get() = activeMission != null || domain.orders.any { it.status == OrderStatus.Pending }

    val freshness: TelemetryFreshness
        get() = HabitatDomain.freshness(domain, nowMs)

    val telemetryAgeMs: Long
        get() = (nowMs - domain.lastUpdateMs).coerceAtLeast(0L)

    /**
     * Antigüedad real del último dato (antes era una "latencia simulada" inventada). En segundos: en milisegundos
     * cambiaba en cada tick del reloj y obligaba a recomponer toda la pantalla dos veces por segundo.
     */
    val latencyLabel: String
        get() {
            val age = if (telemetryAgeMs < 1_000L) "menos de 1 s" else "${telemetryAgeMs / 1_000L} s"
            return when {
                dataSource == DataSource.Cache -> "Sin conexión · datos guardados"
                !domain.link || freshness == TelemetryFreshness.Disconnected -> "Sin señal"
                freshness == TelemetryFreshness.Stale -> "Antigüedad de datos: $age"
                isRemote -> "Último dato hace $age"
                else -> "Modo demo · sin red"
            }
        }

    /** Todo lo que la interfaz muestra y depende del reloj. Si no cambia, avanzar el reloj no publica un estado nuevo. */
    internal val clockView: List<Any>
        get() = listOf(freshness, latencyLabel, nextAction, telemetryAgeMs / 1_000L)

    val activeRoom: RoomResult?
        get() = activeMission?.let { m -> m.rooms[m.property.route.getOrNull(m.index)] }

    val lastOrder: DomainOrder?
        get() = domain.orders.lastOrNull { it.command != Command.C07 }

    val unacknowledgedCount: Int
        get() = domain.alerts.count { !it.acknowledged }

    val activeCausesCount: Int
        get() = domain.alerts.count { it.active }

    val progress: Int
        get() = latestMission?.let { HabitatDomain.computeReport(it).progress } ?: 0

    val shownIndex: Int
        get() {
            val latest = latestMission ?: return 0
            return if (
                activeMission == null &&
                latest.id == domain.missions.lastOrNull()?.id &&
                domain.location == "P"
            ) {
                latest.property.route.size
            } else {
                latest.index
            }
        }

    val roomObstacles: RoomObstacles
        get() = HabitatDomain.roomObstacles(latestMission)

    val mapStatus: MapStatus
        get() = when {
            domain.robot == RobotState.Fallen -> MapStatus.Error
            latestMission?.status == MissionStatus.Completed -> MapStatus.Complete
            domain.link && domain.movement -> MapStatus.Running
            latestMission != null -> MapStatus.Paused
            else -> MapStatus.Idle
        }

    val nextAction: NextAction
        get() = HabitatDomain.deriveNextAction(
            state = domain,
            latest = latestMission,
            fresh = freshness,
            telemetryAgeMs = telemetryAgeMs,
            lastOrder = lastOrder,
            activeRoom = activeRoom,
        )

    val completionRate: Int
        get() = if (domain.missions.isEmpty()) 0 else {
            ((domain.missions.count { it.status == MissionStatus.Completed }.toDouble() / domain.missions.size) * 100.0)
                .roundToInt()
        }
}

object HabitatFormatters {
    private val esAr = Locale("es", "AR")
    private val dateTimeFormat = SimpleDateFormat("dd/MM/yyyy, HH:mm:ss", esAr)
    private val timeFormat = SimpleDateFormat("HH:mm:ss", esAr)

    fun formatDateTime(ms: Long): String = synchronized(dateTimeFormat) {
        dateTimeFormat.format(Date(ms))
    }

    fun formatTime(ms: Long): String = synchronized(timeFormat) {
        timeFormat.format(Date(ms))
    }
}

class HabitatViewModel(
    private val saved: SavedStateHandle,
    private val repositories: RepositoryFactory,
    private val settings: SettingsStore,
    private val discovery: RobotDiscovery,
    private val notifier: AlertNotifier,
    /** Cada cuánto avanza el reloj de la interfaz; 0 lo apaga (los tests manejan el tiempo a mano). */
    private val uiClockMs: Long = 500L,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    // Lo mínimo para reconstruir la sesión si Android mata el proceso: modo, pantalla y selección.
    private val _uiState = MutableStateFlow(
        HabitatUiState(
            nowMs = clock(),
            screen = saved[KEY_SCREEN] ?: Screen.Properties,
            selectedPropertyId = saved[KEY_PROPERTY] ?: "",
            missionViewId = saved[KEY_MISSION_VIEW] ?: "",
        ),
    )
    val uiState: StateFlow<HabitatUiState> = _uiState.asStateFlow()

    private var repository: HabitatRepository? = null
    private var snapshotsJob: Job? = null
    private var discoveryJob: Job? = null

    /** Diferencia entre el reloj del servidor y el del teléfono: la antigüedad del dato se mide con el del servidor. */
    private var clockOffsetMs: Long = 0L

    /**
     * Alertas ya vistas (por id): cada crítica se notifica una sola vez aunque lleguen estados repetidos o se
     * reconecte. El primer estado de cada conexión solo siembra el conjunto: lo histórico no se notifica.
     */
    private val seenAlertIds = mutableSetOf<String>()
    private var alertsSeeded = false

    init {
        if (uiClockMs > 0) viewModelScope.launch {
            // Solo avanza el reloj de la interfaz: si dejan de llegar estados, la antigüedad crece sola. Se publica un
            // estado nuevo únicamente si cambia algo visible (frescura, etiqueta, "Qué hacer ahora").
            while (isActive) {
                delay(uiClockMs)
                val now = clock() + clockOffsetMs
                _uiState.update { current ->
                    val next = current.copy(nowMs = now)
                    if (next.clockView == current.clockView) current else next
                }
            }
        }
        viewModelScope.launch { settings.serverUrl.collect { url -> _uiState.update { it.copy(savedServerUrl = url) } } }
        viewModelScope.launch { settings.operatorName.collect { name -> _uiState.update { it.copy(operatorName = name) } } }
        viewModelScope.launch { settings.pairingCode.collect { code -> _uiState.update { it.copy(pairingCode = code) } } }
        viewModelScope.launch {
            settings.notificationsPromptDone.collect { done -> _uiState.update { it.copy(notificationsPromptDone = done) } }
        }
        when (val mode = saved.get<String>(KEY_MODE).orEmpty()) {
            "" -> startDiscovery()
            MODE_DEMO -> open(null, restoring = true)
            else -> open(mode, restoring = true)
        }
    }

    /** Busca robots en la red mientras se está en la pantalla de conexión; al conectar se deja de buscar. */
    private fun startDiscovery() {
        discoveryJob?.cancel()
        _uiState.update { it.copy(discovering = true, discoveredRobots = emptyList()) }
        discoveryJob = viewModelScope.launch {
            launch {
                delay(DISCOVERY_TIMEOUT_MS)
                _uiState.update { it.copy(discovering = false) }
            }
            discovery.discover().collect { robots ->
                _uiState.update { it.copy(discoveredRobots = robots, discovering = it.discovering && robots.isEmpty()) }
            }
        }
    }

    override fun onCleared() {
        repository?.close()
        super.onCleared()
    }

    private fun withDomain(current: HabitatUiState, nextDomain: DomainState, now: Long): HabitatUiState {
        val prevAlertCount = current.domain.alerts.size
        val newAlert = if (nextDomain.alerts.size > prevAlertCount) nextDomain.alerts.lastOrNull() else null
        // Las casillas son locales pero la verdad es `checks` del dominio: si el backend ya las tiene completas
        // (reconexión, proceso nuevo), se ven tildadas; si las reinició, se destildan. Antes podían verse vacías
        // con «Iniciar inspección» habilitado.
        val nextChecks = when {
            nextDomain.checks -> List(MockData.prechecks.size) { true }
            current.domain.checks -> List(MockData.prechecks.size) { false }
            else -> current.checkItems
        }
        return current.copy(
            domain = nextDomain,
            nowMs = now,
            popupAlert = newAlert ?: current.popupAlert,
            checkItems = nextChecks,
        )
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

    private fun applySnapshot(snapshot: RepoSnapshot) {
        // Solo el estado en vivo avisa: lo guardado en el teléfono es historia.
        if (snapshot.source == DataSource.Live) notifyNewCriticals(snapshot.state.alerts) else alertsSeeded = false
        clockOffsetMs = if (snapshot.source == DataSource.Live) snapshot.serverNowMs - clock() else 0L
        _uiState.update { current ->
            // Si el servidor reinició o cambió de historial, la lista de alertas puede achicarse: no hay popup.
            withDomain(current, snapshot.state, clock() + clockOffsetMs)
                .copy(
                    dataSource = snapshot.source,
                    testActionsEnabled = snapshot.testActions,
                    // Quién opera según el backend (la sesión es la fuente de verdad); si no informa, el nombre local.
                    operatorName = snapshot.operator ?: current.operatorName,
                )
        }
    }

    /** Toda intención pasa por el repositorio. Si no llega, el operador se entera: no se descarta en silencio. */
    fun dispatchDomain(action: DomainAction) {
        val repo = repository ?: return
        viewModelScope.launch {
            repo.dispatch(action).onFailure { error -> _uiState.update { it.copy(actionError = describeFailure(action, error)) } }
        }
    }

    fun dismissActionError() {
        _uiState.update { it.copy(actionError = null) }
    }

    /**
     * `serverUrl` vacío o nulo = modo demo, sin backend. Sin nombre no se conecta: el backend acepta órdenes de un
     * solo operador identificado, y el nombre es el que ven los demás si intentan tomar el robot.
     * Sin [operatorName]/[pairingCode] se usan los guardados (la pantalla siempre pasa lo que hay en sus campos).
     */
    fun connect(serverUrl: String?, operatorName: String? = null, pairingCode: String? = null) {
        viewModelScope.launch {
            // Lo guardado se lee de DataStore: recién creado el ViewModel, puede no haber llegado todavía al estado.
            val name = (operatorName ?: settings.operatorName.first()).trim()
            val code = (pairingCode ?: settings.pairingCode.first()).trim()
            if (name.isBlank()) {
                _uiState.update { it.copy(connectError = "Escribí tu nombre para operar el robot.") }
                return@launch
            }
            _uiState.update { it.copy(operatorName = name, pairingCode = code) }
            settings.saveOperatorName(name)
            settings.savePairingCode(code)
            open(serverUrl, restoring = false)
        }
    }

    private fun open(serverUrl: String?, restoring: Boolean) {
        val wantsRemote = !serverUrl.isNullOrBlank()
        val url = serverUrl?.let(HabitatNetwork::validUrl)
        if (wantsRemote && url == null) {
            saved[KEY_MODE] = ""
            _uiState.update {
                it.copy(
                    connecting = false,
                    connected = false,
                    connectError = "La dirección «${serverUrl.orEmpty().trim()}» no es válida. Ejemplo: http://10.0.2.2:8000",
                )
            }
            return
        }
        _uiState.update { it.copy(connecting = true, connectError = "") }
        viewModelScope.launch {
            // Al restaurar el proceso, el nombre todavía no llegó de DataStore: se espera el guardado.
            val name = _uiState.value.operatorName.ifBlank { settings.operatorName.first() }
            val code = _uiState.value.pairingCode.ifBlank { settings.pairingCode.first() }
            if (restoring) _uiState.update { it.copy(operatorName = name, pairingCode = code) }
            val repo = if (url == null) repositories.demo(name) else repositories.remote(url, name, code.ifBlank { null })
            val started = repo.start()
            started.exceptionOrNull()?.let { error ->
                repo.close()
                saved[KEY_MODE] = ""
                _uiState.update {
                    it.copy(connecting = false, connected = false, connectError = "No se pudo conectar con $url. ${error.message.orEmpty()}".trim())
                }
                return@launch
            }
            repository?.close()
            repository = repo
            discoveryJob?.cancel()
            saved[KEY_MODE] = url ?: MODE_DEMO
            if (url != null) settings.saveServerUrl(url)
            snapshotsJob?.cancel()
            alertsSeeded = false // conexión nueva: su primer estado siembra, no notifica
            snapshotsJob = launch { repo.snapshots.filterNotNull().collect(::applySnapshot) }
            _uiState.update { state ->
                state.copy(
                    connecting = false,
                    connected = true,
                    remoteUrl = url.orEmpty(),
                    screen = if (restoring) state.screen else Screen.Properties,
                    selectedPropertyId = state.selectedPropertyId.ifBlank {
                        repo.snapshots.value?.state?.properties?.firstOrNull()?.id.orEmpty()
                    },
                )
            }
            persistNavigation()
        }
    }

    fun onDisconnectToScan() {
        repository?.close()
        repository = null
        snapshotsJob?.cancel()
        saved[KEY_MODE] = ""
        _uiState.update {
            it.copy(
                connected = false,
                remoteUrl = "",
                connecting = false,
                dataSource = DataSource.Live,
                checkItems = List(MockData.prechecks.size) { false },
            )
        }
        startDiscovery()
    }

    /** El operador ya vio la explicación del permiso (lo concedió, lo negó o eligió «Ahora no»). */
    fun markNotificationsPromptDone() {
        viewModelScope.launch { settings.saveNotificationsPromptDone() }
    }

    fun navigate(screen: Screen) {
        _uiState.update { it.copy(screen = screen) }
        persistNavigation()
    }

    fun selectPropertyForPlan(propertyId: String) {
        _uiState.update { it.copy(selectedPropertyId = propertyId, screen = Screen.Plan) }
        persistNavigation()
    }

    private fun persistNavigation() {
        val state = _uiState.value
        saved[KEY_SCREEN] = state.screen
        saved[KEY_PROPERTY] = state.selectedPropertyId
        saved[KEY_MISSION_VIEW] = state.missionViewId
    }

    fun openCreatePropertySheet() {
        _uiState.update {
            it.copy(propertySheetMode = PropertySheetMode.Create, editingProperty = null)
        }
    }

    fun openEditPropertySheet(property: Property) {
        _uiState.update {
            it.copy(propertySheetMode = PropertySheetMode.Edit, editingProperty = property)
        }
    }

    fun closePropertySheet() {
        _uiState.update {
            it.copy(propertySheetMode = PropertySheetMode.Closed, editingProperty = null)
        }
    }

    fun savePropertyFromSheet(
        existing: Property?,
        name: String,
        address: String,
        roomsText: String,
        roomCount: Int,
    ): String {
        val names = if (existing != null) {
            roomsText.lines().map { it.trim() }
        } else {
            val options = _uiState.value.roomOptions
            List(roomCount.coerceAtMost(options.size)) { index -> options[index] }
        }
        val sameRooms = existing != null && names == existing.rooms
        val property = Property(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = name.trim(),
            address = address.trim().ifBlank { "Dirección sin especificar" },
            rooms = names,
            route = if (sameRooms && existing != null) existing.route else names,
        )
        val validationError = HabitatDomain.validateProperty(property)
        if (validationError.isNotBlank()) return validationError

        val repo = repository ?: return ""
        viewModelScope.launch {
            // El formulario se cierra solo si el guardado llegó; si no, queda abierto con el aviso.
            repo.dispatch(DomainAction.SaveProperty(property))
                .onSuccess {
                    _uiState.update {
                        it.copy(selectedPropertyId = property.id, propertySheetMode = PropertySheetMode.Closed, editingProperty = null)
                    }
                    persistNavigation()
                }
                .onFailure { error -> _uiState.update { it.copy(actionError = describeFailure(DomainAction.SaveProperty(property), error)) } }
        }
        return ""
    }

    fun selectScenario(scenario: Scenario) {
        dispatchDomain(DomainAction.SetScenario(scenario))
    }

    fun swapRoutePoint(index: Int, room: String) {
        val current = _uiState.value
        val selected = current.selectedProperty ?: return
        if (current.locked) return
        val route = selected.route.toMutableList()
        val otherIndex = route.indexOf(room)
        if (otherIndex < 0 || index !in route.indices) return
        val temp = route[index]
        route[index] = route[otherIndex]
        route[otherIndex] = temp
        dispatchDomain(DomainAction.SaveProperty(selected.copy(route = route)))
    }

    fun togglePrecheck(index: Int) {
        val current = _uiState.value
        if (current.locked || index !in current.checkItems.indices) return
        val next = current.checkItems.mapIndexed { i, checked -> if (i == index) !checked else checked }
        _uiState.update { it.copy(checkItems = next) }
        dispatchDomain(DomainAction.SetChecks(next.all { it }))
    }

    fun requestCommand(command: Command, args: CommandArgs = CommandArgs()) {
        val current = _uiState.value
        val isCriticalAck = command == Command.C07 &&
            current.domain.alerts.find { it.id == args.alertId }?.severity == AlertSeverity.Critical
        if (command in setOf(Command.C01, Command.C04, Command.C05, Command.C06) || isCriticalAck) {
            _uiState.update {
                it.copy(
                    dialogPresenceChecked = false,
                    pendingDialog = PendingDialog(command, args),
                )
            }
            return
        }
        dispatchDomain(DomainAction.SendCommand(command, args))
    }

    fun setDialogPresence(checked: Boolean) {
        _uiState.update { it.copy(dialogPresenceChecked = checked) }
    }

    fun dismissDialog() {
        _uiState.update { it.copy(pendingDialog = null, dialogPresenceChecked = false) }
    }

    fun confirmDialog() {
        val current = _uiState.value
        val dialog = current.pendingDialog ?: return
        val args = dialog.args.copy(confirmed = true, presence = current.dialogPresenceChecked)
        dispatchDomain(DomainAction.SendCommand(dialog.command, args))
        _uiState.update { state ->
            state.copy(
                pendingDialog = null,
                selectedAlertId = if (dialog.command == Command.C07) null else state.selectedAlertId,
                dialogPresenceChecked = false,
                missionViewId = if (dialog.command == Command.C01) "" else state.missionViewId,
                screen = if (dialog.command == Command.C01) Screen.Mission else state.screen,
            )
        }
        persistNavigation()
    }

    fun selectViewedMission(missionId: String) {
        _uiState.update { it.copy(missionViewId = missionId) }
        persistNavigation()
    }

    fun toggleSimulator() {
        _uiState.update { it.copy(showSimulator = !it.showSimulator) }
    }

    fun setRecoveryPresence(checked: Boolean) {
        _uiState.update { it.copy(recoveryPresenceChecked = checked) }
    }

    fun recoverRobot() {
        val presence = _uiState.value.recoveryPresenceChecked
        dispatchDomain(DomainAction.Recover(presence))
        _uiState.update { it.copy(recoveryPresenceChecked = false) }
    }

    fun openAlertDetail(alertId: String) {
        _uiState.update { it.copy(selectedAlertId = alertId) }
    }

    fun closeAlertDetail() {
        _uiState.update { it.copy(selectedAlertId = null) }
    }

    fun dismissPopupAlert() {
        _uiState.update { it.copy(popupAlert = null) }
    }

    fun viewPopupAlert() {
        _uiState.update { state ->
            val alert = state.popupAlert
            state.copy(
                selectedAlertId = alert?.id,
                popupAlert = null,
                screen = Screen.Alerts,
            )
        }
        persistNavigation()
    }

    fun openMissionReport(missionId: String) {
        _uiState.update { it.copy(reportMissionId = missionId) }
    }

    fun closeMissionReport() {
        _uiState.update { it.copy(reportMissionId = null) }
    }

    companion object {
        private const val KEY_MODE = "mode"
        private const val KEY_SCREEN = "screen"
        private const val KEY_PROPERTY = "selected_property"
        private const val KEY_MISSION_VIEW = "mission_view"
        private const val MODE_DEMO = "demo"
        const val DISCOVERY_TIMEOUT_MS = 6_000L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as HabitatApplication).container
                HabitatViewModel(createSavedStateHandle(), container, container.settings, container.discovery, container.alertNotifier)
            }
        }

        internal fun describeFailure(action: DomainAction, error: Throwable): String {
            val what = when (action) {
                is DomainAction.SendCommand -> "«${action.command.label}»"
                is DomainAction.SaveProperty -> "la propiedad «${action.property.name}»"
                else -> "la acción"
            }
            val reason = (error.message?.takeIf { it.isNotBlank() } ?: error::class.java.simpleName).trimEnd('.')
            val stopWarning = if (action is DomainAction.SendCommand && action.command == Command.C06) {
                " El robot puede NO haberse detenido: acudí al lugar y usá medios físicos."
            } else {
                ""
            }
            return "No se pudo enviar $what: $reason.$stopWarning"
        }
    }
}
