package com.daisen.voicekeyboard.domain

import com.daisen.voicekeyboard.audio.AudioRecorder
import com.daisen.voicekeyboard.audio.RecordedAudio
import com.daisen.voicekeyboard.audio.RecordingState
import com.daisen.voicekeyboard.data.PromptProfileRepository
import com.daisen.voicekeyboard.data.ProviderConfigRepository
import com.daisen.voicekeyboard.data.SettingsStore
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class DefaultDictationOrchestrator(
    private val recorder: AudioRecorder,
    private val settings: SettingsStore,
    private val providerConfigs: ProviderConfigRepository,
    private val prompts: PromptProfileRepository,
    private val providers: ProviderRegistry,
    private val scope: CoroutineScope,
) : DictationOrchestrator {
    private val mutableState = MutableStateFlow<DictationState>(DictationState.Idle)
    override val state: StateFlow<DictationState> = mutableState.asStateFlow()
    private val busy = AtomicBoolean(false)
    private var operation: Job? = null
    private var retryAudio: RecordedAudio? = null

    init {
        scope.launch {
            recorder.state.collect { recording ->
                when {
                    recording is RecordingState.Recording && mutableState.value is DictationState.Recording -> {
                        mutableState.value = DictationState.Recording(recording.durationMs)
                    }
                    recording is RecordingState.MaximumDurationReached &&
                        mutableState.value is DictationState.Recording -> stopAndProcess()
                    recording is RecordingState.Failed && mutableState.value is DictationState.Recording -> {
                        mutableState.value = DictationState.Error(recording.message, recoverable = true)
                        scope.launch { recorder.cancel() }
                    }
                }
            }
        }
    }

    override fun startRecording() {
        if (mutableState.value !is DictationState.Idle || !busy.compareAndSet(false, true)) return
        operation = scope.launch {
            try {
                deleteRetryAudio()
                val maxDurationMs = settings.settings.first().recordingMaxDurationSeconds * 1_000L
                val started = runCatching { recorder.start(maxDurationMs) }.getOrElse {
                    if (it is CancellationException) throw it
                    Result.failure(it)
                }
                if (started.isSuccess) mutableState.value = DictationState.Recording(0L)
                else mutableState.value = DictationState.Error(
                    started.exceptionOrNull()?.message ?: "Microphone unavailable.",
                    recoverable = true,
                )
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                mutableState.value = DictationState.Error(
                    error.message ?: "Microphone unavailable.",
                    recoverable = true,
                )
            } finally {
                busy.set(false)
            }
        }
    }

    override fun stopAndProcess() {
        if (mutableState.value !is DictationState.Recording || !busy.compareAndSet(false, true)) return
        operation = scope.launch {
            try {
                mutableState.value = DictationState.PreparingAudio
                val stopped = runCatching { recorder.stop() }.getOrElse {
                    if (it is CancellationException) throw it
                    Result.failure(it)
                }
                val audio = stopped.getOrElse {
                    mutableState.value = DictationState.Error(it.message ?: "Recording failed.", true)
                    return@launch
                }
                retryAudio = audio
                runCatching { process(audio) }.onFailure {
                    if (it is CancellationException) throw it
                    mutableState.value = DictationState.Error(
                        providerMessage(it, "Dictation failed."),
                        recoverable = true,
                    )
                }
            } finally {
                busy.set(false)
            }
        }
    }

    override fun retry() {
        val audio = retryAudio
        if (audio == null) {
            if (mutableState.value is DictationState.Error) {
                mutableState.value = DictationState.Idle
                startRecording()
            }
            return
        }
        if (mutableState.value !is DictationState.Error || !busy.compareAndSet(false, true)) return
        operation = scope.launch {
            try {
                runCatching { process(audio) }.onFailure {
                    if (it is CancellationException) throw it
                    mutableState.value = DictationState.Error(
                        providerMessage(it, "Dictation failed."),
                        recoverable = true,
                    )
                }
            } finally {
                busy.set(false)
            }
        }
    }

    override fun cancel() {
        operation?.cancel()
        operation = scope.launch {
            recorder.cancel()
            retryAudio?.delete(); retryAudio = null
            busy.set(false)
            mutableState.value = DictationState.Idle
        }
    }

    override fun markInserted() {
        if (mutableState.value is DictationState.ReadyToInsert) {
            retryAudio?.delete(); retryAudio = null
            mutableState.value = DictationState.Idle
        }
    }

    private suspend fun process(audio: RecordedAudio) {
        val appSettings = settings.settings.first()
        val sttId = appSettings.activeSttProviderId
        if (sttId == null) {
            deleteRetryAudio()
            mutableState.value = DictationState.Error("Configure a speech provider in Settings.", false)
            return
        }
        val sttConfig = providerConfigs.get(sttId)
        val stt = providers.speechToText(sttId)
        if (sttConfig == null || stt == null) {
            deleteRetryAudio()
            mutableState.value = DictationState.Error("Speech provider is unavailable.", false)
            return
        }
        mutableState.value = DictationState.Transcribing
        val raw = stt.transcribe(
            AudioInput(audio.file, audio.mimeType, audio.file.name, audio.durationMs),
            SttConfiguration(
                providerConfigId = sttId,
                model = sttConfig.model,
                language = appSettings.language,
                timeoutMs = appSettings.requestTimeoutSeconds * 1_000L,
            ),
        ).getOrElse {
            mutableState.value = DictationState.Error(providerMessage(it, "Transcription failed."), true)
            return
        }.text
        if (raw.isBlank()) {
            mutableState.value = DictationState.Error("Transcription returned no text.", true)
            return
        }
        mutableState.value = DictationState.RawTranscriptReady(raw)

        if (!appSettings.cleanupEnabled) {
            audio.delete(); retryAudio = null
            mutableState.value = DictationState.ReadyToInsert(raw)
            return
        }
        val cleanupId = appSettings.activeCleanupProviderId
        val cleanupConfig = cleanupId?.let { providerConfigs.get(it) }
        val cleanup = cleanupId?.let { providers.cleanup(it) }
        if (cleanupId == null || cleanupConfig == null || cleanup == null) {
            finishCleanupFailure(appSettings.autoFallbackToRaw, raw, "Cleanup provider is unavailable.")
            return
        }
        val prompt = appSettings.activePromptProfileId?.let { prompts.get(it)?.systemPrompt }
            ?: DEFAULT_CLEANUP_PROMPT
        mutableState.value = DictationState.Cleaning
        val cleaned = cleanup.cleanup(
            raw,
            prompt,
            CleanupConfiguration(
                providerConfigId = cleanupId,
                model = cleanupConfig.model,
                timeoutMs = appSettings.requestTimeoutSeconds * 1_000L,
            ),
        ).getOrElse {
            finishCleanupFailure(appSettings.autoFallbackToRaw, raw, providerMessage(it, "Cleanup failed."))
            return
        }.text
        audio.delete(); retryAudio = null
        mutableState.value = DictationState.ReadyToInsert(cleaned)
    }

    private fun finishCleanupFailure(fallback: Boolean, raw: String, message: String) {
        if (fallback) {
            deleteRetryAudio()
            mutableState.value = DictationState.ReadyToInsert(raw)
        } else {
            mutableState.value = DictationState.Error(message, true)
        }
    }

    private fun deleteRetryAudio() {
        retryAudio?.delete()
        retryAudio = null
    }

    private fun providerMessage(error: Throwable, fallback: String) =
        (error as? ProviderError)?.message ?: error.message ?: fallback
}
