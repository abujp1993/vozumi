package com.daisen.voicekeyboard.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class RoomProviderConfigRepository(private val dao: ProviderConfigDao) : ProviderConfigRepository {
    override fun observeEnabled() = dao.observeEnabled()
    override suspend fun get(id: String) = dao.get(id)
    override suspend fun upsert(config: ProviderConfig) = dao.upsert(config)
    override suspend fun delete(id: String) = dao.delete(id)
}

class RoomPromptProfileRepository(private val dao: PromptProfileDao) : PromptProfileRepository {
    override fun observeEnabled() = dao.observeEnabled()
    override suspend fun get(id: String) = dao.get(id)
    override suspend fun upsert(profile: PromptProfile) = dao.upsert(profile)
    override suspend fun delete(id: String) = dao.delete(id)
}

class RoomDictionaryRepository(private val dao: DictionaryEntryDao) : DictionaryRepository {
    override fun observeEnabled() = dao.observeEnabled()
    override suspend fun upsert(entry: DictionaryEntry) = dao.upsert(entry)
    override suspend fun delete(id: String) = dao.delete(id)
}

private val Context.voiceKeyboardDataStore by preferencesDataStore("voice_keyboard_settings")

class DataStoreSettingsStore(private val context: Context) : SettingsStore {
    override val settings: Flow<AppSettings> = context.voiceKeyboardDataStore.data.map { p ->
        AppSettings(
            activeSttProviderId = p[Keys.activeStt],
            activeCleanupProviderId = p[Keys.activeCleanup],
            cleanupEnabled = p[Keys.cleanup] ?: true,
            activePromptProfileId = p[Keys.activePrompt],
            autoInsert = p[Keys.autoInsert] ?: true,
            autoFallbackToRaw = p[Keys.fallback] ?: true,
            recordingMaxDurationSeconds = p[Keys.maxDuration] ?: 120,
            showProcessingStatus = p[Keys.processing] ?: true,
            vibrationEnabled = p[Keys.vibration] ?: true,
            soundEnabled = p[Keys.sound] ?: false,
            privacyHistoryEnabled = p[Keys.history] ?: false,
            language = p[Keys.language]?.ifBlank { null },
            requestTimeoutSeconds = p[Keys.timeout] ?: 60,
            debugLatencyEnabled = p[Keys.latency] ?: false,
        )
    }

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(settings.first())
        context.voiceKeyboardDataStore.edit { p ->
            setOrRemove(p, Keys.activeStt, next.activeSttProviderId)
            setOrRemove(p, Keys.activeCleanup, next.activeCleanupProviderId)
            setOrRemove(p, Keys.activePrompt, next.activePromptProfileId)
            setOrRemove(p, Keys.language, next.language)
            p[Keys.cleanup] = next.cleanupEnabled
            p[Keys.autoInsert] = next.autoInsert
            p[Keys.fallback] = next.autoFallbackToRaw
            p[Keys.maxDuration] = next.recordingMaxDurationSeconds.coerceIn(5, 600)
            p[Keys.processing] = next.showProcessingStatus
            p[Keys.vibration] = next.vibrationEnabled
            p[Keys.sound] = next.soundEnabled
            p[Keys.history] = next.privacyHistoryEnabled
            p[Keys.timeout] = next.requestTimeoutSeconds.coerceIn(5, 300)
            p[Keys.latency] = next.debugLatencyEnabled
        }
    }

    private fun setOrRemove(
        p: androidx.datastore.preferences.core.MutablePreferences,
        key: androidx.datastore.preferences.core.Preferences.Key<String>,
        value: String?,
    ) { if (value == null) p.remove(key) else p[key] = value }

    private object Keys {
        val activeStt = stringPreferencesKey("active_stt_provider_id")
        val activeCleanup = stringPreferencesKey("active_cleanup_provider_id")
        val cleanup = booleanPreferencesKey("cleanup_enabled")
        val activePrompt = stringPreferencesKey("active_prompt_profile_id")
        val autoInsert = booleanPreferencesKey("auto_insert")
        val fallback = booleanPreferencesKey("auto_fallback_to_raw")
        val maxDuration = intPreferencesKey("recording_max_duration_seconds")
        val processing = booleanPreferencesKey("show_processing_status")
        val vibration = booleanPreferencesKey("vibration_enabled")
        val sound = booleanPreferencesKey("sound_enabled")
        val history = booleanPreferencesKey("privacy_history_enabled")
        val language = stringPreferencesKey("language")
        val timeout = intPreferencesKey("request_timeout_seconds")
        val latency = booleanPreferencesKey("debug_latency_enabled")
    }
}
