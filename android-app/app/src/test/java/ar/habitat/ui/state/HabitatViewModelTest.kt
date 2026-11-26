package ar.habitat.ui.state

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import ar.habitat.data.MockData
import ar.habitat.data.remote.DiscoveredRobot
import ar.habitat.data.remote.RobotDiscovery
import ar.habitat.data.repository.DataSource
import ar.habitat.data.repository.HabitatRepository
import ar.habitat.data.repository.InspectionConnection
import ar.habitat.data.repository.InspectionMonitoring
import ar.habitat.data.repository.RepoSnapshot
import ar.habitat.data.repository.RepositoryFactory
import ar.habitat.data.repository.SettingsStore
import ar.habitat.data.repository.AlertNotifier
import ar.habitat.domain.DomainAction
import ar.habitat.model.AlertItem
import ar.habitat.model.AlertSeverity
import ar.habitat.model.Command
import ar.habitat.model.CommandArgs
import ar.habitat.model.Mission
import ar.habitat.model.MissionStatus
import ar.habitat.model.RobotState
import ar.habitat.model.RoomResult
import ar.habitat.model.Scenario
import ar.habitat.model.Screen
import ar.habitat.model.TelemetryFreshness
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import okhttp3.ResponseBody.Companion.toResponseBody

private fun httpFailure(code: Int) = retrofit2.HttpException(retrofit2.Response.error<Unit>(code, "SECRET".toResponseBody()))

@OptIn(ExperimentalCoroutinesApi::class)
class HabitatViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val settings = FakeSettings()
    private val factory = FakeFactory()

    private val discovery = FakeDiscovery()
    private val notifier = FakeNotifier()
    private val monitoringChanges = mutableListOf<Boolean>()
    private val monitoring = InspectionMonitoring { monitoringChanges += it }

    /** Equivale a la conexión de proceso que en producción posee AppContainer. */
    private fun newConnection(clock: () -> Long = System::currentTimeMillis) =
        InspectionConnection(factory, settings, notifier, monitoring, CoroutineScope(SupervisorJob() + dispatcher), clock)

    private val connection = newConnection()

    private fun TestScope.vm(handle: SavedStateHandle = SavedStateHandle(), conn: InspectionConnection = connection) =
        HabitatViewModel(handle, conn, settings, discovery, uiClockMs = 0).also { runCurrent() }

    private fun alert(id: String, severity: AlertSeverity = AlertSeverity.Critical, acknowledged: Boolean = false) =
        AlertItem(id, "Alerta $id", severity, acknowledged = acknowledged, active = true, occurredAtMs = 2_000L)

    @Test fun `alert indicator counts active causes independently of acknowledgment`() {
        val state = HabitatUiState(domain = MockData.createDemoState().copy(alerts = listOf(
            alert("active-ack", acknowledged = true), alert("active-unack"),
            alert("resolved-unack").copy(active = false),
        )))
        assertEquals(2, state.activeCausesCount)
        assertEquals(1, state.copy(domain = state.domain.copy(alerts = listOf(alert("one")))).activeCausesCount)
        assertEquals(0, state.copy(domain = state.domain.copy(alerts = emptyList())).activeCausesCount)
    }

    @Test fun `sin enlace con inspeccion activa se puede salir a conectar sin enviar ordenes`() = runTest(dispatcher) {
        factory.remote.source = DataSource.Cache // servidor caído: lo que se ve es lo guardado
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.pushActiveMission(); runCurrent()
        assertTrue(vm.uiState.value.needsReconnect)
        assertTrue(vm.uiState.value.canDisconnect) // el bloqueo solo rige con el enlace vivo
        vm.requestDisconnect()
        assertTrue(vm.uiState.value.disconnectConfirmPending)
        vm.confirmDisconnect(); runCurrent()
        assertTrue(!vm.uiState.value.connected && !vm.uiState.value.disconnectConfirmPending)
        assertTrue(factory.remote.sent.isEmpty()) // salir no mueve al robot
    }

    @Test fun `la detencion global se oculta con el robot caido o abortado sin movimiento`() {
        val base = MockData.createDemoState()
        val property = base.properties.first()
        fun mission(status: MissionStatus) = Mission("m", property, Scenario.Normal, status, emptyMap(), 0, 1L)
        fun ui(status: MissionStatus?, robot: RobotState, movement: Boolean = false) = HabitatUiState(
            domain = base.copy(missions = listOfNotNull(status?.let(::mission)), robot = robot, movement = movement),
        )
        for (st in listOf(MissionStatus.Running, MissionStatus.Paused, MissionStatus.Returning, MissionStatus.Stuck)) {
            assertTrue(st.name, ui(st, RobotState.Busy).showStopBar)
        }
        assertTrue(ui(null, RobotState.Busy, movement = true).showStopBar)
        assertTrue(!ui(MissionStatus.Aborted, RobotState.Fallen).showStopBar)
        assertTrue(!ui(MissionStatus.Aborted, RobotState.Stopped).showStopBar)
        assertTrue(!ui(null, RobotState.Fallen).showStopBar)
    }

    @Test fun `tras abortar el punto actual es el ambiente donde estaba la mision`() {
        val base = MockData.createDemoState()
        val property = base.properties.first() // Living, Cocina, Dormitorio, Baño
        // La cobertura de Cocina cerró (índice ya en el siguiente) y el robot cayó ahí.
        val aborted = Mission("m", property, Scenario.Normal, MissionStatus.Aborted, emptyMap(), 2, 1L, endedAtMs = 2L)
        val ui = HabitatUiState(domain = base.copy(missions = listOf(aborted), robot = RobotState.Fallen, location = "Cocina"))
        assertEquals(1, ui.shownIndex)
        // Ya recuperado en P: sigue valiendo el punto seguro.
        assertEquals(property.route.size, ui.copy(domain = ui.domain.copy(location = "P")).shownIndex)
        // Ubicación que no es un ambiente del recorrido: se conserva el índice de la misión.
        assertEquals(2, ui.copy(domain = ui.domain.copy(location = "Fuera del punto seguro")).shownIndex)
    }

    @Test fun `conectar son dos pasos y no se avanza sin nombre`() = runTest(dispatcher) {
        val vm = vm()
        assertEquals(ConnectStep.Operator, vm.uiState.value.connectStep)
        vm.continueToRobotStep("   ")
        assertEquals(ConnectStep.Operator, vm.uiState.value.connectStep) // Continuar sigue deshabilitado sin nombre
        vm.continueToRobotStep("Lucas")
        assertEquals(ConnectStep.Robot, vm.uiState.value.connectStep)
        vm.backToOperatorStep()
        assertEquals(ConnectStep.Operator, vm.uiState.value.connectStep)
    }

    @Test fun `el paso de conexion sobrevive a recrear el ViewModel`() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        vm(handle).continueToRobotStep("Lucas")
        assertEquals(ConnectStep.Robot, vm(handle).uiState.value.connectStep)
    }

    @Test fun `un fallo de conexion deja al operador en el paso del robot y desconectarse vuelve al primero`() = runTest(dispatcher) {
        factory.remote.startError = IllegalStateException("caído")
        val vm = vm()
        vm.continueToRobotStep("Lucas")
        vm.connect("http://robot:8000", operatorName = "Lucas"); runCurrent()
        assertTrue(!vm.uiState.value.connected && vm.uiState.value.connectError.isNotBlank())
        assertEquals(ConnectStep.Robot, vm.uiState.value.connectStep)
        factory.remote.startError = null
        vm.connect("http://robot:8000", operatorName = "Lucas"); runCurrent()
        assertTrue(vm.uiState.value.connected)
        vm.onDisconnectToScan(); runCurrent()
        assertEquals(ConnectStep.Operator, vm.uiState.value.connectStep)
    }

    @Test fun `hero prioritizes fall then offline then active before invitation`() {
        assertEquals(PropertyHero.Fallen, propertyHero(RobotState.Fallen, TelemetryFreshness.Disconnected, true))
        assertEquals(PropertyHero.Offline, propertyHero(RobotState.Ready, TelemetryFreshness.Stale, true))
        assertEquals(PropertyHero.Active, propertyHero(RobotState.Ready, TelemetryFreshness.Recent, true))
        assertEquals(PropertyHero.Ready, propertyHero(RobotState.Ready, TelemetryFreshness.Recent, false))
        assertTrue(propertyHero(RobotState.Stopped, TelemetryFreshness.Recent, false) != PropertyHero.Ready)
        assertNull(ar.habitat.data.remote.HabitatNetwork.validUrl("http://[broken"))
        assertNull(ar.habitat.data.remote.HabitatNetwork.validUrl("ftp://robot"))
    }

    @Test fun `presentation failures never expose arbitrary messages and distinguish transport causes`() {
        val action = DomainAction.ClearPath(true)
        val unknown = HabitatViewModel.describeFailure(action, IllegalStateException("SECRET server body"))
        assertTrue(!unknown.contains("SECRET"))
        assertTrue(unknown.contains("Revisá"))
        val timeout = HabitatViewModel.describeFailure(action, java.net.SocketTimeoutException("SECRET"))
        assertTrue(timeout.contains("tiempo"))
        val network = HabitatViewModel.describeFailure(action, java.io.IOException("SECRET"))
        assertTrue(network.contains("conexión"))
        val http = httpFailure(401)
        assertTrue(HabitatViewModel.describeFailure(action, java.io.IOException("SECRET", http)).contains("sesión"))
        for (code in listOf(400, 403, 404, 409, 422, 500, 503)) {
            val message = HabitatViewModel.describeFailure(action, java.io.IOException("SECRET", httpFailure(code)))
            assertTrue("HTTP $code: $message", !message.contains("SECRET") && !message.contains("HTTP"))
        }
        assertTrue(presentationFailure(com.squareup.moshi.JsonDataException("SECRET")).contains("compatible"))
    }

    @Test fun `monitoring survives lost link and stops at terminal then disconnect`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertTrue(monitoringChanges.none { it })
        factory.remote.pushActiveMission(); runCurrent()
        assertEquals(true, monitoringChanges.lastOrNull())
        factory.remote.pushLink(false); runCurrent()
        assertEquals(true, monitoringChanges.lastOrNull())
        assertTrue(factory.remote.sent.isEmpty()) // no automatic resume on link loss
        factory.remote.clearActiveMission(); runCurrent()
        assertEquals(false, monitoringChanges.lastOrNull())
        vm.onDisconnectToScan(); runCurrent()
        assertEquals(false, monitoringChanges.lastOrNull())
    }

    @Test fun `recrear el ViewModel sobre la misma conexion no reabre la sesion ni repite alertas`() = runTest(dispatcher) {
        val first = vm()
        first.connect("http://robot:8000"); runCurrent()
        factory.remote.pushActiveMission(); runCurrent()
        factory.remote.pushAlert(alert("fall")); runCurrent()
        first.viewModelScope.cancel() // la Activity (y su ViewModel) se destruyen; la conexión sigue
        val recreated = vm()
        assertTrue(recreated.uiState.value.connected && !recreated.uiState.value.discovering)
        assertEquals(1, factory.remote.starts)
        assertEquals(0, factory.remote.closes)
        assertNull(recreated.uiState.value.popupAlert) // lo que ya estaba no se muestra como alerta nueva
        factory.remote.pushChecks(true); runCurrent()
        assertEquals(listOf("fall"), notifier.notified.map { it.id })
        assertEquals(true, monitoringChanges.lastOrNull())
        assertTrue(connection.monitoringRequired)
    }

    @Test fun `denying notification prompt does not gate monitoring and demo never starts it`() = runTest(dispatcher) {
        val vm = vm()
        vm.markNotificationsPromptDone(); runCurrent()
        vm.connect(null); runCurrent()
        factory.demo.pushActiveMission(); runCurrent()
        assertTrue(monitoringChanges.none { it })
        factory.demo.clearActiveMission(); runCurrent()
        vm.onDisconnectToScan(); runCurrent()
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.pushActiveMission(); runCurrent()
        assertEquals(true, monitoringChanges.lastOrNull())
    }

    @Test fun `all active statuses monitor and every terminal status releases monitoring`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.pushActiveMission(); runCurrent()
        for (status in MissionStatus.entries) {
            factory.remote.pushMissionStatus(status); runCurrent()
            assertEquals(status.name, !status.isTerminal, connection.monitoringRequired)
            assertEquals(!status.isTerminal, monitoringChanges.last())
        }
        assertTrue(factory.remote.sent.isEmpty())
    }

    @Test fun `fresh process owner starts disconnected despite saved endpoint`() = runTest(dispatcher) {
        settings.url.value = "http://robot:8000"
        val vm = vm()
        assertTrue(!vm.uiState.value.connected)
        assertEquals(0, factory.remote.starts)
        assertTrue(monitoringChanges.none { it })
    }

    @Test fun `una alerta critica nueva se notifica una sola vez`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.pushAlert(alert("caida")); runCurrent()
        factory.remote.pushChecks(true); runCurrent() // otro estado con la misma alerta: no repite
        assertEquals(listOf("caida"), notifier.notified.map { it.id })
    }

    @Test fun `una advertencia no se notifica fuera de la app`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.pushAlert(alert("bateria", AlertSeverity.Warning)); runCurrent()
        factory.remote.pushAlert(alert("vieja", acknowledged = true)); runCurrent() // ya reconocida: tampoco
        assertTrue(notifier.notified.isEmpty())
    }

    @Test fun `las alertas que ya estaban al conectar no se notifican`() = runTest(dispatcher) {
        factory.remote.initialAlerts = listOf(alert("historica"))
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertTrue(notifier.notified.isEmpty())
    }

    @Test fun `al reconectar no se repite una alerta ya notificada`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.pushAlert(alert("caida")); runCurrent()
        vm.onDisconnectToScan(); runCurrent()
        factory.remote.initialAlerts = listOf(alert("caida"))
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.pushAlert(alert("bloqueo")); runCurrent()
        assertEquals(listOf("caida", "bloqueo"), notifier.notified.map { it.id })
    }

    private suspend fun TestScope.queueVm(handle: SavedStateHandle = SavedStateHandle()): HabitatViewModel {
        factory.remote.initialAlerts = emptyList()
        return vm(handle).also { it.connect("http://robot:8000"); runCurrent() }
    }

    @Test fun `queue retains visible alert and waits exactly two seconds`() = runTest(dispatcher) {
        val vm = queueVm()
        factory.remote.pushAlert(alert("first", AlertSeverity.Warning)); runCurrent()
        factory.remote.pushAlert(alert("second")); runCurrent()
        assertEquals("first", vm.uiState.value.popupAlert?.id)
        vm.dismissPopupAlert(); runCurrent()
        advanceTimeBy(1_999); runCurrent()
        assertNull(vm.uiState.value.popupAlert)
        factory.remote.pushAlert(alert("third")); runCurrent()
        assertNull(vm.uiState.value.popupAlert)
        advanceTimeBy(1); runCurrent()
        assertEquals("second", vm.uiState.value.popupAlert?.id)
        vm.dismissPopupAlert(); advanceTimeBy(2_000); runCurrent()
        assertEquals("third", vm.uiState.value.popupAlert?.id)
        assertTrue(factory.remote.sent.isEmpty())
    }

    @Test fun `queue critical priority FIFO ignores timestamp edits and reordered snapshots`() = runTest(dispatcher) {
        val vm = queueVm()
        vm.requestCommand(Command.C06)
        val warning = alert("warning", AlertSeverity.Warning)
        val first = alert("first").copy(occurredAtMs = 9_000)
        val second = alert("second").copy(occurredAtMs = 1_000)
        factory.remote.pushAlert(warning); runCurrent()
        factory.remote.pushAlert(first); runCurrent()
        factory.remote.pushAlert(second); runCurrent()
        factory.remote.pushAlerts(listOf(second, warning, first.copy(occurredAtMs = 99_000))); runCurrent()
        assertEquals(Command.C06, vm.uiState.value.pendingDialog?.command)
        assertNull(vm.uiState.value.popupAlert)
        vm.dismissDialog(); runCurrent()
        assertEquals("first", vm.uiState.value.popupAlert?.id)
        vm.dismissPopupAlert(); advanceTimeBy(2_000); runCurrent()
        assertEquals("second", vm.uiState.value.popupAlert?.id)
        vm.dismissPopupAlert(); advanceTimeBy(2_000); runCurrent()
        assertEquals("warning", vm.uiState.value.popupAlert?.id)
    }

    @Test fun `queue discards acknowledged inactive and missing IDs detects same count replacement`() = runTest(dispatcher) {
        val vm = queueVm()
        vm.requestCommand(Command.C06)
        factory.remote.pushAlerts(listOf(alert("ack"), alert("inactive"), alert("missing"))); runCurrent()
        factory.remote.pushAlerts(listOf(alert("ack", acknowledged = true), alert("inactive").copy(active = false), alert("new"))); runCurrent()
        vm.dismissDialog(); runCurrent()
        assertEquals("new", vm.uiState.value.popupAlert?.id)
        vm.dismissPopupAlert(); advanceTimeBy(2_000); runCurrent()
        factory.remote.pushChecks(true); runCurrent()
        assertNull(vm.uiState.value.popupAlert)
    }

    @Test fun `queue command intent during popup waits and existing confirmation cannot be replaced`() = runTest(dispatcher) {
        val vm = queueVm()
        factory.remote.pushAlert(alert("visible")); runCurrent()
        vm.requestCommand(Command.C06)
        assertNull(vm.uiState.value.pendingDialog)
        assertEquals("visible", vm.uiState.value.popupAlert?.id)
        vm.dismissPopupAlert(); runCurrent()
        assertEquals(Command.C06, vm.uiState.value.pendingDialog?.command)
        vm.requestCommand(Command.C05)
        assertEquals(Command.C06, vm.uiState.value.pendingDialog?.command)
        factory.remote.pushAlert(alert("waiting")); runCurrent()
        advanceTimeBy(2_000); runCurrent()
        assertNull(vm.uiState.value.popupAlert)
        vm.confirmDialog(); runCurrent()
        assertEquals(Command.C05, vm.uiState.value.pendingDialog?.command)
        vm.dismissDialog(); runCurrent()
        assertEquals("waiting", vm.uiState.value.popupAlert?.id)
        assertEquals(1, factory.remote.sent.size)
    }

    @Test fun `queue restores only eligible pending IDs not commands or baseline alerts`() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = queueVm(handle)
        first.requestCommand(Command.C06)
        factory.remote.pushAlerts(listOf(alert("keep"), alert("stale"))); runCurrent()
        first.viewModelScope.cancel()
        factory.remote.pushAlerts(listOf(alert("keep"), alert("stale", acknowledged = true), alert("baseline"))); runCurrent()
        val restored = vm(handle)
        assertNull(restored.uiState.value.pendingDialog)
        assertEquals("keep", restored.uiState.value.popupAlert?.id)
        restored.dismissPopupAlert(); advanceTimeBy(2_000); runCurrent()
        assertNull(restored.uiState.value.popupAlert)
        assertTrue(factory.remote.sent.isEmpty())
    }

    @Test fun `queue disconnect confirmation waits for popup then cleans pending and cooldown`() = runTest(dispatcher) {
        val vm = queueVm()
        factory.remote.pushAlert(alert("visible")); runCurrent()
        vm.requestDisconnect()
        assertFalse(vm.uiState.value.disconnectConfirmPending)
        vm.dismissPopupAlert(); runCurrent()
        assertTrue(vm.uiState.value.disconnectConfirmPending)
        factory.remote.pushAlert(alert("waiting")); runCurrent()
        vm.dismissDisconnect(); runCurrent()
        advanceTimeBy(1_999); runCurrent()
        assertNull(vm.uiState.value.popupAlert)
        vm.requestDisconnect(); vm.confirmDisconnect(); runCurrent()
        advanceTimeBy(1); runCurrent()
        assertNull(vm.uiState.value.popupAlert)
        assertNull(vm.uiState.value.pendingDialog)
        assertFalse(vm.uiState.value.connected)
        assertTrue(factory.remote.sent.isEmpty())
    }

    @Test fun `queue viewing popup closes without acknowledgement and starts quiet gap`() = runTest(dispatcher) {
        val vm = queueVm()
        factory.remote.pushAlerts(listOf(alert("view"), alert("next"))); runCurrent()
        vm.viewPopupAlert(); runCurrent()
        assertEquals("view", vm.uiState.value.selectedAlertId)
        assertEquals(Screen.Alerts, vm.uiState.value.screen)
        assertTrue(vm.uiState.value.domain.alerts.none { it.acknowledged })
        assertTrue(factory.remote.sent.isEmpty())
        advanceTimeBy(1_999); runCurrent()
        assertNull(vm.uiState.value.popupAlert)
        advanceTimeBy(1); runCurrent()
        assertEquals("next", vm.uiState.value.popupAlert?.id)
    }

    @Test fun `queue confirmation finishing during cooldown cannot start next alert early`() = runTest(dispatcher) {
        val vm = queueVm()
        factory.remote.pushAlert(alert("visible")); runCurrent()
        vm.dismissPopupAlert(); runCurrent()
        vm.requestCommand(Command.C06)
        factory.remote.pushAlert(alert("waiting")); runCurrent()
        advanceTimeBy(1_000); runCurrent()
        vm.confirmDialog(); runCurrent()
        assertNull(vm.uiState.value.popupAlert)
        advanceTimeBy(999); runCurrent()
        assertNull(vm.uiState.value.popupAlert)
        advanceTimeBy(1); runCurrent()
        assertEquals("waiting", vm.uiState.value.popupAlert?.id)
        assertEquals(1, factory.remote.sent.size)
    }

    @Test fun `queue stale alerts do not interrupt confirmation and disconnect intent waits`() = runTest(dispatcher) {
        val vm = queueVm()
        vm.requestCommand(Command.C06)
        factory.remote.pushAlert(alert("stale")); runCurrent()
        vm.requestDisconnect()
        factory.remote.pushAlerts(listOf(alert("stale", acknowledged = true))); runCurrent()
        assertEquals(Command.C06, vm.uiState.value.pendingDialog?.command)
        assertFalse(vm.uiState.value.disconnectConfirmPending)
        assertNull(vm.uiState.value.popupAlert)
        vm.dismissDialog(); runCurrent()
        assertTrue(vm.uiState.value.disconnectConfirmPending)
        vm.dismissDisconnect(); runCurrent()
        assertNull(vm.uiState.value.popupAlert)
        assertTrue(factory.remote.sent.isEmpty())
    }

    @Test fun `queue new connection seeds old alerts without opening popups`() = runTest(dispatcher) {
        factory.remote.initialAlerts = listOf(alert("old1"), alert("old2"), alert("old3"))
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertNull(vm.uiState.value.popupAlert)
        factory.remote.pushAlert(alert("new")); runCurrent()
        assertEquals("new", vm.uiState.value.popupAlert?.id)
    }

    private val g1 = DiscoveredRobot("Habitat · notebook", "http://192.168.0.15:8000", "mujoco")
    private val g1b = DiscoveredRobot("Habitat · lab", "http://192.168.0.20:8000", "mujoco")

    @Test fun `con un solo robot descubierto queda preseleccionado`() = runTest(dispatcher) {
        val vm = vm()
        assertEquals(null, vm.uiState.value.selectedRobotUrl)
        discovery.robots.value = listOf(g1); runCurrent()
        assertEquals(g1.url, vm.uiState.value.selectedRobotUrl)
    }

    @Test fun `con varios robots no se preselecciona y se puede elegir`() = runTest(dispatcher) {
        val vm = vm()
        discovery.robots.value = listOf(g1, g1b); runCurrent()
        assertEquals(null, vm.uiState.value.selectedRobotUrl)
        vm.selectRobot(g1b.url)
        assertEquals(g1b.url, vm.uiState.value.selectedRobotUrl)
        vm.selectRobot("http://otro:1"); // no descubierto: se ignora
        assertEquals(g1b.url, vm.uiState.value.selectedRobotUrl)
    }

    @Test fun `la seleccion se limpia si el robot desaparece`() = runTest(dispatcher) {
        val vm = vm()
        discovery.robots.value = listOf(g1, g1b); runCurrent()
        vm.selectRobot(g1b.url)
        discovery.robots.value = listOf(g1, g1b.copy(url = "http://192.168.0.21:8000", name = "x"), g1b.copy(url = "http://192.168.0.22:8000")); runCurrent()
        assertEquals(null, vm.uiState.value.selectedRobotUrl)
        discovery.robots.value = emptyList(); runCurrent()
        assertEquals(null, vm.uiState.value.selectedRobotUrl)
    }

    @Test fun `conectar usa el robot seleccionado y sin seleccion no hace nada`() = runTest(dispatcher) {
        val vm = vm()
        discovery.robots.value = listOf(g1, g1b); runCurrent()
        vm.connectSelected("Tester", ""); runCurrent()
        assertFalse(vm.uiState.value.connected)
        vm.selectRobot(g1b.url)
        vm.connectSelected("Tester", ""); runCurrent()
        assertEquals(g1b.url, factory.lastRemoteUrl)
        assertTrue(vm.uiState.value.connected)
    }

    @Test fun `la explicacion del permiso de notificaciones se recuerda`() = runTest(dispatcher) {
        val vm = vm()
        assertEquals(false, vm.uiState.value.notificationsPromptDone)
        vm.markNotificationsPromptDone(); runCurrent()
        assertTrue(settings.promptDone.value)
        assertEquals(true, vm.uiState.value.notificationsPromptDone)
    }

    @Test fun `muestra los robots que encuentra en la red y conecta al elegido`() = runTest(dispatcher) {
        val vm = vm()
        discovery.robots.value = listOf(DiscoveredRobot("Habitat · notebook", "http://192.168.0.15:8000", "mujoco:depto_2_ambientes"))
        runCurrent()
        assertEquals(1, vm.uiState.value.discoveredRobots.size)
        vm.connect(vm.uiState.value.discoveredRobots.first().url); runCurrent()
        assertEquals("http://192.168.0.15:8000", factory.lastRemoteUrl)
        assertTrue(vm.uiState.value.connected)
    }

    @Test fun `la direccion manual editada gana al robot descubierto`() {
        assertEquals("http://10.0.2.2:8011", connectionEndpoint("http://10.0.2.2:8011", true, "http://10.0.2.2:8000"))
        assertEquals("http://10.0.2.2:8000", connectionEndpoint("http://10.0.2.2:8000", true, "http://otro:8000"))
        assertEquals("", connectionEndpoint("", true, "http://robot:8000")) // no sustituir lo borrado por otro robot
        assertEquals("http://manual:8011", connectionEndpoint("http://manual:8011", true, null))
    }

    @Test fun `sin editar se conserva la seleccion descubierta y el respaldo configurado`() {
        assertEquals("http://robot:8000", connectionEndpoint("http://10.0.2.2:8000", false, "http://robot:8000"))
        assertEquals("http://robot:8000", connectionEndpoint("", false, "http://robot:8000"))
        assertEquals("http://guardado:8011", connectionEndpoint("http://guardado:8011", false, null))
        assertEquals("http://10.0.2.2:8000", connectionEndpoint("http://10.0.2.2:8000", false, null))
        assertEquals("", connectionEndpoint("", false, null))
    }

    @Test fun `sin nombre de operador no conecta y lo pide`() = runTest(dispatcher) {
        settings.name.value = ""
        val vm = vm()
        vm.connect("http://robot:8000", operatorName = "   "); runCurrent()
        assertTrue(!vm.uiState.value.connected)
        assertEquals("Escribí tu nombre para operar el robot.", vm.uiState.value.connectError)
        assertEquals(null, factory.lastRemoteUrl) // ni siquiera se intentó abrir la sesión
    }

    @Test fun `el nombre del operador se recuerda y llega al repositorio`() = runTest(dispatcher) {
        settings.name.value = ""
        val vm = vm()
        vm.connect("http://robot:8000", operatorName = " Lucas ", pairingCode = "4242"); runCurrent()
        assertTrue(vm.uiState.value.connected)
        assertEquals("Lucas", settings.name.value)
        assertEquals("4242", settings.code.value)
        assertEquals("Lucas" to "4242", factory.lastOperator to factory.lastCode)
        assertEquals("Lucas", vm.uiState.value.operatorName) // el encabezado muestra quién opera
    }

    @Test fun `la sesion se abre con el id de este dispositivo`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertEquals(settings.device, factory.lastDevice)
        vm.onDisconnectToScan(); runCurrent()
        vm.connect("http://robot:8000"); runCurrent()
        assertEquals(1, settings.deviceReads.toSet().size) // siempre el mismo: lo genera una sola vez
    }

    @Test fun `desconectarse pide confirmacion y no se ofrece con una inspeccion activa`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.pushActiveMission(); runCurrent()
        assertTrue(!vm.uiState.value.canDisconnect)
        vm.requestDisconnect(); runCurrent()
        assertTrue(vm.uiState.value.connected && !vm.uiState.value.disconnectConfirmPending)

        factory.remote.pushChecks(false) // la inspección terminó (estado sin misión activa)
        factory.remote.clearActiveMission(); runCurrent()
        vm.requestDisconnect()
        assertTrue(vm.uiState.value.disconnectConfirmPending && vm.uiState.value.connected)
        vm.dismissDisconnect()
        assertTrue(!vm.uiState.value.disconnectConfirmPending)
        vm.requestDisconnect(); vm.confirmDisconnect(); runCurrent()
        assertTrue(!vm.uiState.value.connected && !vm.uiState.value.disconnectConfirmPending)
    }

    @Test fun `el callback directo de busqueda no desconecta una inspeccion activa`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.pushActiveMission(); runCurrent()
        vm.onDisconnectToScan(); runCurrent()
        assertTrue(vm.uiState.value.connected)
    }

    @Test fun `confirmar desconexion vuelve a comprobar si comenzo una inspeccion`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        vm.requestDisconnect()
        factory.remote.pushActiveMission(); runCurrent()
        vm.confirmDisconnect(); runCurrent()
        assertTrue(vm.uiState.value.connected && !vm.uiState.value.disconnectConfirmPending)
    }

    @Test fun `despejar el paso no se envia fuera de una inspeccion trabada`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        vm.setClearPathPresence(true)
        vm.confirmPathCleared(); runCurrent()
        assertTrue(factory.remote.sent.none { it is DomainAction.ClearPath })
    }

    @Test fun `la detencion se ofrece en todas las pestanas mientras hay una inspeccion activa`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertTrue(!vm.uiState.value.showStopBar)
        factory.remote.pushActiveMission(); runCurrent()
        vm.navigate(Screen.Alerts)
        assertTrue(vm.uiState.value.showStopBar)
    }

    @Test fun `ya despeje el paso exige la presencia y envia ClearPath`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.pushActiveMission(stuck = true); runCurrent()
        vm.confirmPathCleared(); runCurrent()
        assertTrue(factory.remote.sent.none { it is DomainAction.ClearPath }) // sin presencia no se envía
        vm.setClearPathPresence(true)
        vm.confirmPathCleared(); runCurrent()
        assertEquals(DomainAction.ClearPath(presence = true), factory.remote.sent.last())
        assertTrue(!vm.uiState.value.clearPathPresenceChecked) // la próxima vez se vuelve a confirmar
    }

    @Test fun `volver a conectar conserva servidor dispositivo y pestana sin reanudar`() = runTest(dispatcher) {
        factory.remote.source = DataSource.Cache
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.pushActiveMission(); runCurrent()
        vm.navigate(Screen.Alerts)
        assertTrue(vm.uiState.value.needsReconnect)
        factory.remote.source = DataSource.Live
        vm.reconnect()
        vm.reconnect() // el segundo toque durante la apertura no crea otra sesión
        runCurrent()
        assertEquals(2, factory.remote.starts)
        assertEquals("http://robot:8000", factory.lastRemoteUrl)
        assertEquals(settings.device, factory.lastDevice)
        assertEquals(Screen.Alerts, vm.uiState.value.screen)
        assertTrue(vm.uiState.value.connected && !vm.uiState.value.needsReconnect)
        assertTrue(factory.remote.sent.isEmpty()) // ninguna orden, en particular ningún C03
        vm.reconnect(); runCurrent() // en vivo no abre otra sesión
        assertEquals(2, factory.remote.starts)
    }

    @Test fun `volver a conectar informa un fallo sin enviar ordenes`() = runTest(dispatcher) {
        factory.remote.source = DataSource.Cache
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.startError = java.net.ConnectException("Connection refused")
        vm.reconnect(); runCurrent()
        assertTrue(!vm.uiState.value.connected && !vm.uiState.value.connecting)
        assertTrue(vm.uiState.value.connectError.contains("conexión"))
        assertTrue(factory.remote.sent.isEmpty())
    }

    @Test fun `despejar el paso no envia una confirmacion con datos guardados`() = runTest(dispatcher) {
        factory.remote.source = DataSource.Cache
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.pushActiveMission(stuck = true); runCurrent()
        assertTrue(vm.uiState.value.showClearPath && !vm.uiState.value.canClearPath)
        vm.setClearPathPresence(true)
        vm.confirmPathCleared(); runCurrent()
        assertTrue(factory.remote.sent.isEmpty())
    }

    @Test fun `la comprobacion de paso no se hereda al terminar la inspeccion`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.pushActiveMission(stuck = true); runCurrent()
        vm.setClearPathPresence(true)
        factory.remote.clearActiveMission(); runCurrent()
        factory.remote.pushActiveMission(stuck = true); runCurrent()
        assertTrue(!vm.uiState.value.clearPathPresenceChecked)
        vm.confirmPathCleared(); runCurrent()
        assertTrue(factory.remote.sent.isEmpty())
    }

    @Test fun `el nombre guardado precarga la conexion`() = runTest(dispatcher) {
        settings.name.value = "Martina"
        val vm = vm()
        assertEquals("Martina", vm.uiState.value.operatorName)
        vm.connect("http://robot:8000"); runCurrent()
        assertEquals("Martina", factory.lastOperator)
    }

    @Test fun `si otro operador tiene el robot se explica al conectar`() = runTest(dispatcher) {
        factory.remote.startError = java.io.IOException("SECRET", httpFailure(409))
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertTrue(!vm.uiState.value.connected && vm.uiState.value.connectError.contains("quién opera"))
        assertTrue(!vm.uiState.value.connectError.contains("SECRET"))
    }

    @Test fun `si en unos segundos no aparece ningun robot lo dice`() = runTest(dispatcher) {
        val vm = vm()
        assertTrue(vm.uiState.value.discovering)
        advanceTimeBy(HabitatViewModel.DISCOVERY_TIMEOUT_MS + 1); runCurrent()
        assertTrue(!vm.uiState.value.discovering && vm.uiState.value.discoveredRobots.isEmpty())
    }

    @Test fun `una orden que no llega se muestra al operador con su nombre`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        factory.remote.failNext = java.io.IOException("SECRET", httpFailure(503))
        vm.dispatchDomain(DomainAction.SendCommand(Command.C06, CommandArgs(confirmed = true))); runCurrent()
        val error = vm.uiState.value.actionError
        assertNotNull(error)
        assertTrue(error!!.contains(Command.C06.label) && error.contains("servidor"))
        assertTrue(error.contains("NO haberse detenido") && !error.contains("SECRET"))
        vm.dismissActionError()
        assertNull(vm.uiState.value.actionError)
    }

    @Test fun `una propiedad nueva se arma con los ambientes del plano cargado`() = runTest(dispatcher) {
        factory.remote.available = listOf("Living", "Comedor", "Baño")
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertEquals(listOf("Living", "Comedor", "Baño"), vm.uiState.value.roomOptions)
        assertEquals("", vm.savePropertyFromSheet(null, "Casa Plano", "Calle Plano 123", "", roomCount = 2)); runCurrent()
        val saved = factory.remote.sent.filterIsInstance<DomainAction.SaveProperty>().last().property
        assertEquals(listOf("Living", "Comedor"), saved.rooms)
    }

    @Test fun `sin acciones de prueba en el backend la app no ofrece el simulador`() = runTest(dispatcher) {
        factory.remote.testActions = false
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertEquals(false, vm.uiState.value.testActionsEnabled)
    }

    @Test fun `el reloj no publica estados nuevos si nada visible cambio`() = runTest(dispatcher) {
        val base = 1_000L // el estado falso tiene lastUpdateMs = 1000: dato recién llegado
        val clock = { base + testScheduler.currentTime }
        val vm = HabitatViewModel(SavedStateHandle(), newConnection(clock), settings, discovery, uiClockMs = 500, clock = clock)
        vm.connect("http://robot:8000"); runCurrent()
        val emitted = mutableListOf<HabitatUiState>()
        val job = launch { vm.uiState.collect { emitted += it } }
        try {
            runCurrent(); emitted.clear()

            advanceTimeBy(900); runCurrent()   // < 1 s: sigue «hace menos de 1 s», sin estados nuevos
            assertEquals(emitted.map { it.clockView }.toString(), 0, emitted.size)

            advanceTimeBy(2_500); runCurrent() // pasa los 3 s: cambia a «datos antiguos» y eso sí se publica
            assertTrue(emitted.isNotEmpty())
            assertEquals(TelemetryFreshness.Stale, emitted.last().freshness)
        } finally {
            job.cancel()
            vm.viewModelScope.cancel() // el reloj es un bucle infinito: sin esto runTest espera para siempre
        }
    }

    @Test fun `fallo al crear cliente por direccion rechazada se explica sin crash`() = runTest(dispatcher) {
        val vm = vm()
        factory.creationFailure = IllegalArgumentException("SECRET URL")
        vm.connect("http://robot/path?query=1"); runCurrent()
        assertTrue(!vm.uiState.value.connected && !vm.uiState.value.connecting)
        assertTrue(vm.uiState.value.connectError.contains("dirección"))
        assertTrue(!vm.uiState.value.connectError.contains("SECRET"))
    }

    @Test fun `una direccion invalida se explica y no tira la app`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("hola mundo"); runCurrent()
        val state = vm.uiState.value
        assertTrue(!state.connected && !state.connecting)
        assertTrue(state.connectError, !state.connectError.contains("hola mundo") && state.connectError.contains("http://"))
        assertEquals(null, factory.lastRemoteUrl) // ni siquiera se intentó crear el cliente de red
    }

    @Test fun `cambiar vivienda invalida casillas y backend pero la misma conserva`() = runTest(dispatcher) {
        factory.remote.checks = true
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        val first = vm.uiState.value.selectedProperty!!.id
        vm.selectPropertyForPlan(first); runCurrent()
        assertTrue(vm.uiState.value.checkItems.all { it })
        assertTrue(factory.remote.sent.isEmpty())
        val second = vm.uiState.value.domain.properties[1].id
        vm.selectPropertyForPlan(second); runCurrent()
        assertTrue(vm.uiState.value.checkItems.none { it })
        assertTrue(factory.remote.sent.contains(DomainAction.SetChecks(false, second)))
        factory.remote.pushChecks(true); runCurrent() // instantánea vieja de la otra vivienda
        assertTrue(vm.uiState.value.checkItems.none { it })
        vm.requestCommand(Command.C01, CommandArgs(property = vm.uiState.value.selectedProperty))
        assertNull(vm.uiState.value.pendingDialog)
    }

    @Test fun `volver a vivienda anterior espera invalidacion y active guard conserva identidad`() = runTest(dispatcher) {
        factory.remote.checks = true
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        val first = vm.uiState.value.domain.properties.first().id
        val second = vm.uiState.value.domain.properties[1].id
        vm.selectPropertyForPlan(second); runCurrent()
        vm.selectPropertyForPlan(first); runCurrent()
        factory.remote.pushChecks(true, first); runCurrent()
        assertTrue(vm.uiState.value.checkItems.none { it })
        assertTrue(vm.uiState.value.propertyChecksResetPending)
        factory.remote.pushChecks(false, first); runCurrent()
        assertEquals(false, vm.uiState.value.propertyChecksResetPending)
        vm.togglePrecheck(0); runCurrent()
        assertTrue(vm.uiState.value.checkItems.first())
        factory.remote.pushActiveMission(); runCurrent()
        val sentBefore = factory.remote.sent.size
        vm.selectPropertyForPlan(second)
        assertEquals(first, vm.uiState.value.selectedPropertyId)
        assertTrue(vm.uiState.value.checkItems.none { it })
        assertTrue(vm.savePropertyFromSheet(null, "Casa", "Calle 123", "Living", 1).isNotBlank())
        runCurrent()
        assertEquals(sentBefore, factory.remote.sent.size)
    }

    @Test fun `proceso nuevo conserva invalidacion pendiente aunque vuelva a la vivienda original`() = runTest(dispatcher) {
        factory.remote.checks = true
        val handle = SavedStateHandle()
        val first = vm(handle)
        first.connect("http://robot:8000"); runCurrent()
        first.selectPropertyForPlan("p-demo-2"); runCurrent()
        first.selectPropertyForPlan("p-demo-1"); runCurrent()
        first.viewModelScope.cancel()
        val restored = vm(handle)
        assertTrue(restored.uiState.value.propertyChecksResetPending)
        assertTrue(restored.uiState.value.checkItems.none { it })
        assertTrue(factory.remote.sent.contains(DomainAction.SetChecks(false, "p-demo-1")))
        factory.remote.pushChecks(false); runCurrent()
        assertEquals(false, restored.uiState.value.propertyChecksResetPending)
    }

    @Test fun `campos invalidos no envian guardado`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertTrue(vm.savePropertyFromSheet(null, "X", "Calle 123", "Living", 1).contains("Nombre"))
        assertTrue(vm.savePropertyFromSheet(null, "Casa", "", "Living", 1).contains("Dirección"))
        assertTrue(vm.savePropertyFromSheet(null, "Casa", "Calle 123", "Inventado", 1).contains("plano"))
        assertTrue(vm.savePropertyFromSheet(null, "Casa", "Calle 123", "", 0).contains("ambientes"))
        assertTrue(factory.remote.sent.isEmpty())
    }

    @Test fun `cache y proceso restaurado no heredan comprobaciones de otra vivienda`() = runTest(dispatcher) {
        factory.remote.checks = true
        factory.remote.source = DataSource.Cache
        val vm = vm(SavedStateHandle(mapOf("selected_property" to "p-demo-2")))
        vm.connect("http://robot:8000"); runCurrent()
        assertTrue(vm.uiState.value.checkItems.none { it })
        vm.reconnect(); runCurrent()
        assertTrue(vm.uiState.value.checkItems.none { it })
    }

    @Test fun `guardar mantiene identidad y devuelve fallos reales sin cerrar hoja`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        val prop = vm.uiState.value.selectedProperty!!
        vm.openEditPropertySheet(prop)
        factory.remote.failNext = java.io.IOException("SECRET", httpFailure(409))
        val error = vm.savePropertyFromSheet(prop, prop.name, prop.address, prop.rooms.joinToString("\n"), prop.rooms.size)
        runCurrent()
        assertTrue(error.contains("estado") && !error.contains("SECRET"))
        assertEquals(PropertySheetMode.Edit, vm.uiState.value.propertySheetMode)
        assertEquals("", vm.savePropertyFromSheet(prop, prop.name, prop.address, prop.rooms.joinToString("\n"), prop.rooms.size))
        runCurrent()
        assertEquals(prop.id, factory.remote.sent.filterIsInstance<DomainAction.SaveProperty>().last().property.id)
    }

    @Test fun `el checklist refleja lo que tiene el backend`() = runTest(dispatcher) {
        factory.remote.checks = true // el servidor ya tenía las comprobaciones hechas (reconexión o proceso nuevo)
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertTrue(vm.uiState.value.checkItems.all { it })

        factory.remote.pushChecks(false) // el servidor las reinició (terminó la inspección)
        runCurrent()
        assertTrue(vm.uiState.value.checkItems.none { it })
    }

    @Test fun `el motivo del servidor no queda con doble punto`() {
        val msg = HabitatViewModel.describeFailure(DomainAction.SimulateFall, IllegalStateException("HTTP 403: deshabilitadas."))
        assertTrue(msg, !msg.contains(".."))
    }

    @Test fun `la pantalla se restaura con SavedStateHandle al recrear el ViewModel`() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = vm(handle)
        first.connect("http://robot:8000"); runCurrent()
        first.navigate(Screen.History)
        first.viewModelScope.cancel()

        val restored = vm(handle)
        assertEquals(Screen.History, restored.uiState.value.screen)
        assertTrue(restored.uiState.value.connected) // la conexión del proceso sigue abierta
        assertEquals(1, factory.remote.starts)

        // Proceso nuevo: la pantalla guardada se lee, pero la conexión arranca cerrada y no se reabre sola.
        val afterProcessDeath = vm(handle, newConnection())
        assertEquals(Screen.History, afterProcessDeath.uiState.value.screen)
        assertTrue(!afterProcessDeath.uiState.value.connected && afterProcessDeath.uiState.value.discovering)
        assertEquals(1, factory.remote.starts)
    }

    @Test fun `una apertura fallida cierra la conexion anterior y un ViewModel nuevo la ve desconectada`() = runTest(dispatcher) {
        factory.remote.source = DataSource.Cache
        val first = vm()
        first.connect("http://robot:8000"); runCurrent()
        factory.remote.startError = java.net.ConnectException("Connection refused")
        first.reconnect(); runCurrent()
        assertTrue(!first.uiState.value.connected)
        first.viewModelScope.cancel()
        assertTrue(!connection.state.value.connected && connection.state.value.snapshot == null)
        assertTrue(factory.remote.closes > 0)
        val recreated = vm()
        assertTrue(!recreated.uiState.value.connected)
    }

    @Test fun `la url del backend se recuerda entre sesiones`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertEquals("http://robot:8000", settings.url.value)
    }

    @Test fun `sin conexion muestra los datos guardados y avisa que son guardados`() = runTest(dispatcher) {
        factory.remote.source = DataSource.Cache
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertTrue(vm.uiState.value.connected)
        assertEquals(DataSource.Cache, vm.uiState.value.dataSource)
    }

    @Test fun `si no hay servidor ni datos guardados explica por que no conecta`() = runTest(dispatcher) {
        factory.remote.startError = java.net.ConnectException("Connection refused")
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertTrue(!vm.uiState.value.connected && vm.uiState.value.connectError.contains("conexión"))
    }
}

class FakeRepository : HabitatRepository {
    private val flow = MutableStateFlow<RepoSnapshot?>(null)
    override val snapshots: StateFlow<RepoSnapshot?> = flow
    var source = DataSource.Live
    var startError: Throwable? = null
    var failNext: Throwable? = null
    var available: List<String>? = null
    var testActions = true
    var checks = false
    /** Alertas que el backend ya tiene al conectar; null = las del estado de demo. */
    var initialAlerts: List<AlertItem>? = null
    fun pushAlert(alert: AlertItem) {
        pushAlerts(flow.value!!.state.alerts + alert)
    }
    fun pushAlerts(alerts: List<AlertItem>) {
        flow.value = flow.value!!.let { it.copy(state = it.state.copy(alerts = alerts)) }
    }
    fun pushActiveMission(stuck: Boolean = false) {
        flow.value = flow.value!!.let { snap ->
            val property = snap.state.properties.first()
            val mission = Mission(
                "m-activa", property, Scenario.Normal, if (stuck) MissionStatus.Stuck else MissionStatus.Running,
                property.route.associateWith { RoomResult(blocked = stuck) }, 0, 1_000L,
            )
            snap.copy(state = snap.state.copy(missions = snap.state.missions + mission, robot = RobotState.Busy))
        }
    }
    fun pushMissionStatus(status: MissionStatus) {
        flow.value = flow.value!!.let { snap ->
            snap.copy(state = snap.state.copy(missions = snap.state.missions.map {
                if (it.id == "m-activa") it.copy(status = status) else it
            }))
        }
    }
    fun pushLink(link: Boolean) {
        flow.value = flow.value!!.let { it.copy(state = it.state.copy(link = link)) }
    }
    fun clearActiveMission() {
        flow.value = flow.value!!.let { snap ->
            snap.copy(state = snap.state.copy(missions = snap.state.missions.filter { it.id != "m-activa" }, robot = RobotState.Ready))
        }
    }
    fun pushChecks(value: Boolean, propertyId: String? = "p-demo-1") {
        flow.value = flow.value!!.let { it.copy(state = it.state.copy(checks = value, checksPropertyId = propertyId)) }
    }
    val sent = mutableListOf<DomainAction>()

    var starts = 0
    override suspend fun start(): Result<DataSource> {
        starts++
        startError?.let { return Result.failure(it) }
        val base = MockData.createDemoState(1_000L)
        flow.value = RepoSnapshot(
            base.copy(availableRooms = available, checks = checks, checksPropertyId = base.properties.first().id, alerts = initialAlerts ?: base.alerts),
            1_000L, source, testActions = testActions,
        )
        return Result.success(source)
    }

    override suspend fun dispatch(action: DomainAction): Result<Unit> {
        failNext?.let { failNext = null; return Result.failure(it) }
        sent += action
        return Result.success(Unit)
    }

    var closes = 0
    override fun close() { closes++ }
}

class FakeFactory : RepositoryFactory {
    val remote = FakeRepository()
    val demo = FakeRepository()
    var lastRemoteUrl: String? = null
    var lastOperator: String? = null
    var lastCode: String? = null
    var lastDevice: String? = null
    var creationFailure: Throwable? = null
    override fun demo(operator: String): HabitatRepository = demo.also { lastOperator = operator }
    override fun remote(baseUrl: String, operator: String, pairingCode: String?, deviceId: String): HabitatRepository =
        remote.also { creationFailure?.let { throw it }; lastRemoteUrl = baseUrl; lastOperator = operator; lastCode = pairingCode; lastDevice = deviceId }
}

class FakeSettings : SettingsStore {
    val url = MutableStateFlow("")
    val name = MutableStateFlow("Martina") // la mayoría de los tests ya tienen un operador guardado
    val code = MutableStateFlow("")
    val promptDone = MutableStateFlow(false)
    override val serverUrl = url
    override val operatorName = name
    override val pairingCode = code
    override suspend fun saveServerUrl(url: String) { this.url.value = url }
    override suspend fun saveOperatorName(name: String) { this.name.value = name }
    override suspend fun savePairingCode(code: String) { this.code.value = code }
    override val notificationsPromptDone = promptDone
    override suspend fun saveNotificationsPromptDone() { promptDone.value = true }
    val device = "telefono-falso-0001"
    val deviceReads = mutableListOf<String>()
    override suspend fun deviceId(): String = device.also { deviceReads += it }
}

class FakeNotifier : AlertNotifier {
    val notified = mutableListOf<AlertItem>()
    override fun notifyCritical(alert: AlertItem) { notified += alert }
}

class FakeDiscovery : RobotDiscovery {
    val robots = MutableStateFlow<List<DiscoveredRobot>>(emptyList())
    override fun discover() = robots
}
