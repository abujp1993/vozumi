package com.daisen.voicekeyboard.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Records mono PCM and writes a provider-friendly WAV file without a transcoder.
 *
 * A fresh app-private file is used for every recording. Partial files are always removed when
 * recording cannot be finalized, so an interrupted IME never leaves speech on disk.
 */
class WavAudioRecorder(
    context: Context,
    private val sampleRateHz: Int = DEFAULT_SAMPLE_RATE_HZ,
    private val defaultMaxDurationMs: Long = DEFAULT_MAX_DURATION_MS,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AudioRecorder {
    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val _state = MutableStateFlow<RecordingState>(RecordingState.Idle)
    override val state: StateFlow<RecordingState> = _state.asStateFlow()

    private var audioRecord: AudioRecord? = null
    private var outputFile: File? = null
    private var captureJob: Job? = null
    private var timerJob: Job? = null
    private val capturing = AtomicBoolean(false)
    private var startedAtElapsedMs = 0L
    private var bytesWritten = 0L

    init {
        // A process can be killed without lifecycle callbacks. Purge only files owned by this
        // recorder so speech never survives a cold application restart.
        appContext.cacheDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith(TEMP_FILE_PREFIX) && it.extension == "wav" }
            ?.forEach { it.delete() }
    }

    @SuppressLint("MissingPermission")
    override suspend fun start(maxDurationMs: Long?): Result<Unit> = mutex.withLock {
        if (_state.value !is RecordingState.Idle) {
            return@withLock Result.failure(IllegalStateException("A recording is already active"))
        }
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return@withLock Result.failure(SecurityException("Microphone permission is required"))
        }

        val minimumBuffer = AudioRecord.getMinBufferSize(
            sampleRateHz,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minimumBuffer <= 0) {
            return@withLock Result.failure(IllegalStateException("No compatible microphone configuration"))
        }

        val file = File.createTempFile(TEMP_FILE_PREFIX, ".wav", appContext.cacheDir)
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRateHz,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minimumBuffer * 2, MIN_BUFFER_BYTES),
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            file.delete()
            return@withLock Result.failure(IllegalStateException("Microphone could not be initialized"))
        }

        try {
            RandomAccessFile(file, "rw").use {
                WavFileHeader.write(it, pcmByteCount = 0L, sampleRateHz = sampleRateHz)
            }
            recorder.startRecording()
        } catch (error: Throwable) {
            recorder.release()
            file.delete()
            return@withLock Result.failure(error)
        }

        audioRecord = recorder
        outputFile = file
        bytesWritten = 0L
        startedAtElapsedMs = SystemClock.elapsedRealtime()
        capturing.set(true)
        _state.value = RecordingState.Recording(0L)
        captureJob = scope.launch { capture(recorder, file, maxOf(minimumBuffer, MIN_BUFFER_BYTES)) }
        val durationLimitMs = (maxDurationMs ?: defaultMaxDurationMs).coerceIn(5_000L, 600_000L)
        timerJob = scope.launch {
            while (capturing.get()) {
                val duration = SystemClock.elapsedRealtime() - startedAtElapsedMs
                _state.value = RecordingState.Recording(duration)
                if (duration >= durationLimitMs) {
                    capturing.set(false)
                    safelyStop(recorder)
                    _state.value = RecordingState.MaximumDurationReached
                    break
                }
                delay(TIMER_TICK_MS)
            }
        }
        Result.success(Unit)
    }

    override suspend fun stop(): Result<RecordedAudio> = mutex.withLock {
        val recorder = audioRecord
            ?: return@withLock Result.failure(IllegalStateException("No recording is active"))
        val file = outputFile
            ?: return@withLock Result.failure(IllegalStateException("Recording output is unavailable"))

        _state.value = RecordingState.Finalizing
        capturing.set(false)
        safelyStop(recorder)
        timerJob?.cancelAndJoin()
        captureJob?.join()
        releaseRecorder()

        val durationMs = SystemClock.elapsedRealtime() - startedAtElapsedMs
        return@withLock try {
            if (bytesWritten <= 0L) error("The microphone returned no audio")
            withContext(ioDispatcher) {
                RandomAccessFile(file, "rw").use {
                    WavFileHeader.write(it, bytesWritten, sampleRateHz)
                }
            }
            clearSession(keepFile = true)
            _state.value = RecordingState.Idle
            Result.success(
                RecordedAudio(
                    file = file,
                    durationMs = durationMs.coerceAtLeast(0L),
                    sampleRateHz = sampleRateHz,
                ),
            )
        } catch (error: Throwable) {
            file.delete()
            clearSession(keepFile = false)
            _state.value = RecordingState.Failed(error.message ?: "Audio finalization failed")
            Result.failure(error)
        }
    }

    override suspend fun cancel() = mutex.withLock {
        capturing.set(false)
        audioRecord?.let(::safelyStop)
        timerJob?.cancelAndJoin()
        captureJob?.cancelAndJoin()
        releaseRecorder()
        outputFile?.delete()
        clearSession(keepFile = false)
        _state.value = RecordingState.Idle
    }

    private suspend fun capture(recorder: AudioRecord, file: File, bufferSize: Int) {
        val buffer = ByteArray(bufferSize)
        try {
            RandomAccessFile(file, "rw").use { output ->
                output.seek(WavFileHeader.SIZE_BYTES.toLong())
                while (capturing.get()) {
                    val count = recorder.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)
                    when {
                        count > 0 -> {
                            output.write(buffer, 0, count)
                            bytesWritten += count
                        }
                        count < 0 && !capturing.get() -> break
                        count == AudioRecord.ERROR_DEAD_OBJECT -> error("Microphone disconnected")
                        count < 0 -> error("Microphone read failed ($count)")
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            capturing.set(false)
            _state.value = RecordingState.Failed(error.message ?: "Microphone failed")
        }
    }

    private fun releaseRecorder() {
        audioRecord?.release()
        audioRecord = null
    }

    private fun clearSession(keepFile: Boolean) {
        if (!keepFile) outputFile?.delete()
        outputFile = null
        captureJob = null
        timerJob = null
        startedAtElapsedMs = 0L
        bytesWritten = 0L
    }

    private fun safelyStop(recorder: AudioRecord) {
        try {
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
        } catch (_: IllegalStateException) {
            // A concurrent hardware disconnect can already have stopped the recorder.
        }
    }

    companion object {
        const val DEFAULT_SAMPLE_RATE_HZ = 16_000
        const val DEFAULT_MAX_DURATION_MS = 120_000L
        private const val MIN_BUFFER_BYTES = 4_096
        private const val TIMER_TICK_MS = 100L
        private const val TEMP_FILE_PREFIX = "dictation_"
    }
}
