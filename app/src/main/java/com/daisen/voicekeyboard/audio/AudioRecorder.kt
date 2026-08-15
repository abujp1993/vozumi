package com.daisen.voicekeyboard.audio

import kotlinx.coroutines.flow.StateFlow

sealed interface RecordingState {
    data object Idle : RecordingState
    data class Recording(val durationMs: Long) : RecordingState
    /** Capture has stopped at the configured safety limit and should be finalized immediately. */
    data object MaximumDurationReached : RecordingState
    data object Finalizing : RecordingState
    data class Failed(val message: String) : RecordingState
}

interface AudioRecorder {
    val state: StateFlow<RecordingState>

    /** Starts a new explicit-user-initiated recording. */
    suspend fun start(maxDurationMs: Long? = null): Result<Unit>

    /** Finalizes a valid WAV file. Ownership of the returned file moves to the caller. */
    suspend fun stop(): Result<RecordedAudio>

    /** Stops capture, discards partial audio, and returns to idle. */
    suspend fun cancel()
}
