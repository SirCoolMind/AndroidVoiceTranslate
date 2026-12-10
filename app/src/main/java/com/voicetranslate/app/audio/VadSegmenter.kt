package com.voicetranslate.app.audio

import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlin.math.sqrt

class VadSegmenter(
    private val sileroModelPath: String?,
    private val minSilenceDurationSec: Float,
    private val maxSpeechDurationSec: Float,
    private val sampleRate: Int = AudioCaptureController.SAMPLE_RATE
) {
    private var vad: Vad? = null

    // Fallback energy VAD state (used only if silero_vad.onnx is not yet downloaded)
    private val fallbackBuffer = mutableListOf<Float>()
    private var fallbackSpeaking = false
    private var fallbackSilentSamples = 0

    val isUsingSilero: Boolean

    init {
        if (sileroModelPath != null) {
            val config = VadModelConfig(
                sileroVadModelConfig = SileroVadModelConfig(
                    model = sileroModelPath,
                    threshold = 0.45f,
                    minSilenceDuration = minSilenceDurationSec.coerceIn(0.2f, 2.0f),
                    minSpeechDuration = 0.25f,
                    windowSize = 512,
                    maxSpeechDuration = maxSpeechDurationSec.coerceIn(2.0f, 15.0f)
                ),
                sampleRate = sampleRate,
                numThreads = 1,
                provider = "cpu",
                debug = false
            )
            vad = Vad(assetManager = null, config = config)
            isUsingSilero = true
        } else {
            isUsingSilero = false
        }
    }

    fun acceptSamples(samples: FloatArray): List<FloatArray> {
        val activeVad = vad
        if (activeVad != null) {
            activeVad.acceptWaveform(samples)
            val segments = mutableListOf<FloatArray>()
            while (!activeVad.empty()) {
                val seg = activeVad.front()
                activeVad.pop()
                if (seg.samples.size >= sampleRate / 4) {
                    segments.add(seg.samples)
                }
            }
            return segments
        }
        return processFallbackEnergyVad(samples)
    }

    fun flush(): List<FloatArray> {
        val activeVad = vad
        if (activeVad != null) {
            activeVad.flush()
            val segments = mutableListOf<FloatArray>()
            while (!activeVad.empty()) {
                val seg = activeVad.front()
                activeVad.pop()
                if (seg.samples.size >= sampleRate / 4) {
                    segments.add(seg.samples)
                }
            }
            return segments
        }
        val remaining = if (fallbackBuffer.size >= sampleRate / 3) {
            fallbackBuffer.toFloatArray()
        } else {
            null
        }
        fallbackBuffer.clear()
        fallbackSpeaking = false
        fallbackSilentSamples = 0
        return listOfNotNull(remaining)
    }

    fun release() {
        vad?.release()
        vad = null
        fallbackBuffer.clear()
    }

    private fun processFallbackEnergyVad(samples: FloatArray): List<FloatArray> {
        var sumSq = 0.0
        for (s in samples) sumSq += s * s
        val rms = sqrt(sumSq / samples.size.coerceAtLeast(1)).toFloat()
        val isVoice = rms > 0.012f

        val maxSamples = (maxSpeechDurationSec * sampleRate).toInt()
        val silenceLimit = (minSilenceDurationSec * sampleRate).toInt()
        val out = mutableListOf<FloatArray>()

        if (isVoice) {
            fallbackSpeaking = true
            fallbackSilentSamples = 0
            for (s in samples) fallbackBuffer.add(s)
        } else if (fallbackSpeaking) {
            for (s in samples) fallbackBuffer.add(s)
            fallbackSilentSamples += samples.size
            if (fallbackSilentSamples >= silenceLimit) {
                if (fallbackBuffer.size >= sampleRate / 3) {
                    out.add(fallbackBuffer.toFloatArray())
                }
                fallbackBuffer.clear()
                fallbackSpeaking = false
                fallbackSilentSamples = 0
            }
        }

        if (fallbackBuffer.size >= maxSamples) {
            out.add(fallbackBuffer.toFloatArray())
            fallbackBuffer.clear()
            fallbackSilentSamples = 0
        }

        return out
    }
}
