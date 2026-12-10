package com.voicetranslate.app.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import com.voicetranslate.app.core.AudioSourceMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlin.math.sqrt

class AudioCaptureController {

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val CHUNK_SAMPLES = 512 // 32 ms @ 16kHz (matches Silero VAD windowSize)
        private const val SILENT_RMS_THRESHOLD = 0.0005f
        private const val SILENT_WARNING_MS = 5_000L
    }

    private val _isInternalAudioSilent = MutableStateFlow(false)
    val isInternalAudioSilent: StateFlow<Boolean> = _isInternalAudioSilent.asStateFlow()

    @SuppressLint("MissingPermission")
    fun captureAudioFlow(
        mode: AudioSourceMode,
        mediaProjection: MediaProjection?
    ): Flow<FloatArray> = flow {
        _isInternalAudioSilent.value = false

        val minBufBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_SAMPLES * 2 * 4)

        val audioFormat = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()

        val recorder = when (mode) {
            AudioSourceMode.INTERNAL_AUDIO -> {
                val projection = mediaProjection
                    ?: throw IllegalStateException("MediaProjection token missing for Internal Audio capture")
                val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()

                AudioRecord.Builder()
                    .setAudioFormat(audioFormat)
                    .setBufferSizeInBytes(minBufBytes)
                    .setAudioPlaybackCaptureConfig(captureConfig)
                    .build()
            }

            AudioSourceMode.MICROPHONE -> {
                AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    .setAudioFormat(audioFormat)
                    .setBufferSizeInBytes(minBufBytes)
                    .build()
            }
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            throw IllegalStateException("Failed to initialize AudioRecord in $mode mode")
        }

        val shortBuffer = ShortArray(CHUNK_SAMPLES)
        var silentSinceMs = System.currentTimeMillis()
        var everHeardInternalAudio = false

        try {
            recorder.startRecording()
            while (currentCoroutineContext().isActive) {
                val read = recorder.read(shortBuffer, 0, shortBuffer.size, AudioRecord.READ_BLOCKING)
                if (read > 0) {
                    val floats = FloatArray(read)
                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val v = shortBuffer[i] / 32768.0f
                        floats[i] = v
                        sumSq += v * v
                    }

                    if (mode == AudioSourceMode.INTERNAL_AUDIO) {
                        val rms = sqrt(sumSq / read).toFloat()
                        val now = System.currentTimeMillis()
                        if (rms > SILENT_RMS_THRESHOLD) {
                            everHeardInternalAudio = true
                            silentSinceMs = now
                            if (_isInternalAudioSilent.value) {
                                _isInternalAudioSilent.value = false
                            }
                        } else if (!everHeardInternalAudio && now - silentSinceMs > SILENT_WARNING_MS) {
                            _isInternalAudioSilent.value = true
                        } else if (everHeardInternalAudio && now - silentSinceMs > SILENT_WARNING_MS * 2) {
                            _isInternalAudioSilent.value = true
                        }
                    }

                    emit(floats)
                } else if (read < 0) {
                    throw IllegalStateException("AudioRecord read error code: $read")
                }
            }
        } finally {
            runCatching {
                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
            }
            recorder.release()
            _isInternalAudioSilent.value = false
        }
    }.flowOn(Dispatchers.IO)
}
