package ar.habitat.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerUrlTest {
    @Test fun `acepta direcciones con o sin esquema y quita la barra final`() {
        assertEquals("http://10.0.2.2:8000", HabitatNetwork.validUrl("10.0.2.2:8000"))
        assertEquals("http://192.168.0.10:8000", HabitatNetwork.validUrl("  http://192.168.0.10:8000/ "))
        assertEquals("https://robot.example.com", HabitatNetwork.validUrl("https://robot.example.com"))
    }

    @Test fun `rechaza lo que Retrofit no puede usar en vez de tirar la app`() {
        assertNull(HabitatNetwork.validUrl(""))
        assertNull(HabitatNetwork.validUrl("hola mundo"))
        assertNull(HabitatNetwork.validUrl("http://"))
        assertNull(HabitatNetwork.validUrl("ftp://robot:21"))
    }
}
