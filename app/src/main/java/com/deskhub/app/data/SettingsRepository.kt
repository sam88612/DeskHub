package com.deskhub.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.deskHubDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "deskhub_settings"
)

class SettingsRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val settingsKey = stringPreferencesKey("settings_json")

    val settingsFlow: Flow<DeskHubSettings> = context.deskHubDataStore.data.map { prefs ->
        val raw = prefs[settingsKey]
        if (raw.isNullOrBlank()) {
            DeskHubSettings()
        } else {
            runCatching { json.decodeFromString<DeskHubSettings>(raw) }
                .getOrDefault(DeskHubSettings())
        }
    }

    suspend fun getCurrent(): DeskHubSettings = settingsFlow.first()

    suspend fun update(transform: (DeskHubSettings) -> DeskHubSettings) {
        context.deskHubDataStore.edit { prefs ->
            val current = prefs[settingsKey]?.let {
                runCatching { json.decodeFromString<DeskHubSettings>(it) }.getOrNull()
            } ?: DeskHubSettings()
            val updated = transform(current)
            prefs[settingsKey] = json.encodeToString(updated)
        }
    }
}
