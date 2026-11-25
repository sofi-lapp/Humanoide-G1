package ar.habitat.ui.state

import ar.habitat.model.AlertItem
import ar.habitat.model.AlertSeverity
import org.junit.Assert.assertEquals
import org.junit.Test

class AlertOrderingTest {

    private fun alert(id: String, severity: AlertSeverity, active: Boolean, at: Long) = AlertItem(
        id = id,
        text = id,
        severity = severity,
        acknowledged = !active,
        active = active,
        occurredAtMs = at,
    )

    @Test
    fun criticasActivasPrimeroLuegoAdvertenciasActivasYDespuesElResto() {
        val alerts = listOf(
            alert("viejaResuelta", AlertSeverity.Critical, active = false, at = 100),
            alert("advActivaVieja", AlertSeverity.Warning, active = true, at = 200),
            alert("critActiva", AlertSeverity.Critical, active = true, at = 150),
            alert("nuevaResuelta", AlertSeverity.Warning, active = false, at = 900),
            alert("advActivaNueva", AlertSeverity.Warning, active = true, at = 800),
        )

        val ids = orderAlertsForDisplay(alerts).map { it.id }

        assertEquals(
            listOf("critActiva", "advActivaNueva", "advActivaVieja", "nuevaResuelta", "viejaResuelta"),
            ids,
        )
    }

    @Test
    fun dentroDeCadaGrupoLaMasRecientePrimero() {
        val alerts = listOf(
            alert("c1", AlertSeverity.Critical, active = true, at = 1),
            alert("c3", AlertSeverity.Critical, active = true, at = 3),
            alert("c2", AlertSeverity.Critical, active = true, at = 2),
        )

        assertEquals(listOf("c3", "c2", "c1"), orderAlertsForDisplay(alerts).map { it.id })
    }

    @Test
    fun listaVaciaDevuelveVacia() {
        assertEquals(emptyList<AlertItem>(), orderAlertsForDisplay(emptyList()))
    }
}
