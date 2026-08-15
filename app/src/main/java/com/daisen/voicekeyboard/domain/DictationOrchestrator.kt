package com.daisen.voicekeyboard.domain

import kotlinx.coroutines.flow.StateFlow

/** Owns all legal pipeline transitions; the IME only renders state and inserts final text. */
interface DictationOrchestrator {
    val state: StateFlow<DictationState>

    fun startRecording()
    fun stopAndProcess()
    fun cancel()
    fun retry()
    fun markInserted()
}

