package com.daisen.voicekeyboard.domain

interface SpeechToTextProvider {
    suspend fun transcribe(
        audio: AudioInput,
        configuration: SttConfiguration,
    ): Result<TranscriptionResult>
}

interface CleanupProvider {
    suspend fun cleanup(
        transcript: String,
        systemPrompt: String,
        configuration: CleanupConfiguration,
    ): Result<CleanupResult>
}

interface ProviderRegistry {
    fun speechToText(providerConfigId: String): SpeechToTextProvider?
    fun cleanup(providerConfigId: String): CleanupProvider?
}

