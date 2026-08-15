package com.daisen.voicekeyboard

import com.daisen.voicekeyboard.data.DictionaryRepository
import com.daisen.voicekeyboard.data.PromptProfileRepository
import com.daisen.voicekeyboard.data.ProviderConfigRepository
import com.daisen.voicekeyboard.data.SecretCredentialStore
import com.daisen.voicekeyboard.data.SettingsStore
import com.daisen.voicekeyboard.domain.DictationOrchestrator
import com.daisen.voicekeyboard.domain.ProviderRegistry

/** Explicit application-scoped dependency boundary; no service locator outside Android entry points. */
interface AppContainer {
    val providerConfigs: ProviderConfigRepository
    val promptProfiles: PromptProfileRepository
    val dictionary: DictionaryRepository
    val settings: SettingsStore
    val secrets: SecretCredentialStore
    val providers: ProviderRegistry
    val dictation: DictationOrchestrator
}

