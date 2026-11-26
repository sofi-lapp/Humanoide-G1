package ar.habitat.ui.state

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import ar.habitat.data.MockData
import ar.habitat.data.remote.DiscoveredRobot
import ar.habitat.data.remote.RobotDiscovery
import ar.habitat.data.repository.DataSource
import ar.habitat.data.repository.HabitatRepository
import ar.habitat.data.repository.RepoSnapshot
import ar.habitat.data.repository.RepositoryFactory
import ar.habitat.data.repository.SettingsStore
import ar.habitat.data.repository.AlertNotifier
import ar.habitat.domain.DomainAction
import ar.habitat.model.AlertItem
import ar.habitat.model.AlertSeverity
import ar.habitat.model.Command
import ar.habitat.model.CommandArgs
import ar.habitat.model.Screen
import ar.habitat.model.TelemetryFreshness
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HabitatViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val settings = FakeSettings()
    private val factory = FakeFactory()

    private val discovery = FakeDiscovery()
    private val notifier = FakeNotifier()

    private fun TestScope.vm(handle: SavedStateHandle = SavedStateHandle()) =
        HabitatViewModel(handle, factory, settings, discovery, notifier, uiClockMs = 0).also { runCurrent() }

    private fun alert(id: String, severity: AlertSeverity = AlertSeverity.Critical, acknowledged: Boolean = false) =
        AlertItem(id, "Alerta $id", severity, acknowledged = acknowledged, active = true, occurredAtMs = 2_000L)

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

    @Test fun `el nombre guardado precarga la conexion`() = runTest(dispatcher) {
        settings.name.value = "Martina"
        val vm = vm()
        assertEquals("Martina", vm.uiState.value.operatorName)
        vm.connect("http://robot:8000"); runCurrent()
        assertEquals("Martina", factory.lastOperator)
    }

    @Test fun `si otro operador tiene el robot se explica al conectar`() = runTest(dispatcher) {
        factory.remote.startError = "HTTP 409: El robot lo está operando Lucas desde otro dispositivo."
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertTrue(!vm.uiState.value.connected && vm.uiState.value.connectError.contains("Lucas"))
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
        factory.remote.failNext = "HTTP 503"
        vm.dispatchDomain(DomainAction.SendCommand(Command.C06, CommandArgs(confirmed = true))); runCurrent()
        val error = vm.uiState.value.actionError
        assertNotNull(error)
        assertTrue(error!!.contains(Command.C06.label) && error.contains("HTTP 503"))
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
        val vm = HabitatViewModel(SavedStateHandle(), factory, settings, discovery, notifier, uiClockMs = 500, clock = { base + testScheduler.currentTime })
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

    @Test fun `una direccion invalida se explica y no tira la app`() = runTest(dispatcher) {
        val vm = vm()
        vm.connect("hola mundo"); runCurrent()
        val state = vm.uiState.value
        assertTrue(!state.connected && !state.connecting)
        assertTrue(state.connectError, state.connectError.contains("hola mundo") && state.connectError.contains("http://"))
        assertEquals(null, factory.lastRemoteUrl) // ni siquiera se intentó crear el cliente de red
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

    @Test fun `la pantalla y el modo sobreviven a que Android mate el proceso`() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = vm(handle)
        first.connect("http://robot:8000"); runCurrent()
        first.navigate(Screen.History)

        val restored = vm(handle)
        assertEquals(Screen.History, restored.uiState.value.screen)
        assertTrue(restored.uiState.value.connected)
        assertEquals("http://robot:8000", factory.lastRemoteUrl)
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
        factory.remote.startError = "Connection refused"
        val vm = vm()
        vm.connect("http://robot:8000"); runCurrent()
        assertTrue(!vm.uiState.value.connected && vm.uiState.value.connectError.contains("Connection refused"))
    }
}

class FakeRepository : HabitatRepository {
    private val flow = MutableStateFlow<RepoSnapshot?>(null)
    override val snapshots: StateFlow<RepoSnapshot?> = flow
    var source = DataSource.Live
    var startError: String? = null
    var failNext: String? = null
    var available: List<String>? = null
    var testActions = true
    var checks = false
    /** Alertas que el backend ya tiene al conectar; null = las del estado de demo. */
    var initialAlerts: List<AlertItem>? = null
    fun pushAlert(alert: AlertItem) {
        flow.value = flow.value!!.let { it.copy(state = it.state.copy(alerts = it.state.alerts + alert)) }
    }
    fun pushChecks(value: Boolean) {
        flow.value = flow.value!!.let { it.copy(state = it.state.copy(checks = value)) }
    }
    val sent = mutableListOf<DomainAction>()

    override suspend fun start(): Result<DataSource> {
        startError?.let { return Result.failure(IllegalStateException(it)) }
        val base = MockData.createDemoState(1_000L)
        flow.value = RepoSnapshot(
            base.copy(availableRooms = available, checks = checks, alerts = initialAlerts ?: base.alerts),
            1_000L, source, testActions = testActions,
        )
        return Result.success(source)
    }

    override suspend fun dispatch(action: DomainAction): Result<Unit> {
        failNext?.let { failNext = null; return Result.failure(IllegalStateException(it)) }
        sent += action
        return Result.success(Unit)
    }

    override fun close() = Unit
}

class FakeFactory : RepositoryFactory {
    val remote = FakeRepository()
    val demo = FakeRepository()
    var lastRemoteUrl: String? = null
    var lastOperator: String? = null
    var lastCode: String? = null
    override fun demo(operator: String): HabitatRepository = demo.also { lastOperator = operator }
    override fun remote(baseUrl: String, operator: String, pairingCode: String?): HabitatRepository =
        remote.also { lastRemoteUrl = baseUrl; lastOperator = operator; lastCode = pairingCode }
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
}

class FakeNotifier : AlertNotifier {
    val notified = mutableListOf<AlertItem>()
    override fun notifyCritical(alert: AlertItem) { notified += alert }
}

class FakeDiscovery : RobotDiscovery {
    val robots = MutableStateFlow<List<DiscoveredRobot>>(emptyList())
    override fun discover() = robots
}
