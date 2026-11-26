package ar.habitat.data.repository

import ar.habitat.data.remote.HabitatNetwork
import ar.habitat.data.remote.Snapshot
import ar.habitat.data.remote.TelemetrySource
import ar.habitat.domain.DomainAction
import ar.habitat.model.Command
import ar.habitat.model.CommandArgs
import ar.habitat.model.MissionStatus
import ar.habitat.model.RobotState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteHabitatRepositoryTest {
    private val server = MockWebServer()
    private val snapshotJson = javaClass.classLoader!!.getResource("snapshot.json")!!.readText()
    private val telemetry = FakeTelemetry()

    @Before fun setUp() = server.start()
    @After fun tearDown() = server.shutdown()

    private fun TestScope.repo(cache: FakeCache = FakeCache()) = RemoteHabitatRepository(
        baseUrl = server.url("/").toString(),
        operator = "Martina",
        deviceId = "telefono-de-martina",
        service = HabitatNetwork().service(server.url("/").toString()),
        telemetry = telemetry,
        cache = cache,
        scope = backgroundScope,
        clock = { 1_000L },
    )

    /** Lo primero que hace `start()`: abrir la sesión del operador. */
    private fun enqueueSession(token: String = "tok-123") =
        server.enqueue(MockResponse().setBody("""{"token":"$token","operator":"Martina"}"""))

    @Test fun `payload viejo sin identidad se lee sin habilitar comprobaciones`() {
        val adapter = HabitatNetwork().snapshotAdapter
        val legacy = snapshotJson.replace(Regex("\"checks\"\\s*:\\s*(true|false)"), "\"checks\":true")
        val restored = adapter.fromJson(legacy)!!
        assertTrue(!restored.state.checks)
        val bound = restored.copy(state = restored.state.copy(checks = true, checksPropertyId = restored.state.properties.first().id))
        assertTrue(adapter.fromJson(adapter.toJson(bound))!!.state.checks)
        val invalid = adapter.toJson(bound).replace(Regex("\"checksPropertyId\":\"[^\"]*\""), "\"checksPropertyId\":\"missing\"")
        assertTrue(!adapter.fromJson(invalid)!!.state.checks)
    }

    @Test fun `abre la sesion del operador antes de pedir el estado`() = runTest(UnconfinedTestDispatcher()) {
        enqueueSession()
        server.enqueue(MockResponse().setBody(snapshotJson))
        assertEquals(DataSource.Live, repo().start().getOrThrow())
        val session = server.takeRequest()
        assertEquals("/api/session", session.path)
        assertEquals("POST", session.method)
        val body = session.body.readUtf8()
        assertTrue(body.contains("\"operator\":\"Martina\""))
        // La sesión es de este teléfono: el nombre es público y no alcanza para reabrirla.
        assertTrue(body, body.contains("\"deviceId\":\"telefono-de-martina\""))
        assertEquals("/api/state", server.takeRequest().path)
        yield()
        assertEquals("tok-123", telemetry.lastToken) // la telemetría del operador cuenta como su presencia
    }

    @Test fun `las ordenes viajan con el token de la sesion`() = runTest(UnconfinedTestDispatcher()) {
        enqueueSession("tok-abc")
        server.enqueue(MockResponse().setBody(snapshotJson))
        val repo = repo()
        repo.start()
        server.enqueue(MockResponse().setBody(snapshotJson))
        assertTrue(repo.dispatch(DomainAction.SetChecks(true, "p-demo-1")).isSuccess)
        server.takeRequest(); server.takeRequest()
        val sent = server.takeRequest()
        assertEquals("/api/actions", sent.path)
        assertEquals("tok-abc", sent.getHeader("X-Habitat-Session"))
        assertTrue(sent.body.readUtf8().contains("\"propertyId\":\"p-demo-1\""))
    }

    @Test fun `si otro operador tiene el robot falla con el motivo y no muestra lo guardado`() = runTest(UnconfinedTestDispatcher()) {
        val detail = "El robot lo está operando Lucas desde otro dispositivo."
        server.enqueue(MockResponse().setResponseCode(409).setBody("""{"detail":"$detail"}"""))
        val cache = FakeCache(CachedHistory(emptyList(), emptyList(), 50, RobotState.Ready, 1L))
        val result = repo(cache).start()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains(detail))
        assertEquals(1, server.requestCount) // ni estado ni telemetría: este teléfono no opera
    }

    @Test fun `parsea el contrato real del backend`() = runTest(UnconfinedTestDispatcher()) {
        enqueueSession()
        server.enqueue(MockResponse().setBody(snapshotJson.replaceFirst("{", "{\"operator\": \"Martina\",")))
        val repo = repo()
        assertEquals(DataSource.Live, repo.start().getOrThrow())
        val state = repo.snapshots.value!!.state
        assertEquals(5, state.properties.size)
        assertEquals(MissionStatus.Completed, state.missions.first().status)
        assertEquals("Martina", repo.snapshots.value!!.operator)
    }

    @Test fun `sabe si el backend tiene habilitadas las acciones de prueba`() = runTest(UnconfinedTestDispatcher()) {
        enqueueSession()
        server.enqueue(MockResponse().setBody(snapshotJson.replaceFirst("{", "{\"testActions\": false,")))
        val repo = repo()
        repo.start()
        assertEquals(false, repo.snapshots.value!!.testActions)
    }

    @Test fun `guarda propiedades e inspecciones terminadas para verlas sin conexion`() = runTest(UnconfinedTestDispatcher()) {
        enqueueSession()
        server.enqueue(MockResponse().setBody(snapshotJson))
        val cache = FakeCache()
        repo(cache).start()
        assertEquals(5, cache.stored!!.properties.size)
        assertTrue(cache.stored!!.missions.all { it.status.isTerminal })
    }

    @Test fun `sin servidor muestra lo guardado y lo marca como cache`() = runTest(UnconfinedTestDispatcher()) {
        enqueueSession()
        server.enqueue(MockResponse().setBody(snapshotJson))
        val cache = FakeCache()
        repo(cache).start()
        server.shutdown()
        val offline = repo(cache)
        assertEquals(DataSource.Cache, offline.start().getOrThrow())
        val shown = offline.snapshots.value!!
        assertEquals(DataSource.Cache, shown.source)
        assertEquals(5, shown.state.properties.size)
        assertEquals(false, shown.state.link) // sin enlace: la interfaz deshabilita todos los comandos
        // Sin conexión se muestra el último dato conocido del robot (con «Sin enlace»), nunca un valor por defecto.
        assertEquals(72, shown.state.battery)
        assertEquals(RobotState.Ready, shown.state.robot)
    }

    @Test fun `sin servidor ni datos guardados falla con un motivo`() = runTest(UnconfinedTestDispatcher()) {
        server.shutdown()
        assertTrue(repo().start().isFailure)
    }

    @Test fun `una orden rechazada vuelve como error con el detalle del servidor`() = runTest(UnconfinedTestDispatcher()) {
        enqueueSession()
        server.enqueue(MockResponse().setBody(snapshotJson))
        val repo = repo()
        repo.start()
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"detail":"Las acciones del simulador de pruebas están deshabilitadas."}"""))
        val result = repo.dispatch(DomainAction.SimulateFall)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("deshabilitadas"))
    }

    @Test fun `una orden aceptada publica el estado que devuelve el servidor`() = runTest(UnconfinedTestDispatcher()) {
        enqueueSession()
        server.enqueue(MockResponse().setBody(snapshotJson))
        val repo = repo()
        repo.start()
        server.enqueue(MockResponse().setBody(snapshotJson))
        assertTrue(repo.dispatch(DomainAction.SendCommand(Command.C02, CommandArgs())).isSuccess)
        repeat(2) { server.takeRequest() } // sesión y estado
        val sent = server.takeRequest()
        assertEquals("/api/actions", sent.path)
        assertTrue(sent.body.readUtf8().contains("\"command\":\"C02\""))
    }

    @Test fun `la telemetria por websocket actualiza el estado`() = runTest(UnconfinedTestDispatcher()) {
        enqueueSession()
        server.enqueue(MockResponse().setBody(snapshotJson))
        val repo = repo()
        repo.start()
        val pushed = HabitatNetwork().snapshotAdapter.fromJson(snapshotJson)!!.let { it.copy(state = it.state.copy(battery = 7)) }
        // Con UnconfinedTestDispatcher, un launch anidado arranca recién cuando la corrutina del test se suspende.
        yield()
        assertEquals("el repositorio tiene que estar escuchando el WebSocket", 1, telemetry.flow.subscriptionCount.value)
        telemetry.flow.emit(pushed)
        runCurrent() // el colector procesa el valor en el próximo paso del scheduler
        assertEquals(7, repo.snapshots.value!!.state.battery)
    }
}

class FakeTelemetry : TelemetrySource {
    val flow = MutableSharedFlow<Snapshot>()
    var lastToken: String? = null
    override fun open(baseUrl: String, token: String?): Flow<Snapshot> = flow.also { lastToken = token }
}
