package ar.habitat.data.repository

import kotlinx.coroutines.flow.Flow

/** Crea los repositorios. La implementación real vive en `di/AppContainer`; los tests usan una falsa. */
interface RepositoryFactory {
    fun demo(): HabitatRepository
    fun remote(baseUrl: String): HabitatRepository
}

/** Preferencias chicas que sobreviven a cerrar la app (DataStore). */
interface SettingsStore {
    val serverUrl: Flow<String>
    suspend fun saveServerUrl(url: String)
}
