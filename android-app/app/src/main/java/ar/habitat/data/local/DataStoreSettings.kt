package ar.habitat.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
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
    private val operatorKey = stringPreferencesKey("operator_name")
    private val pairingKey = stringPreferencesKey("pairing_code")
    private val notificationsPromptKey = booleanPreferencesKey("notifications_prompt_done")

    override val serverUrl: Flow<String> = context.dataStore.data.map { it[serverUrlKey].orEmpty() }
    override val operatorName: Flow<String> = context.dataStore.data.map { it[operatorKey].orEmpty() }
    override val pairingCode: Flow<String> = context.dataStore.data.map { it[pairingKey].orEmpty() }
    override val notificationsPromptDone: Flow<Boolean> = context.dataStore.data.map { it[notificationsPromptKey] ?: false }

    override suspend fun saveServerUrl(url: String) {
        context.dataStore.edit { it[serverUrlKey] = url }
    }

    override suspend fun saveOperatorName(name: String) {
        context.dataStore.edit { it[operatorKey] = name }
    }

    override suspend fun savePairingCode(code: String) {
        context.dataStore.edit { it[pairingKey] = code }
    }

    override suspend fun saveNotificationsPromptDone() {
        context.dataStore.edit { it[notificationsPromptKey] = true }
    }
}
