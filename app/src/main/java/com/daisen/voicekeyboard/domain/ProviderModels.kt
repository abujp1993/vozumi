package com.daisen.voicekeyboard.domain

import java.io.File

enum class ProviderType {
    OPENAI,
    GROQ,
    MISTRAL,
    ANTHROPIC,
    GEMINI,
    OPENROUTER,
    GENERIC_OPENAI_COMPATIBLE,
}

enum class ProviderCapability {
    SPEECH_TO_TEXT,
    CLEANUP,
}

data class AudioInput(
    val file: File,
    val mimeType: String = "audio/wav",
    val fileName: String = "dictation.wav",
    val durationMs: Long? = null,
)

data class SttConfiguration(
    val providerConfigId: String,
    val model: String,
    val language: String? = null,
    val timeoutMs: Long = 60_000,
    val promptHints: List<String> = emptyList(),
)

data class CleanupConfiguration(
    val providerConfigId: String,
    val model: String,
    val timeoutMs: Long = 45_000,
)

data class TranscriptionResult(
    val text: String,
    val detectedLanguage: String? = null,
    val durationMs: Long? = null,
    val providerMetadata: Map<String, String> = emptyMap(),
)

data class CleanupResult(
    val text: String,
    val model: String? = null,
    val providerMetadata: Map<String, String> = emptyMap(),
)

