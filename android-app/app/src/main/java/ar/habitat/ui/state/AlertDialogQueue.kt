package ar.habitat.ui.state

import ar.habitat.model.AlertItem
import ar.habitat.model.AlertSeverity

/** Identity and arrival order only; timing and modal ownership belong to the ViewModel. */
internal class AlertDialogQueue(restoredIds: List<String> = emptyList()) {
    private val seen = mutableSetOf<String>()
    private val pending = restoredIds.distinct().toMutableList()
    val pendingIds: List<String> get() = pending.toList()

    fun reconcile(alerts: List<AlertItem>, baseline: Boolean = false) {
        val eligible = alerts.filter { it.active && !it.acknowledged }.mapTo(mutableSetOf()) { it.id }
        pending.retainAll(eligible)
        // Domain and wire histories append alerts. Presentation's severity/date sort is not arrival order.
        alerts.forEach { alert ->
            if (seen.add(alert.id) && !baseline && alert.id in eligible && alert.id !in pending) pending += alert.id
        }
    }

    fun next(alerts: List<AlertItem>): AlertItem? {
        reconcile(alerts)
        val byId = alerts.associateBy { it.id }
        val id = pending.minByOrNull { if (byId[it]?.severity == AlertSeverity.Critical) 0 else 1 } ?: return null
        pending.remove(id)
        return byId[id]
    }
}
