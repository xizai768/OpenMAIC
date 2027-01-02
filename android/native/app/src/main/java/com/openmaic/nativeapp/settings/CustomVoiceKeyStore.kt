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
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

private val Context.customVoiceKeyDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "custom_voice_key")

/**
 * Stores the Fish Audio API key separately from the non-sensitive teacher
 * profile. The key is encrypted with Android Keystore; plaintext never touches
 * disk or logs.
 */
class CustomVoiceKeyStore(private val context: Context) {
    private val dataStore get() = context.customVoiceKeyDataStore

    val hasApiKey: Flow<Boolean> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs ->
            val encrypted = prefs[Keys.API_KEY_ENC] ?: return@map false
            ApiKeyVault.decrypt(encrypted)?.isNotBlank() == true
        }
        .flowOn(Dispatchers.IO)

    suspend fun save(apiKey: String) = withContext(Dispatchers.IO) {
        val plain = apiKey.trim()
        if (plain.isEmpty()) return@withContext
        val encrypted = ApiKeyVault.encrypt(plain)
            ?: throw IOException("无法加密 Fish Audio API Key：设备安全存储不可用")
        dataStore.edit { prefs -> prefs[Keys.API_KEY_ENC] = encrypted }
    }

    suspend fun readApiKey(): String? = withContext(Dispatchers.IO) {
        val encrypted = dataStore.data.first()[Keys.API_KEY_ENC] ?: return@withContext null
        ApiKeyVault.decrypt(encrypted)
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        dataStore.edit { it.remove(Keys.API_KEY_ENC) }
    }

    private object Keys {
        val API_KEY_ENC = stringPreferencesKey("fish_api_key_enc")
    }
}
