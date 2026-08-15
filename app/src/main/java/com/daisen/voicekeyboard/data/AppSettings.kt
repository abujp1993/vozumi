package com.daisen.voicekeyboard.data

data class AppSettings(
    val activeSttProviderId: String? = null,
    val activeCleanupProviderId: String? = null,
    val cleanupEnabled: Boolean = true,
    val activePromptProfileId: String? = null,
    val autoInsert: Boolean = true,
    val autoFallbackToRaw: Boolean = true,
    val recordingMaxDurationSeconds: Int = 120,
    val showProcessingStatus: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val soundEnabled: Boolean = false,
    val privacyHistoryEnabled: Boolean = false,
    val language: String? = null,
    val requestTimeoutSeconds: Int = 60,
    val debugLatencyEnabled: Boolean = false,
)

