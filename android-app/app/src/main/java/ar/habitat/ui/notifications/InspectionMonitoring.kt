package ar.habitat.ui.notifications

import ar.habitat.data.repository.InspectionMonitoring

/** Registro de pedidos en el hilo principal, separado de Android para que las carreras de ciclo de vida sean deterministas en tests. */
internal class MonitoringLifecycle(
    private val start: (Long) -> Unit,
    private val stop: () -> Unit,
) : InspectionMonitoring {
    private var nextRequestId = 0L
    private var requestId: Long? = null
    private var pendingFailure: RuntimeException? = null

    override fun setActive(active: Boolean) {
        if (!active) {
            pendingFailure = null
            if (requestId != null) {
                stop()
                requestId = null
            }
            return
        }
        // Un error asíncrono de promoción sale por la misma vía que los errores de inicio síncronos:
        // la UI muestra su aviso de seguridad. Solo un snapshot activo posterior puede reintentar.
        pendingFailure?.let { error ->
            pendingFailure = null
            throw error
        }
        if (requestId != null) return
        val id = ++nextRequestId
        requestId = id
        try {
            start(id)
        } catch (error: RuntimeException) {
            if (requestId == id) requestId = null
            throw error
        }
    }

    fun isRequested(id: Long): Boolean = requestId == id

    /** Solo acuse de recibo: nunca se inicia desde un callback de destrucción ni se agenda un reinicio del SO. */
    fun serviceDestroyed(id: Long) {
        if (requestId == id) requestId = null
    }

    fun serviceStartFailed(id: Long, error: RuntimeException) {
        if (requestId != id) return
        requestId = null
        pendingFailure = error
    }
}
