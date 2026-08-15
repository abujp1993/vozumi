package com.daisen.voicekeyboard.data

import kotlinx.coroutines.flow.Flow

interface ProviderConfigRepository {
    fun observeEnabled(): Flow<List<ProviderConfig>>
    suspend fun get(id: String): ProviderConfig?
    suspend fun upsert(config: ProviderConfig)
    suspend fun delete(id: String)
}

interface PromptProfileRepository {
    fun observeEnabled(): Flow<List<PromptProfile>>
    suspend fun get(id: String): PromptProfile?
    suspend fun upsert(profile: PromptProfile)
    suspend fun delete(id: String)
}

interface DictionaryRepository {
    fun observeEnabled(): Flow<List<DictionaryEntry>>
    suspend fun upsert(entry: DictionaryEntry)
    suspend fun delete(id: String)
}

interface SettingsStore {
    val settings: Flow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}

/** Values are encrypted with an Android Keystore-backed key by implementations. */
interface SecretCredentialStore {
    suspend fun put(reference: String, secret: CharArray)
    suspend fun get(reference: String): CharArray?
    suspend fun delete(reference: String)
    fun masked(reference: String): String?
}

