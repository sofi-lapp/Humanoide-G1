package ar.habitat.ui.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class InspectionMonitoringTest {
    private val starts = mutableListOf<Long>()
    private var stops = 0
    private val lifecycle = MonitoringLifecycle(start = { starts += it }, stop = { stops++ })

    @Test fun `service-only destruction permits next active snapshot to request monitoring again`() {
        lifecycle.setActive(true)
        lifecycle.serviceDestroyed(starts.single())
        assertEquals(1, starts.size) // acknowledgement itself must never restart a service
        lifecycle.setActive(true)
        assertEquals(2, starts.size)
    }

    @Test fun `repeated snapshots share one service request`() {
        repeat(10) { lifecycle.setActive(true) }
        assertEquals(1, starts.size)
    }

    @Test fun `synchronous failed start does not latch and next snapshot retries`() {
        var attempts = 0
        val failing = MonitoringLifecycle(start = {
            attempts++
            if (attempts == 1) throw SecurityException("foreground start denied")
        }, stop = {})
        assertThrows(SecurityException::class.java) { failing.setActive(true) }
        failing.setActive(true)
        failing.setActive(true)
        assertEquals(2, attempts)
    }

    @Test fun `asynchronous promotion failure is surfaced then allows a later snapshot retry`() {
        lifecycle.setActive(true)
        val id = starts.single()
        lifecycle.serviceStartFailed(id, SecurityException("promotion denied"))
        lifecycle.serviceDestroyed(id)
        assertEquals(1, starts.size)
        assertThrows(SecurityException::class.java) { lifecycle.setActive(true) }
        lifecycle.setActive(true)
        assertEquals(2, starts.size)
    }

    @Test fun `terminal snapshot and delayed destruction never restart monitoring`() {
        lifecycle.setActive(true)
        val id = starts.single()
        lifecycle.setActive(false)
        lifecycle.serviceDestroyed(id)
        repeat(10) { lifecycle.setActive(false) }
        assertEquals(1, starts.size)
        assertEquals(1, stops)
    }

    @Test fun `late callbacks from old request cannot invalidate new mission monitoring`() {
        lifecycle.setActive(true)
        val old = starts.single()
        lifecycle.setActive(false)
        lifecycle.setActive(true)
        lifecycle.serviceDestroyed(old)
        lifecycle.serviceStartFailed(old, SecurityException("old failure"))
        lifecycle.setActive(true)
        assertEquals(2, starts.size)
    }

    @Test fun `failure followed by terminal state does not throw or retry`() {
        lifecycle.setActive(true)
        val id = starts.single()
        lifecycle.serviceStartFailed(id, SecurityException("promotion denied"))
        lifecycle.setActive(false)
        lifecycle.serviceDestroyed(id)
        lifecycle.setActive(false)
        assertEquals(1, starts.size)
    }
}
