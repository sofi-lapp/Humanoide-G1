package ar.habitat.data.repository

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
}
