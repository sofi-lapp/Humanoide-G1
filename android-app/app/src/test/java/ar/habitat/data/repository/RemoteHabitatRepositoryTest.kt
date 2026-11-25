package ar.habitat.data.repository

import ar.habitat.data.remote.HabitatNetwork
import ar.habitat.data.remote.Snapshot
import ar.habitat.data.remote.TelemetrySource
import ar.habitat.domain.DomainAction
import ar.habitat.model.Command
import ar.habitat.model.CommandArgs
import ar.habitat.model.MissionStatus
import ar.habitat.model.RobotState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.yield
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RemoteHabitatRepositoryTest {
    private val server = MockWebServer()
    private val snapshotJson = javaClass.classLoader!!.getResource("snapshot.json")!!.readText()
    private val telemetry = FakeTelemetry()

    @Before fun setUp() = server.start()
    @After fun tearDown() = server.shutdown()

    private fun TestScope.repo(cache: FakeCache = FakeCache()) = RemoteHabitatRepository(
        baseUrl = server.url("/").toString(),
        service = HabitatNetwork().service(server.url("/").toString()),
        telemetry = telemetry,
        cache = cache,
        scope = backgroundScope,
        clock = { 1_000L },
    )

    @Test fun `parsea el contrato real del backend`() = runTest(UnconfinedTestDispatcher()) {
        server.enqueue(MockResponse().setBody(snapshotJson))
        val repo = repo()
        assertEquals(DataSource.Live, repo.start().getOrThrow())
        val state = repo.snapshots.value!!.state
        assertEquals(5, state.properties.size)
        assertEquals(MissionStatus.Completed, state.missions.first().status)
        assertEquals("mujoco:depto_4_ambientes", repo.snapshots.value!!.robotAdapter)
    }

    @Test fun `sabe si el backend tiene habilitadas las acciones de prueba`() = runTest(UnconfinedTestDispatcher()) {
        server.enqueue(MockResponse().setBody(snapshotJson.replaceFirst("{", "{\"testActions\": false,")))
        val repo = repo()
        repo.start()
        assertEquals(false, repo.snapshots.value!!.testActions)
    }

    @Test fun `guarda propiedades e inspecciones terminadas para verlas sin conexion`() = runTest(UnconfinedTestDispatcher()) {
        server.enqueue(MockResponse().setBody(snapshotJson))
        val cache = FakeCache()
        repo(cache).start()
        assertEquals(5, cache.stored!!.properties.size)
        assertTrue(cache.stored!!.missions.all { it.status.isTerminal })
    }

    @Test fun `sin servidor muestra lo guardado y lo marca como cache`() = runTest(UnconfinedTestDispatcher()) {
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
        server.enqueue(MockResponse().setBody(snapshotJson))
        val repo = repo()
        repo.start()
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"detail":"Las acciones del simulador de pruebas están deshabilitadas."}"""))
        val result = repo.dispatch(DomainAction.SimulateFall)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("deshabilitadas"))
    }

    @Test fun `una orden aceptada publica el estado que devuelve el servidor`() = runTest(UnconfinedTestDispatcher()) {
        server.enqueue(MockResponse().setBody(snapshotJson))
        val repo = repo()
        repo.start()
        server.enqueue(MockResponse().setBody(snapshotJson))
        assertTrue(repo.dispatch(DomainAction.SendCommand(Command.C02, CommandArgs())).isSuccess)
        val sent = server.takeRequest().let { server.takeRequest() }
        assertEquals("/api/actions", sent.path)
        assertTrue(sent.body.readUtf8().contains("\"command\":\"C02\""))
    }

    @Test fun `la telemetria por websocket actualiza el estado`() = runTest(UnconfinedTestDispatcher()) {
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
    override fun open(baseUrl: String): Flow<Snapshot> = flow
}
