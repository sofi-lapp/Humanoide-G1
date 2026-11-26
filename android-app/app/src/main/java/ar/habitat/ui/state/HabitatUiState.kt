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
import ar.habitat.data.repository.DataSource
import ar.habitat.data.repository.InspectionConnection
import ar.habitat.data.repository.OpenOutcome
import ar.habitat.data.repository.RepoSnapshot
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Destino del botón principal de Conectar; tocar un robot descubierto sigue siendo una elección explícita. */
internal fun connectionEndpoint(manualUrl: String, manualEdited: Boolean, discoveredUrl: String?): String =
    if (manualEdited) manualUrl else discoveredUrl ?: manualUrl

/**
 * Qué robot queda elegido tras una nueva lista: se conserva la elección mientras el robot siga anunciándose;
 * si desapareció (o no había) y hay exactamente uno, se preselecciona; con varios hay que elegir a mano.
 */
internal fun reconcileSelection(current: String?, robots: List<DiscoveredRobot>): String? =
    robots.firstOrNull { it.url == current }?.url ?: robots.singleOrNull()?.url

/** Pantalla de conexión en dos pasos: primero quién opera, después qué robot. */
enum class ConnectStep { Operator, Robot }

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
    /** Casilla «estoy en el lugar y el paso quedó libre» de «Ya despejé el paso». */
    val clearPathPresenceChecked: Boolean = false,
    /** Se pidió desconectarse y falta que el operador lo confirme. */
    val disconnectConfirmPending: Boolean = false,
    val selectedAlertId: String? = null,
    val popupAlert: AlertItem? = null,
    val reportMissionId: String? = null,
    val missionViewId: String = "",
    val showSimulator: Boolean = false,
    val checkItems: List<Boolean> = List(MockData.prechecks.size) { false },
    val propertyChecksResetPending: Boolean = false,
    /** URL del backend; vacía en modo demo (dominio local simulado en el teléfono). */
    val remoteUrl: String = "",
    val connecting: Boolean = false,
    val connectError: String = "",
    val connectStep: ConnectStep = ConnectStep.Operator,
    /** Live: estado en vivo. Cache: lo guardado en el teléfono, sin conexión (solo lectura). */
    val dataSource: DataSource = DataSource.Live,
    /** Orden o acción que no llegó; se muestra hasta que el operador la descarta. */
    val actionError: String? = null,
    /** Backends encontrados en la red local (mDNS) mientras se está en la pantalla de conexión. */
    val discoveredRobots: List<DiscoveredRobot> = emptyList(),
    /** Todavía buscando; pasado el tiempo de espera sin resultados, la pantalla lo dice y ofrece la dirección manual. */
    val discovering: Boolean = false,
    /** URL del robot elegido en la lista (paso 2); null si todavía no se eligió ninguno. */
    val selectedRobotUrl: String? = null,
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
        get() = domain.availableRooms ?: HabitatDomain.supportedRooms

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

    /**
     * Con el enlace VIVO, desconectarse dejaría la inspección sin supervisión: solo sin inspección activa.
     * Con el enlace perdido (sin conexión) ya no hay nada que supervisar desde acá, así que se puede salir: el
     * watchdog del backend detiene al robot al faltar el operador.
     */
    val canDisconnect: Boolean
        get() = activeMission == null || needsReconnect

    /** La detención se ofrece mientras algo puede moverse; con el robot caído o tras abortar no hay nada que frenar. */
    val showStopBar: Boolean
        get() = domain.robot != RobotState.Fallen && (activeMission != null || domain.movement)

    val showClearPath: Boolean
        get() = HabitatDomain.clearPathReason(domain, presence = true).isEmpty()

    val canClearPath: Boolean
        get() = showClearPath && domain.link && freshness == TelemetryFreshness.Recent && dataSource != DataSource.Cache

    val needsReconnect: Boolean
        get() = isRemote && (dataSource == DataSource.Cache || freshness == TelemetryFreshness.Disconnected)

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

    /** Versión corta de [latencyLabel] para espacios chicos (tarjeta de la pantalla Propiedades). */
    val compactLinkLabel: String
        get() {
            val seconds = telemetryAgeMs / 1_000L
            return when {
                dataSource == DataSource.Cache -> "Sin conexión"
                !domain.link || freshness == TelemetryFreshness.Disconnected -> "Sin señal"
                freshness == TelemetryFreshness.Stale -> "Hace $seconds s"
                isRemote -> if (seconds < 3L) "En vivo" else "Hace $seconds s"
                else -> "Modo demo"
            }
        }

    /** Todo lo que la interfaz muestra y depende del reloj. Si no cambia, avanzar el reloj no publica un estado nuevo. */
    internal val clockView: List<Any>
        get() = listOf(freshness, latencyLabel, compactLinkLabel, nextAction, telemetryAgeMs / 1_000L)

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
            // Abortada (caída, detención) en un ambiente del recorrido: ahí se quedó, no en el siguiente pendiente.
            val abortedAt = if (
                activeMission == null &&
                latest.status == MissionStatus.Aborted &&
                latest.id == domain.missions.lastOrNull()?.id
            ) latest.property.route.indexOf(domain.location).takeIf { it >= 0 } else null
            if (abortedAt != null) return abortedAt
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

/** Solo tipos y códigos conocidos: nunca muestra mensajes, URLs ni cuerpos arbitrarios del servidor. */
internal fun presentationFailure(error: Throwable): String {
    val causes = generateSequence(error) { it.cause }.take(8).toList()
    val http = causes.filterIsInstance<retrofit2.HttpException>().firstOrNull()
    return when {
        http != null -> when (http.code()) {
            401 -> "La sesión venció o no está autorizada. Reconectá y revisá el código de emparejamiento."
            403 -> "El servidor no permite esta acción. Revisá los permisos y el código de emparejamiento."
            409 -> "El estado o la sesión cambió. Revisá quién opera el robot y actualizá los datos antes de intentar otra vez."
            400, 422 -> "El servidor no aceptó los datos. Revisá los campos y las condiciones de la acción."
            404 -> "No se encontró el recurso. Revisá la dirección del servidor y actualizá los datos."
            in 500..599 -> "El servidor no pudo completar la solicitud. Revisá su estado antes de volver a intentar."
            else -> "El servidor rechazó la solicitud. Revisá el estado antes de volver a intentar."
        }
        causes.any { it is com.squareup.moshi.JsonDataException || it is com.squareup.moshi.JsonEncodingException } ->
            "La respuesta del servidor no es válida. Revisá que el backend sea compatible."
        causes.any { it is java.net.SocketTimeoutException } ->
            "Se agotó el tiempo de espera. Revisá la conexión y el estado del robot antes de volver a intentar."
        causes.any { it is java.io.IOException } ->
            "No hay conexión con el servidor. Revisá la red y que el backend esté encendido."
        causes.any { it is IllegalArgumentException } ->
            "Los datos no son válidos. Revisá la dirección y los campos ingresados."
        else -> "No se pudo completar la solicitud. Revisá el estado antes de volver a intentar."
    }
}

enum class PropertyHero { Ready, Active, Offline, Fallen, Unavailable }

internal fun propertyHero(robot: RobotState, freshness: TelemetryFreshness, locked: Boolean): PropertyHero = when {
    robot == RobotState.Fallen -> PropertyHero.Fallen
    freshness != TelemetryFreshness.Recent -> PropertyHero.Offline
    locked -> PropertyHero.Active
    robot != RobotState.Ready -> PropertyHero.Unavailable
    else -> PropertyHero.Ready
}

/**
 * Texto de dominio/etiqueta para mostrar: nada visible empieza en minúscula. Solo cambia la presentación;
 * los identificadores y los textos del dominio (paridad con el backend) quedan intactos.
 */
fun String.ui(): String = replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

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
    /** La conexión vive en el proceso: este ViewModel solo la observa y le da órdenes, nunca la cierra. */
    private val connection: InspectionConnection,
    private val settings: SettingsStore,
    private val discovery: RobotDiscovery,
    /** Cada cuánto avanza el reloj de la interfaz; 0 lo apaga (los tests manejan el tiempo a mano). */
    private val uiClockMs: Long = 500L,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    // Estado de UI que sobrevive a recrear la Activity o al proceso muerto con la app viva: pantalla y selección.
    // La conexión no se restaura sola tras morir el proceso: arranca desconectada y no reanuda movimiento.
    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<HabitatUiState> = _uiState.asStateFlow()

    private var discoveryJob: Job? = null
    private var draftPropertyId: String? = null

    /** Diferencia entre el reloj del servidor y el del teléfono: la antigüedad del dato se mide con el del servidor. */
    private var clockOffsetMs: Long = 0L

    /** Último aviso de monitoreo ya mostrado: así un ViewModel nuevo no repite fallos viejos. */
    private var seenMonitoringFailures = connection.state.value.monitoringFailures
    private var lastSnapshot: RepoSnapshot? = null
    private var alertQueue = AlertDialogQueue(saved.get<ArrayList<String>>(KEY_PENDING_ALERTS).orEmpty())
    private var alertCooldown: Job? = null
    private data class ModalRequest(val dialog: PendingDialog? = null)
    private val modalRequests = ArrayDeque<ModalRequest>()

    /** Confirmations are explicit intents, never execution; none are persisted or automatically confirmed. */
    private fun advanceModals() {
        val state = _uiState.value
        if (state.popupAlert != null || state.pendingDialog != null || state.disconnectConfirmPending) return
        if (modalRequests.isNotEmpty()) {
            val request = modalRequests.removeFirst()
            if (request.dialog == null && !state.canDisconnect) {
                advanceModals()
                return
            }
            _uiState.update { it.copy(pendingDialog = request.dialog,
                disconnectConfirmPending = request.dialog == null, dialogPresenceChecked = false) }
        } else if (alertCooldown == null && state.connected) {
            val next = alertQueue.next(state.domain.alerts)
            _uiState.update { it.copy(popupAlert = next) }
        }
        persistAlertQueue()
    }

    private fun persistAlertQueue() {
        saved[KEY_PENDING_ALERTS] = ArrayList(alertQueue.pendingIds)
    }

    private fun releasePopup() {
        if (_uiState.value.popupAlert == null) return
        _uiState.update { it.copy(popupAlert = null) }
        alertCooldown?.cancel()
        alertCooldown = viewModelScope.launch {
            delay(2_000L)
            alertCooldown = null
            advanceModals()
        }
        advanceModals()
    }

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
        viewModelScope.launch { connection.state.collect(::onConnectionState) }
        // Con la conexión ya abierta (Activity o ViewModel recreados) no se busca ni se reabre nada.
        if (!connection.state.value.connected) startDiscovery()
    }

    private fun initialState(): HabitatUiState {
        val live = connection.state.value
        val base = HabitatUiState(
            nowMs = clock() + live.clockOffsetMs,
            screen = saved[KEY_SCREEN] ?: Screen.Properties,
            selectedPropertyId = saved[KEY_PROPERTY] ?: "",
            propertyChecksResetPending = saved[KEY_CHECKS_RESET] ?: false,
            connectStep = saved[KEY_CONNECT_STEP] ?: ConnectStep.Operator,
            selectedRobotUrl = saved[KEY_SELECTED_ROBOT],
            missionViewId = saved[KEY_MISSION_VIEW] ?: "",
            connected = live.connected,
            remoteUrl = live.remoteUrl,
        )
        val snapshot = live.snapshot ?: return base
        // Se parte del estado actual de la conexión para que no parezca que llegaron alertas nuevas.
        return base.copy(
            domain = snapshot.state, dataSource = snapshot.source, testActionsEnabled = snapshot.testActions,
            operatorName = snapshot.operator.orEmpty(),
        )
    }

    private fun onConnectionState(live: InspectionConnection.State) {
        live.snapshot?.takeIf { it !== lastSnapshot }?.let { snapshot ->
            alertQueue.reconcile(snapshot.state.alerts, baseline = lastSnapshot == null)
            lastSnapshot = snapshot
            applySnapshot(snapshot, live.clockOffsetMs)
            persistAlertQueue()
            advanceModals()
        }
        if (live.monitoringFailures != seenMonitoringFailures) {
            seenMonitoringFailures = live.monitoringFailures
            _uiState.update { state -> state.copy(actionError =
                "No se pudo mantener el monitoreo en segundo plano. Mantené la app visible y detené la inspección de forma segura.") }
        }
    }

    /** Repite la búsqueda desde la pantalla de conexión («Buscar de nuevo»). */
    fun searchAgain() = startDiscovery()

    /** Busca robots en la red mientras se está en la pantalla de conexión; al conectar se deja de buscar. */
    private fun startDiscovery() {
        discoveryJob?.cancel()
        saved[KEY_SELECTED_ROBOT] = null
        _uiState.update { it.copy(discovering = true, discoveredRobots = emptyList(), selectedRobotUrl = null) }
        discoveryJob = viewModelScope.launch {
            launch {
                delay(DISCOVERY_TIMEOUT_MS)
                _uiState.update { it.copy(discovering = false) }
            }
            discovery.discover().collect { robots ->
                _uiState.update {
                    val selected = reconcileSelection(it.selectedRobotUrl, robots)
                    saved[KEY_SELECTED_ROBOT] = selected
                    it.copy(discoveredRobots = robots, discovering = it.discovering && robots.isEmpty(), selectedRobotUrl = selected)
                }
            }
        }
    }

    private fun withDomain(current: HabitatUiState, nextDomain: DomainState, now: Long): HabitatUiState {
        val selectedId = HabitatDomain.activeMission(nextDomain)?.property?.id
            ?: nextDomain.properties.find { it.id == current.selectedPropertyId }?.id
            ?: nextDomain.properties.firstOrNull()?.id
        val bound = nextDomain.checksPropertyId == selectedId && selectedId != null
        val resetPending = current.propertyChecksResetPending && !(bound && !nextDomain.checks)
        val nextChecks = when {
            resetPending || !bound || HabitatDomain.activeMission(nextDomain) != null -> List(MockData.prechecks.size) { false }
            nextDomain.checks -> List(MockData.prechecks.size) { true }
            current.domain.checks && current.checkItems.all { it } -> List(MockData.prechecks.size) { false }
            else -> current.checkItems
        }
        return current.copy(
            domain = nextDomain,
            selectedPropertyId = selectedId.orEmpty(),
            nowMs = now,
            checkItems = nextChecks,
            propertyChecksResetPending = resetPending,
            // No heredar la comprobación al terminar la inspección o desaparecer el bloqueo/la demora.
            clearPathPresenceChecked = current.clearPathPresenceChecked &&
                current.activeMission?.id == HabitatDomain.activeMission(nextDomain)?.id &&
                HabitatDomain.clearPathReason(nextDomain, presence = true).isEmpty(),
        )
    }

    private fun applySnapshot(snapshot: RepoSnapshot, offsetMs: Long) {
        clockOffsetMs = offsetMs
        _uiState.update { current ->
            // Si el servidor reinició o cambió de historial, la lista de alertas puede achicarse: no hay popup.
            withDomain(current, snapshot.state, clock() + clockOffsetMs)
                .copy(
                    dataSource = snapshot.source,
                    checkItems = if (snapshot.source == DataSource.Cache) List(MockData.prechecks.size) { false }
                        else withDomain(current, snapshot.state, clock() + clockOffsetMs).checkItems,
                    testActionsEnabled = snapshot.testActions,
                    // Quién opera según el backend (la sesión es la fuente de verdad); si no informa, el nombre local.
                    operatorName = snapshot.operator ?: current.operatorName,
                )
        }
        val current = _uiState.value
        saved[KEY_CHECKS_RESET] = current.propertyChecksResetPending
        if (snapshot.source == DataSource.Live && !current.locked &&
            (current.propertyChecksResetPending ||
                (current.domain.checks && current.domain.checksPropertyId != current.selectedProperty?.id))) {
            dispatchDomain(DomainAction.SetChecks(false, current.selectedProperty?.id))
        }
    }

    /** Toda intención pasa por el repositorio. Si no llega, el operador se entera: no se descarta en silencio. */
    fun dispatchDomain(action: DomainAction) {
        if (!connection.state.value.connected) return
        viewModelScope.launch {
            connection.dispatch(action).onFailure { error -> _uiState.update { it.copy(actionError = describeFailure(action, error)) } }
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
                setConnectStep(ConnectStep.Operator)
                _uiState.update { it.copy(connectError = "Escribí tu nombre para operar el robot.") }
                return@launch
            }
            _uiState.update { it.copy(operatorName = name, pairingCode = code) }
            settings.saveOperatorName(name)
            settings.savePairingCode(code)
            open(serverUrl, restoring = false)
        }
    }

    /** Elige un robot de la lista; si no está entre los descubiertos se ignora. */
    fun selectRobot(url: String) {
        if (_uiState.value.discoveredRobots.none { it.url == url }) return
        saved[KEY_SELECTED_ROBOT] = url
        _uiState.update { it.copy(selectedRobotUrl = url) }
    }

    /** «Conectar con <robot>»: usa el robot elegido; sin elección no hace nada. */
    fun connectSelected(operatorName: String? = null, pairingCode: String? = null) {
        val url = _uiState.value.selectedRobotUrl ?: return
        connect(url, operatorName, pairingCode)
    }

    /** Paso 1 → 2: solo con un nombre escrito (el botón «Continuar» está deshabilitado en blanco). */
    fun continueToRobotStep(operatorName: String) {
        if (operatorName.isBlank()) return
        setConnectStep(ConnectStep.Robot)
    }

    /** «Cambiar» (o atrás del sistema) en el paso del robot. */
    fun backToOperatorStep() = setConnectStep(ConnectStep.Operator)

    private fun setConnectStep(step: ConnectStep) {
        saved[KEY_CONNECT_STEP] = step
        _uiState.update { it.copy(connectStep = step) }
    }

    private fun open(serverUrl: String?, restoring: Boolean) {
        val wantsRemote = !serverUrl.isNullOrBlank()
        val url = serverUrl?.let(HabitatNetwork::validUrl)
        if (wantsRemote && url == null) {
            _uiState.update {
                it.copy(
                    connecting = false,
                    connected = false,
                    connectError = "La dirección no es válida. Usá http:// o https:// y la dirección del servidor, por ejemplo http://10.0.2.2:8000.",
                )
            }
            return
        }
        _uiState.update { it.copy(connecting = true, connectError = "") }
        viewModelScope.launch {
            val name = _uiState.value.operatorName.ifBlank { settings.operatorName.first() }
            val code = _uiState.value.pairingCode.ifBlank { settings.pairingCode.first() }
            if (restoring) _uiState.update { it.copy(operatorName = name, pairingCode = code) }
            when (val outcome = connection.open(url, name, code.ifBlank { null })) {
                is OpenOutcome.CreateFailed -> _uiState.update {
                    it.copy(connecting = false, connected = false, connectError = presentationFailure(outcome.error))
                }
                is OpenOutcome.StartFailed -> _uiState.update {
                    it.copy(connecting = false, connected = false, connectError = "No se pudo conectar. ${presentationFailure(outcome.error)}")
                }
                OpenOutcome.Opened -> {
                    discoveryJob?.cancel()
                    _uiState.update { state ->
                        state.copy(
                            connecting = false,
                            connected = true,
                            remoteUrl = url.orEmpty(),
                            screen = if (restoring) state.screen else Screen.Properties,
                            selectedPropertyId = state.selectedPropertyId.ifBlank {
                                connection.state.value.snapshot?.state?.properties?.firstOrNull()?.id.orEmpty()
                            },
                        )
                    }
                    persistNavigation()
                    advanceModals()
                }
            }
        }
    }

    /** «Desconectar y buscar otro robot»: no se ofrece con una inspección activa y enlace vivo; siempre se confirma. */
    fun requestDisconnect() {
        if (!_uiState.value.canDisconnect) return
        modalRequests.addLast(ModalRequest())
        advanceModals()
    }

    fun dismissDisconnect() {
        if (!_uiState.value.disconnectConfirmPending) return
        _uiState.update { it.copy(disconnectConfirmPending = false) }
        advanceModals()
    }

    fun confirmDisconnect() {
        val current = _uiState.value
        if (!current.disconnectConfirmPending) return
        _uiState.update { it.copy(disconnectConfirmPending = false) }
        if (current.canDisconnect) onDisconnectToScan() else advanceModals()
    }

    /** Reabre el mismo servidor y dispositivo, sin cambiar de pestaña ni enviar C03. */
    fun reconnect() {
        val current = _uiState.value
        if (!current.needsReconnect || current.connecting) return
        open(current.remoteUrl, restoring = true)
    }

    /** Incluso un callback viejo debe respetar la inspección que pudo comenzar entretanto. */
    fun onDisconnectToScan() {
        if (!_uiState.value.canDisconnect) return
        alertCooldown?.cancel()
        alertCooldown = null
        modalRequests.clear()
        alertQueue = AlertDialogQueue()
        persistAlertQueue()
        connection.disconnect()
        lastSnapshot = null
        setConnectStep(ConnectStep.Operator)
        _uiState.update {
            it.copy(
                connected = false,
                popupAlert = null,
                pendingDialog = null,
                disconnectConfirmPending = false,
                dialogPresenceChecked = false,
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
        val current = _uiState.value
        if (current.domain.properties.none { it.id == propertyId }) return
        if (current.locked && current.selectedProperty?.id != propertyId) return
        if (current.selectedProperty?.id != propertyId) {
            _uiState.update { it.copy(
                selectedPropertyId = propertyId, screen = Screen.Plan,
                checkItems = List(MockData.prechecks.size) { false },
                domain = it.domain.copy(checks = false, checksPropertyId = null),
                propertyChecksResetPending = true,
            ) }
            dispatchDomain(DomainAction.SetChecks(false, propertyId))
        } else {
            _uiState.update { it.copy(selectedPropertyId = propertyId, screen = Screen.Plan) }
        }
        persistNavigation()
    }

    private fun persistNavigation() {
        val state = _uiState.value
        saved[KEY_SCREEN] = state.screen
        saved[KEY_PROPERTY] = state.selectedPropertyId
        saved[KEY_CHECKS_RESET] = state.propertyChecksResetPending
        saved[KEY_MISSION_VIEW] = state.missionViewId
    }

    fun openCreatePropertySheet() {
        if (_uiState.value.locked) return
        draftPropertyId = UUID.randomUUID().toString()
        _uiState.update {
            it.copy(propertySheetMode = PropertySheetMode.Create, editingProperty = null)
        }
    }

    fun openEditPropertySheet(property: Property) {
        if (_uiState.value.locked) return
        _uiState.update {
            it.copy(propertySheetMode = PropertySheetMode.Edit, editingProperty = property)
        }
    }

    fun closePropertySheet() {
        draftPropertyId = null
        _uiState.update {
            it.copy(propertySheetMode = PropertySheetMode.Closed, editingProperty = null)
        }
    }

    suspend fun savePropertyFromSheet(
        existing: Property?,
        name: String,
        address: String,
        roomsText: String,
        roomCount: Int,
    ): String {
        val current = _uiState.value
        if (current.locked) return "No se pueden editar propiedades durante una inspección o con una orden pendiente."
        if (current.dataSource == DataSource.Cache) return "Sin conexión: no se pudo guardar la propiedad."
        val names = if (existing != null || roomsText.isNotBlank() || roomCount == 0) {
            roomsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            val options = current.roomOptions
            if (roomCount !in 1..minOf(10, options.size)) return "Elegí entre 1 y 10 ambientes disponibles en el plano."
            List(roomCount) { index -> options[index] }
        }
        val sameRooms = existing != null && names == existing.rooms
        val property = Property(
            id = existing?.id ?: (draftPropertyId ?: UUID.randomUUID().toString().also { draftPropertyId = it }),
            name = name.trim(),
            address = address.trim(),
            rooms = names,
            route = if (sameRooms && existing != null) existing.route else names,
        )
        val validationError = HabitatDomain.propertySaveReason(current.domain, property)
        if (validationError.isNotBlank()) return validationError

        if (!connection.state.value.connected) return "Sin conexión: no se pudo guardar la propiedad."
        val action = DomainAction.SaveProperty(property)
        val result = connection.dispatch(action)
        result.exceptionOrNull()?.let { return describeFailure(action, it) }
        _uiState.update {
            it.copy(selectedPropertyId = property.id, editingProperty = property,
                propertySheetMode = PropertySheetMode.Edit,
                checkItems = List(MockData.prechecks.size) { false },
                domain = it.domain.copy(checks = false, checksPropertyId = null))
        }
        persistNavigation()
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
        if (current.locked || current.propertyChecksResetPending || current.dataSource == DataSource.Cache || index !in current.checkItems.indices) return
        val next = current.checkItems.mapIndexed { i, checked -> if (i == index) !checked else checked }
        _uiState.update { it.copy(checkItems = next) }
        dispatchDomain(DomainAction.SetChecks(next.all { it }, current.selectedProperty?.id))
    }

    fun requestCommand(command: Command, args: CommandArgs = CommandArgs()) {
        val current = _uiState.value
        if (command == Command.C01 && !canConfirmStart(current, args)) return
        val isCriticalAck = command == Command.C07 &&
            current.domain.alerts.find { it.id == args.alertId }?.severity == AlertSeverity.Critical
        if (command in setOf(Command.C01, Command.C04, Command.C05, Command.C06) || isCriticalAck) {
            modalRequests.addLast(ModalRequest(PendingDialog(command, args)))
            advanceModals()
            return
        }
        dispatchDomain(DomainAction.SendCommand(command, args))
    }

    private fun canConfirmStart(state: HabitatUiState, args: CommandArgs): Boolean =
        state.dataSource != DataSource.Cache && !state.propertyChecksResetPending && state.checkItems.all { it } &&
            state.selectedProperty?.id == args.property?.id && state.domain.checks &&
            state.domain.checksPropertyId == args.property?.id && !state.locked

    fun setDialogPresence(checked: Boolean) {
        _uiState.update { it.copy(dialogPresenceChecked = checked) }
    }

    fun dismissDialog() {
        if (_uiState.value.pendingDialog == null) return
        _uiState.update { it.copy(pendingDialog = null, dialogPresenceChecked = false) }
        advanceModals()
    }

    fun confirmDialog() {
        val current = _uiState.value
        val dialog = current.pendingDialog ?: return
        if (dialog.command == Command.C01 && !canConfirmStart(current, dialog.args)) {
            dismissDialog()
            return
        }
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
        advanceModals()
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

    fun setClearPathPresence(checked: Boolean) {
        _uiState.update { it.copy(clearPathPresenceChecked = checked) }
    }

    /** «Ya despejé el paso»: exige la presencia del operador; reanudar sigue siendo C03. */
    fun confirmPathCleared() {
        val current = _uiState.value
        if (!current.clearPathPresenceChecked || !current.canClearPath) return
        dispatchDomain(DomainAction.ClearPath(presence = true))
        _uiState.update { it.copy(clearPathPresenceChecked = false) }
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

    fun dismissPopupAlert() = releasePopup()

    fun viewPopupAlert() {
        val alert = _uiState.value.popupAlert ?: return
        _uiState.update { it.copy(selectedAlertId = alert.id, screen = Screen.Alerts) }
        releasePopup()
        persistNavigation()
    }

    fun openMissionReport(missionId: String) {
        _uiState.update { it.copy(reportMissionId = missionId) }
    }

    fun closeMissionReport() {
        _uiState.update { it.copy(reportMissionId = null) }
    }

    companion object {
        private const val KEY_PENDING_ALERTS = "pending_alert_ids"
        private const val KEY_CONNECT_STEP = "connect_step"
        private const val KEY_SELECTED_ROBOT = "selected_robot"
        private const val KEY_SCREEN = "screen"
        private const val KEY_PROPERTY = "selected_property"
        private const val KEY_CHECKS_RESET = "property_checks_reset"
        private const val KEY_MISSION_VIEW = "mission_view"
        const val DISCOVERY_TIMEOUT_MS = 6_000L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as HabitatApplication).container
                HabitatViewModel(createSavedStateHandle(), container.connection, container.settings, container.discovery)
            }
        }

        internal fun describeFailure(action: DomainAction, error: Throwable): String {
            val what = when (action) {
                is DomainAction.SendCommand -> "«${action.command.label}»"
                is DomainAction.SaveProperty -> "la propiedad «${action.property.name}»"
                is DomainAction.ClearPath -> "«Ya despejé el paso»"
                else -> "la acción"
            }
            val reason = presentationFailure(error).trimEnd('.')
            val stopWarning = if (action is DomainAction.SendCommand && action.command == Command.C06) {
                " El robot puede NO haberse detenido: acudí al lugar y usá medios físicos."
            } else {
                ""
            }
            return "No se pudo enviar $what: $reason.$stopWarning"
        }
    }
}
