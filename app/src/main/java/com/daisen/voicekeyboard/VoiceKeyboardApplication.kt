package com.daisen.voicekeyboard

import android.app.Application
import com.daisen.voicekeyboard.audio.WavAudioRecorder
import com.daisen.voicekeyboard.data.AppDatabase
import com.daisen.voicekeyboard.data.DataStoreSettingsStore
import com.daisen.voicekeyboard.data.DictionaryRepository
import com.daisen.voicekeyboard.data.PromptProfileRepository
import com.daisen.voicekeyboard.data.ProviderConfigRepository
import com.daisen.voicekeyboard.data.RoomDictionaryRepository
import com.daisen.voicekeyboard.data.RoomPromptProfileRepository
import com.daisen.voicekeyboard.data.RoomProviderConfigRepository
import com.daisen.voicekeyboard.data.SecretCredentialStore
import com.daisen.voicekeyboard.data.SettingsStore
import com.daisen.voicekeyboard.domain.DEFAULT_CLEANUP_PROMPT
import com.daisen.voicekeyboard.domain.DefaultDictationOrchestrator
import com.daisen.voicekeyboard.domain.DictationOrchestrator
import com.daisen.voicekeyboard.domain.ProviderRegistry
import com.daisen.voicekeyboard.data.PromptProfile
import com.daisen.voicekeyboard.providers.HttpProviderRegistry
import com.daisen.voicekeyboard.security.KeystoreCredentialStore
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class VoiceKeyboardApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
    }
}

private class DefaultAppContainer(application: Application) : AppContainer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val database = AppDatabase.create(application)
    override val providerConfigs: ProviderConfigRepository = RoomProviderConfigRepository(database.providerConfigs())
    override val promptProfiles: PromptProfileRepository = RoomPromptProfileRepository(database.promptProfiles())
    override val dictionary: DictionaryRepository = RoomDictionaryRepository(database.dictionary())
    override val settings: SettingsStore = DataStoreSettingsStore(application)
    override val secrets: SecretCredentialStore = KeystoreCredentialStore(application)
    override val providers: ProviderRegistry = HttpProviderRegistry(providerConfigs, secrets)
    override val dictation: DictationOrchestrator = DefaultDictationOrchestrator(
        recorder = WavAudioRecorder(application),
        settings = settings,
        providerConfigs = providerConfigs,
        prompts = promptProfiles,
        providers = providers,
        scope = scope,
    )

    init {
        scope.launch {
            val existing = promptProfiles.observeEnabled().first()
            if (existing.isEmpty()) {
                val now = System.currentTimeMillis()
                val profile = PromptProfile(
                    id = UUID.randomUUID().toString(),
                    name = "Conservative cleanup",
                    systemPrompt = DEFAULT_CLEANUP_PROMPT,
                    isDefault = true,
                    enabled = true,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                )
                promptProfiles.upsert(profile)
                settings.update { it.copy(activePromptProfileId = profile.id) }
            }
        }
    }
}
