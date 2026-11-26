package ar.habitat.ui.state

import ar.habitat.model.AlertItem
import ar.habitat.model.AlertSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlertDialogQueueTest {
    private fun alert(id: String, severity: AlertSeverity = AlertSeverity.Critical) =
        AlertItem(id, id, severity, active = true, acknowledged = false, occurredAtMs = 1L)

    @Test fun `batch uses append arrival order within severity not display order`() {
        val queue = AlertDialogQueue()
        val batch = listOf(alert("w1", AlertSeverity.Warning), alert("c1"), alert("w2", AlertSeverity.Warning), alert("c2"))
        queue.reconcile(batch)
        assertEquals("c1", queue.next(batch)?.id)
        assertEquals("c2", queue.next(batch.reversed())?.id)
        assertEquals("w1", queue.next(batch.map { it.copy(occurredAtMs = 999L) })?.id)
        assertEquals("w2", queue.next(batch)?.id)
        assertNull(queue.next(batch))
    }

    @Test fun `baseline is not new but restored eligible IDs preserve first arrival`() {
        val queue = AlertDialogQueue(listOf("second", "first", "stale", "ack", "inactive", "second"))
        val baseline = listOf(alert("first"), alert("second"), alert("historical"),
            alert("ack").copy(acknowledged = true), alert("inactive").copy(active = false))
        queue.reconcile(baseline, baseline = true)
        assertEquals(listOf("second", "first"), queue.pendingIds)
        assertEquals("second", queue.next(baseline)?.id)
        assertEquals("first", queue.next(baseline)?.id)
        assertNull(queue.next(baseline))
    }

    @Test fun `seen IDs never repeat even after absence acknowledgment or timestamp changes`() {
        val queue = AlertDialogQueue()
        val first = alert("one")
        queue.reconcile(listOf(first))
        assertEquals("one", queue.next(listOf(first))?.id)
        queue.reconcile(emptyList())
        queue.reconcile(listOf(first.copy(acknowledged = true)))
        assertNull(queue.next(listOf(first.copy(occurredAtMs = 999L))))
        queue.reconcile(listOf(alert("replacement")))
        assertEquals("replacement", queue.next(listOf(alert("replacement")))?.id)
    }
}
