package com.daisen.voicekeyboard.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.daisen.voicekeyboard.domain.ProviderType

@Entity(tableName = "provider_configs")
data class ProviderConfig(
    @PrimaryKey val id: String,
    val displayName: String,
    val providerType: ProviderType,
    val capabilityStt: Boolean,
    val capabilityCleanup: Boolean,
    val baseUrl: String?,
    val model: String,
    /** Opaque alias into SecretCredentialStore; never secret material. */
    val encryptedCredentialReference: String?,
    val customHeadersJson: String?,
    val settingsJson: String?,
    val enabled: Boolean,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(tableName = "prompt_profiles")
data class PromptProfile(
    @PrimaryKey val id: String,
    val name: String,
    val systemPrompt: String,
    val isDefault: Boolean,
    val enabled: Boolean,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(tableName = "dictionary_entries")
data class DictionaryEntry(
    @PrimaryKey val id: String,
    val phrase: String,
    val language: String?,
    val replacementOrHint: String?,
    val enabled: Boolean,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

@Entity(tableName = "dictation_sessions")
data class DictationSession(
    @PrimaryKey val id: String,
    val startedAtEpochMs: Long,
    val completedAtEpochMs: Long?,
    val durationMs: Long?,
    val sttProviderId: String,
    val sttModel: String,
    val cleanupEnabled: Boolean,
    val cleanupProviderId: String?,
    val cleanupModel: String?,
    val detectedLanguage: String?,
    val status: String,
    val errorCode: String?,
    val latencySttMs: Long?,
    val latencyCleanupMs: Long?,
)

