package ar.habitat.data.remote

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ProbeRobotDiscoveryTest {
    private val server = MockWebServer()

    @Before fun setUp() = server.start()
    @After fun tearDown() = server.shutdown()

    private fun url() = server.url("/").toString().trimEnd('/')

    @Test fun `encuentra un backend de Habitat en una direccion conocida`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"ok":true,"robotAdapter":"mujoco:depto_2_ambientes","testActions":true}"""))
        val discovery = ProbeRobotDiscovery(HabitatNetwork(), candidates = flowOf(listOf(url())), everyMs = 60_000)
        val found = discovery.discover().first { it.isNotEmpty() }
        assertEquals(url(), found.single().url)
        assertEquals("mujoco:depto_2_ambientes", found.single().robot)
    }

    @Test fun `una direccion que no responde no aparece y no rompe la busqueda`() = runBlocking {
        val muerta = "http://127.0.0.1:1" // puerto cerrado: falla al instante
        server.enqueue(MockResponse().setBody("""{"ok":true,"robotAdapter":"simulado","testActions":false}"""))
        val discovery = ProbeRobotDiscovery(HabitatNetwork(), candidates = flowOf(listOf(muerta, url())), everyMs = 60_000)
        val found = discovery.discover().first { it.isNotEmpty() }
        assertEquals(listOf(url()), found.map { it.url })
    }

    @Test fun `algo que responde pero no es Habitat no cuenta como robot`() = runBlocking {
        server.enqueue(MockResponse().setBody("<html>router</html>"))
        val discovery = ProbeRobotDiscovery(HabitatNetwork(), candidates = flowOf(listOf(url())), everyMs = 60_000)
        assertTrue(discovery.discover().first().isEmpty())
    }

    @Test fun `combina lo que encuentran mDNS y el sondeo sin repetir direcciones`() = runBlocking {
        val a = DiscoveredRobot("Habitat · notebook", "http://192.168.0.15:8000", "mujoco")
        val b = DiscoveredRobot("PC del emulador", "http://10.0.2.2:8000", "mujoco")
        val combined = CombinedRobotDiscovery(
            object : RobotDiscovery { override fun discover() = flowOf(listOf(a)) },
            object : RobotDiscovery { override fun discover() = flowOf(listOf(b, a.copy(name = "duplicado"))) },
        )
        val found = combined.discover().first { it.size == 2 }
        assertEquals(listOf(a.url, b.url), found.map { it.url })
    }
}
