package ar.habitat.data.repository

import ar.habitat.model.AlertItem
import kotlinx.coroutines.flow.Flow

/** Crea los repositorios. La implementación real vive en `di/AppContainer`; los tests usan una falsa. */
interface RepositoryFactory {
    fun demo(operator: String): HabitatRepository

    /** [operator] abre la sesión de operador único en el backend; [pairingCode] solo si el backend lo exige. */
    fun remote(baseUrl: String, operator: String, pairingCode: String?): HabitatRepository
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
}

/**
 * Aviso de alertas críticas fuera de la app (alarma redundante, material HMI). El ViewModel decide QUÉ avisar;
 * la implementación de Android decide si corresponde (app en segundo plano, permiso concedido) y cómo.
 */
interface AlertNotifier {
    fun notifyCritical(alert: AlertItem)
}
