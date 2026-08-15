package com.daisen.voicekeyboard.audio

import java.io.File

/** A short-lived recording owned by the caller. Call [delete] after upload or cancellation. */
data class RecordedAudio(
    val file: File,
    val durationMs: Long,
    val sampleRateHz: Int,
    val channelCount: Int = 1,
    val mimeType: String = "audio/wav",
) {
    fun delete(): Boolean = !file.exists() || file.delete()
}
