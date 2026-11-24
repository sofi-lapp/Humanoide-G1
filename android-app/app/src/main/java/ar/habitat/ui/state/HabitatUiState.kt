package ar.habitat.ui.state

import androidx.lifecycle.ViewModel
import ar.habitat.data.MockData
import ar.habitat.data.remote.RemoteApi
import ar.habitat.data.remote.Snapshot
import ar.habitat.domain.DomainAction
import ar.habitat.domain.HabitatDomain
import ar.habitat.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.WebSocket
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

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
) {
    val isRemote: Boolean
        get() = remoteUrl.isNotEmpty()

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

    val latencyLabel: String
        get() = when {
            !domain.link || freshness == TelemetryFreshness.Disconnected -> "Sin señal"
            freshness == TelemetryFreshness.Stale -> "Antigüedad de datos: ${telemetryAgeMs} ms"
            else -> "Latencia simulada: ${18 + ((nowMs / 500L) % 7L).toInt()} ms"
        }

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

    val totalObstacles: Int
        get() = latestMission?.rooms?.values?.sumOf { it.ids.distinct().size } ?: 0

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

class HabitatViewModel : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(HabitatUiState())
    val uiState: StateFlow<HabitatUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            while (isActive) {
                delay(500L)
                tick()
            }
        }
    }

    override fun onCleared() {
        closeRemote()
        scope.cancel()
        super.onCleared()
    }

    // ---- Conexión con el backend ----
    private var api: RemoteApi? = null
    private var socket: WebSocket? = null
    private var reconnectJob: Job? = null

    /** Diferencia entre el reloj del servidor y el del teléfono: la antigüedad del dato se mide con el reloj del servidor. */
    @Volatile
    private var clockOffsetMs: Long = 0L

    private fun serverNow(): Long = System.currentTimeMillis() + clockOffsetMs

    private fun tick() {
        if (_uiState.value.isRemote) {
            // Con backend, el estado lo decide el servidor. Aquí solo avanza el reloj: si dejan de llegar
            // instantáneas, la antigüedad crece y la interfaz pasa a «datos antiguos» y «desconectado».
            _uiState.update { it.copy(nowMs = serverNow()) }
            return
        }
        val now = System.currentTimeMillis()
        _uiState.update { current -> withDomain(current, HabitatDomain.transition(current.domain, DomainAction.Tick, now), now) }
    }

    private fun withDomain(current: HabitatUiState, nextDomain: DomainState, now: Long): HabitatUiState {
        val prevAlertCount = current.domain.alerts.size
        val newAlert = if (nextDomain.alerts.size > prevAlertCount) nextDomain.alerts.lastOrNull() else null
        val nextChecks = if (!nextDomain.checks && current.domain.checks) {
            List(MockData.prechecks.size) { false }
        } else {
            current.checkItems
        }
        return current.copy(
            domain = nextDomain,
            nowMs = now,
            popupAlert = newAlert ?: current.popupAlert,
            checkItems = nextChecks,
        )
    }

    private fun applySnapshot(snapshot: Snapshot) {
        clockOffsetMs = snapshot.serverNowMs - System.currentTimeMillis()
        _uiState.update { current ->
            // Si el servidor reinició o cambió de historial, la lista de alertas puede achicarse: no hay popup.
            withDomain(current, snapshot.state, snapshot.serverNowMs)
        }
    }

    fun dispatchDomain(action: DomainAction) {
        val remote = api
        if (_uiState.value.isRemote && remote != null) {
            scope.launch {
                val snapshot = withContext(Dispatchers.IO) { runCatching { remote.send(action) }.getOrNull() }
                if (snapshot != null) applySnapshot(snapshot)
            }
            return
        }
        val now = System.currentTimeMillis()
        _uiState.update { current -> withDomain(current, HabitatDomain.transition(current.domain, action, now), now) }
    }

    /** `serverUrl` vacío o nulo = modo demo, sin backend. */
    fun connect(serverUrl: String?) {
        if (serverUrl.isNullOrBlank()) {
            onConnect()
            return
        }
        val remote = RemoteApi(serverUrl)
        _uiState.update { it.copy(connecting = true, connectError = "") }
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { remote.fetchState() } }
            val snapshot = result.getOrNull()
            if (snapshot == null) {
                val reason = result.exceptionOrNull()?.message.orEmpty()
                _uiState.update {
                    it.copy(connecting = false, connectError = "No se pudo conectar con ${remote.baseUrl}. $reason".trim())
                }
                return@launch
            }
            api = remote
            applySnapshot(snapshot)
            _uiState.update {
                it.copy(
                    connecting = false,
                    connected = true,
                    screen = Screen.Properties,
                    remoteUrl = remote.baseUrl,
                    selectedPropertyId = snapshot.state.properties.firstOrNull()?.id.orEmpty(),
                )
            }
            openTelemetry(remote)
        }
    }

    private fun openTelemetry(remote: RemoteApi) {
        socket?.cancel()
        socket = remote.openTelemetry(
            onSnapshot = ::applySnapshot,
            onClosed = {
                // Reintenta mientras siga el modo remoto. Sin datos nuevos, la interfaz ya muestra la desconexión.
                reconnectJob?.cancel()
                reconnectJob = scope.launch {
                    delay(2000L)
                    if (api === remote && _uiState.value.isRemote) openTelemetry(remote)
                }
            },
        )
    }

    private fun closeRemote() {
        reconnectJob?.cancel()
        socket?.cancel()
        socket = null
        api = null
    }

    fun onConnect() {
        _uiState.update { it.copy(connected = true, screen = Screen.Properties) }
    }

    fun onDisconnectToScan() {
        val wasRemote = _uiState.value.isRemote
        closeRemote()
        _uiState.update {
            it.copy(
                connected = false,
                remoteUrl = "",
                connecting = false,
                // Al salir de un backend, vuelve el estado de demostración local.
                domain = if (wasRemote) MockData.createDemoState() else it.domain,
                checkItems = if (wasRemote) List(MockData.prechecks.size) { false } else it.checkItems,
            )
        }
    }

    fun navigate(screen: Screen) {
        _uiState.update { it.copy(screen = screen) }
    }

    fun selectPropertyForPlan(propertyId: String) {
        _uiState.update { it.copy(selectedPropertyId = propertyId, screen = Screen.Plan) }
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
            List(roomCount) { index -> MockData.roomOptions.getOrElse(index) { "Ambiente ${index + 1}" } }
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

        dispatchDomain(DomainAction.SaveProperty(property))
        _uiState.update {
            it.copy(
                selectedPropertyId = property.id,
                propertySheetMode = PropertySheetMode.Closed,
                editingProperty = null,
            )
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
        if (command == Command.C01) {
            _uiState.update { it.copy(missionViewId = "", screen = Screen.Mission) }
        }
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
    }

    fun selectViewedMission(missionId: String) {
        _uiState.update { it.copy(missionViewId = missionId) }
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
    }

    fun openMissionReport(missionId: String) {
        _uiState.update { it.copy(reportMissionId = missionId) }
    }

    fun closeMissionReport() {
        _uiState.update { it.copy(reportMissionId = null) }
    }
}
