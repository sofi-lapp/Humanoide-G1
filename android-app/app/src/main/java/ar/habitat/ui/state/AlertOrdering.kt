package ar.habitat.ui.state

import ar.habitat.model.AlertItem
import ar.habitat.model.AlertSeverity

// Prioridad de alarmas: críticas activas, luego advertencias activas y al final el resto
private fun AlertItem.priority(): Int = when {
    active && severity == AlertSeverity.Critical -> 0
    active -> 1
    else -> 2
}

// Orden de la lista de alertas: por prioridad y, dentro de cada grupo, la más reciente primero
fun orderAlertsForDisplay(alerts: List<AlertItem>): List<AlertItem> =
    alerts.sortedWith(compareBy<AlertItem> { it.priority() }.thenByDescending { it.occurredAtMs })
