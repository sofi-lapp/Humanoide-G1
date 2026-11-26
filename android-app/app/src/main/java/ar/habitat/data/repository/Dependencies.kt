package ar.habitat.data.repository

import ar.habitat.model.AlertItem
import kotlinx.coroutines.flow.Flow

/** Crea los repositorios. La implementación real vive en `di/AppContainer`; los tests usan una falsa. */
interface RepositoryFactory {
    fun demo(operator: String): HabitatRepository

    /**
     * [operator] abre la sesión de operador único en el backend desde [deviceId] (este teléfono); [pairingCode] solo
     * si el backend lo exige.
     */
    fun remote(baseUrl: String, operator: String, pairingCode: String?, deviceId: String): HabitatRepository
}

/** Preferencias chicas que sobreviven a cerrar la app (DataStore). */
interface SettingsStore {
    val serverUrl: Flow<String>
    suspend fun saveServerUrl(url: String)

    /** Quién opera: se precarga en la pantalla de conexión. */
    val operatorName: Flow<String>
    suspend fun saveOperatorName(name: String)

    /** Código de emparejamiento del backend (opcional, `HABITAT_PAIRING_CODE`). */
    val pairingCode: Flow<String>
    suspend fun savePairingCode(code: String)

    /** Ya se explicó (y pidió, si hacía falta) el permiso de notificaciones: no se vuelve a insistir. */
    val notificationsPromptDone: Flow<Boolean>
    suspend fun saveNotificationsPromptDone()

    /** Id aleatorio de este teléfono: se genera la primera vez y después siempre devuelve el mismo. Nunca se muestra. */
    suspend fun deviceId(): String
}

/**
 * Aviso de alertas críticas fuera de la app (alarma redundante, material HMI). El ViewModel decide QUÉ avisar;
 * la implementación de Android decide si corresponde (app en segundo plano, permiso concedido) y cómo.
 */
interface AlertNotifier {
    fun notifyCritical(alert: AlertItem)
}

/**
 * Interruptor del monitoreo en primer plano durante una inspección. Solo mantiene viva la ejecución del proceso:
 * nunca abre repositorios ni envía órdenes. La implementación de Android vive en `ui/notifications`.
 */
fun interface InspectionMonitoring {
    fun setActive(active: Boolean)
}
