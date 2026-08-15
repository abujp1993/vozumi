package com.daisen.voicekeyboard.domain

import com.daisen.voicekeyboard.audio.AudioRecorder
import com.daisen.voicekeyboard.audio.RecordedAudio
import com.daisen.voicekeyboard.audio.RecordingState
import com.daisen.voicekeyboard.data.AppSettings
import com.daisen.voicekeyboard.data.PromptProfile
import com.daisen.voicekeyboard.data.PromptProfileRepository
import com.daisen.voicekeyboard.data.ProviderConfig
import com.daisen.voicekeyboard.data.ProviderConfigRepository
import com.daisen.voicekeyboard.data.SettingsStore
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultDictationOrchestratorTest {
    @Test fun `successful cleanup reaches ready and deletes audio`() = runTest {
        val audio = recordedAudio()
        val orchestrator = orchestrator(
            audio = audio,
            cleanup = cleanupProvider { Result.success(CleanupResult("Hello.")) },
        )
        orchestrator.startRecording(); runCurrent()
        orchestrator.stopAndProcess(); runCurrent()
        assertEquals(DictationState.ReadyToInsert("Hello."), orchestrator.state.value)
        assertFalse(audio.file.exists())
    }

    @Test fun `cleanup failure falls back to raw and deletes audio`() = runTest {
        val audio = recordedAudio()
        val orchestrator = orchestrator(
            audio = audio,
            cleanup = cleanupProvider { Result.failure(ProviderError.RateLimited) },
        )
        orchestrator.startRecording(); runCurrent()
        orchestrator.stopAndProcess(); runCurrent()
        assertEquals(DictationState.ReadyToInsert("raw text"), orchestrator.state.value)
        assertFalse(audio.file.exists())
    }

    @Test fun `STT failure is recoverable and keeps audio for retry`() = runTest {
        val audio = recordedAudio()
        val orchestrator = orchestrator(
            audio = audio,
            stt = sttProvider { Result.failure(ProviderError.Authentication) },
        )
        orchestrator.startRecording(); runCurrent()
        orchestrator.stopAndProcess(); runCurrent()
        assertTrue(orchestrator.state.value is DictationState.Error)
        assertTrue((orchestrator.state.value as DictationState.Error).recoverable)
        assertTrue(audio.file.exists())
        orchestrator.cancel(); runCurrent()
        assertFalse(audio.file.exists())
    }

    @Test fun `cleanup disabled inserts raw text without calling cleanup`() = runTest {
        val audio = recordedAudio()
        var cleanupCalled = false
        val orchestrator = orchestrator(
            audio = audio,
            settings = AppSettings(
                activeSttProviderId = STT_ID,
                activeCleanupProviderId = CLEANUP_ID,
                cleanupEnabled = false,
            ),
            cleanup = cleanupProvider {
                cleanupCalled = true
                Result.success(CleanupResult("unused"))
            },
        )
        orchestrator.startRecording(); runCurrent()
        orchestrator.stopAndProcess(); runCurrent()
        assertEquals(DictationState.ReadyToInsert("raw text"), orchestrator.state.value)
        assertFalse(cleanupCalled)
        assertFalse(audio.file.exists())
    }

    @Test fun `missing speech configuration is terminal and deletes audio`() = runTest {
        val audio = recordedAudio()
        val orchestrator = orchestrator(
            audio = audio,
            settings = AppSettings(activeSttProviderId = null),
        )
        orchestrator.startRecording(); runCurrent()
        orchestrator.stopAndProcess(); runCurrent()
        assertEquals(
            DictationState.Error("Configure a speech provider in Settings.", false),
            orchestrator.state.value,
        )
        assertFalse(audio.file.exists())
    }

    @Test fun `cleanup failure without fallback retains retry audio only until cancellation`() = runTest {
        val audio = recordedAudio()
        val orchestrator = orchestrator(
            audio = audio,
            settings = AppSettings(
                activeSttProviderId = STT_ID,
                activeCleanupProviderId = CLEANUP_ID,
                autoFallbackToRaw = false,
            ),
            cleanup = cleanupProvider { Result.failure(ProviderError.Timeout) },
        )
        orchestrator.startRecording(); runCurrent()
        orchestrator.stopAndProcess(); runCurrent()
        assertEquals(DictationState.Error("Provider request timed out.", true), orchestrator.state.value)
        assertTrue(audio.file.exists())
        orchestrator.cancel(); runCurrent()
        assertFalse(audio.file.exists())
    }

    private fun kotlinx.coroutines.test.TestScope.orchestrator(
        audio: RecordedAudio,
        stt: SpeechToTextProvider = sttProvider { Result.success(TranscriptionResult("raw text")) },
        cleanup: CleanupProvider = cleanupProvider { Result.success(CleanupResult("cleaned")) },
        settings: AppSettings = AppSettings(
            activeSttProviderId = STT_ID,
            activeCleanupProviderId = CLEANUP_ID,
        ),
    ): DefaultDictationOrchestrator {
        val provider = providerConfig()
        return DefaultDictationOrchestrator(
            recorder = FakeRecorder(audio),
            settings = FakeSettings(settings),
            providerConfigs = FakeProviders(provider),
            prompts = FakePrompts(),
            providers = object : ProviderRegistry {
                override fun speechToText(providerConfigId: String) = stt
                override fun cleanup(providerConfigId: String) = cleanup
            },
            scope = backgroundScope,
        )
    }

    private class FakeRecorder(private val result: RecordedAudio) : AudioRecorder {
        override val state = MutableStateFlow<RecordingState>(RecordingState.Idle)
        override suspend fun start(maxDurationMs: Long?): Result<Unit> { state.value = RecordingState.Recording(0); return Result.success(Unit) }
        override suspend fun stop(): Result<RecordedAudio> { state.value = RecordingState.Idle; return Result.success(result) }
        override suspend fun cancel() { state.value = RecordingState.Idle }
    }

    private class FakeSettings(initial: AppSettings) : SettingsStore {
        override val settings = MutableStateFlow(initial)
        override suspend fun update(transform: (AppSettings) -> AppSettings) { settings.value = transform(settings.value) }
    }

    private class FakeProviders(private val config: ProviderConfig) : ProviderConfigRepository {
        private val values = MutableStateFlow(listOf(config, config.copy(id = CLEANUP_ID)))
        override fun observeEnabled(): Flow<List<ProviderConfig>> = values
        override suspend fun get(id: String) = values.value.firstOrNull { it.id == id }
        override suspend fun upsert(config: ProviderConfig) = Unit
        override suspend fun delete(id: String) = Unit
    }

    private class FakePrompts : PromptProfileRepository {
        override fun observeEnabled(): Flow<List<PromptProfile>> = MutableStateFlow(emptyList())
        override suspend fun get(id: String): PromptProfile? = null
        override suspend fun upsert(profile: PromptProfile) = Unit
        override suspend fun delete(id: String) = Unit
    }

    private fun providerConfig() = ProviderConfig(
        id = STT_ID, displayName = "test", providerType = ProviderType.OPENAI,
        capabilityStt = true, capabilityCleanup = true, baseUrl = null, model = "model",
        encryptedCredentialReference = "secret", customHeadersJson = null, settingsJson = null,
        enabled = true, createdAtEpochMs = 1, updatedAtEpochMs = 1,
    )

    private fun recordedAudio(): RecordedAudio {
        val file = File.createTempFile("orchestrator", ".wav").apply { writeBytes(ByteArray(100)) }
        return RecordedAudio(file, 1_000, 16_000)
    }

    private fun sttProvider(block: suspend () -> Result<TranscriptionResult>) = object : SpeechToTextProvider {
        override suspend fun transcribe(audio: AudioInput, configuration: SttConfiguration) = block()
    }

    private fun cleanupProvider(block: suspend () -> Result<CleanupResult>) = object : CleanupProvider {
        override suspend fun cleanup(
            transcript: String,
            systemPrompt: String,
            configuration: CleanupConfiguration,
        ) = block()
    }

    private companion object { const val STT_ID = "stt"; const val CLEANUP_ID = "cleanup" }
}
