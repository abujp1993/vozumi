package com.daisen.voicekeyboard.domain

sealed interface DictationState {
    data object Idle : DictationState
    data class Recording(val durationMs: Long) : DictationState
    data object PreparingAudio : DictationState
    data object Transcribing : DictationState
    data class RawTranscriptReady(val text: String) : DictationState
    data object Cleaning : DictationState
    data class ReadyToInsert(val text: String) : DictationState
    data class Error(val message: String, val recoverable: Boolean) : DictationState
}

