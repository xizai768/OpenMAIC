package com.openmaic.nativeapp.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

private val Context.providerSettingsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "provider_settings")

data class StoredProviderSettings(
    val baseUrl: String = "",
    val model: String = "",
    val hasApiKey: Boolean = false,
)

/**
 * Persists non-sensitive provider settings in DataStore and the encrypted API key
 * alongside them. The plaintext key is never written to disk or logs.
 */
class ProviderSettingsStore(private val context: Context) {
    private val dataStore get() = context.providerSettingsDataStore

    val settings: Flow<StoredProviderSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs ->
            StoredProviderSettings(
                baseUrl = prefs[Keys.BASE_URL].orEmpty(),
                model = prefs[Keys.MODEL].orEmpty(),
                hasApiKey = !prefs[Keys.API_KEY_ENC].isNullOrBlank(),
            )
        }

    suspend fun save(baseUrl: String, model: String, apiKey: String?) = withContext(Dispatchers.IO) {
        val encrypted = apiKey?.trim()?.takeIf { it.isNotEmpty() }?.let { plain ->
            ApiKeyVault.encrypt(plain)
                ?: throw IOException("无法加密 API Key：设备安全存储不可用")
        }
        dataStore.edit { prefs ->
            prefs[Keys.BASE_URL] = baseUrl.trim()
            prefs[Keys.MODEL] = model.trim()
            if (encrypted != null) {
                prefs[Keys.API_KEY_ENC] = encrypted
            }
        }
    }

    suspend fun readApiKey(): String? = withContext(Dispatchers.IO) {
        val encrypted = dataStore.data.first()[Keys.API_KEY_ENC] ?: return@withContext null
        ApiKeyVault.decrypt(encrypted)
    }

    suspend fun clearApiKey() = withContext(Dispatchers.IO) {
        dataStore.edit { it.remove(Keys.API_KEY_ENC) }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        dataStore.edit { prefs ->
            prefs.remove(Keys.BASE_URL)
            prefs.remove(Keys.MODEL)
            prefs.remove(Keys.API_KEY_ENC)
        }
    }

    private object Keys {
        val BASE_URL = stringPreferencesKey("base_url")
        val MODEL = stringPreferencesKey("model")
        val API_KEY_ENC = stringPreferencesKey("api_key_enc")
    }
}
