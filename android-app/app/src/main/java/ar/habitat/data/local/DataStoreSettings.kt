package ar.habitat.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ar.habitat.data.repository.SettingsStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/** Preferencias chicas (clave-valor): DataStore y no Room, porque no son datos relacionales. */
class DataStoreSettings(private val context: Context) : SettingsStore {
    private val serverUrlKey = stringPreferencesKey("server_url")

    override val serverUrl: Flow<String> = context.dataStore.data.map { it[serverUrlKey].orEmpty() }

    override suspend fun saveServerUrl(url: String) {
        context.dataStore.edit { it[serverUrlKey] = url }
    }
}
