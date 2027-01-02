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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

private val Context.themeSettingsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "theme_settings")

class ThemeSettingsStore(private val context: Context) {
    private val dataStore get() = context.themeSettingsDataStore

    val themeMode: Flow<ThemeMode> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs -> ThemeMode.fromStorage(prefs[Keys.THEME_MODE]) }

    suspend fun save(mode: ThemeMode) = withContext(Dispatchers.IO) {
        dataStore.edit { prefs -> prefs[Keys.THEME_MODE] = mode.storageValue }
    }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }
}
