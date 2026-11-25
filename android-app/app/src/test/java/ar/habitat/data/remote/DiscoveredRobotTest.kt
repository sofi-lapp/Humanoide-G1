package ar.habitat.data.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class DiscoveredRobotTest {
    @Test fun `arma la direccion del backend con lo que anuncia la red`() {
        val robot = discoveredRobot("Habitat · notebook-santi", "192.168.0.15", 8000, mapOf("robot" to "mujoco:depto_2_ambientes"))
        assertEquals("http://192.168.0.15:8000", robot.url)
        assertEquals("Habitat · notebook-santi", robot.name)
        assertEquals("mujoco:depto_2_ambientes", robot.robot)
    }

    @Test fun `IPv6 va entre corchetes`() {
        assertEquals("http://[fe80::1]:8000", discoveredRobot("x", "fe80::1", 8000, emptyMap()).url)
    }
}
