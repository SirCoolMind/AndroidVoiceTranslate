package com.voicetranslate.app.engines

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.voicetranslate.app.core.SttEngine
import com.voicetranslate.app.core.SttEngineType
import com.voicetranslate.app.core.SttResult
import com.voicetranslate.app.core.SupportedLanguage
import com.voicetranslate.app.models.ModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class SenseVoiceSttEngine(
    private val modelManager: ModelManager
) : SttEngine {

    override val type: SttEngineType = SttEngineType.SENSE_VOICE

    private val mutex = Mutex()
    @Volatile
    private var recognizer: OfflineRecognizer? = null
    private var configuredLanguage: String? = null

    override val isLoaded: Boolean
        get() = recognizer != null

    override suspend fun initialize(
        language: SupportedLanguage,
        directToEnglish: Boolean
    ): Result<Unit> = withContext(Dispatchers.Default) {
        mutex.withLock {
            runCatching {
                val files = modelManager.resolveSenseVoiceFiles()
                    ?: throw IllegalStateException("SenseVoice model not downloaded. Open Models tab to download it.")

                val targetLang = mapSenseVoiceLanguage(language)
                if (recognizer != null && configuredLanguage == targetLang) {
                    return@runCatching
                }

                recognizer?.release()
                recognizer = null

                val config = OfflineRecognizerConfig(
                    featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                    modelConfig = OfflineModelConfig(
                        senseVoice = OfflineSenseVoiceModelConfig(
                            model = files.modelPath,
                            language = targetLang,
                            useInverseTextNormalization = true
                        ),
                        tokens = files.tokensPath,
                        numThreads = 4,
                        provider = "cpu",
                        debug = false
                    )
                )

                recognizer = OfflineRecognizer(assetManager = null, config = config)
                configuredLanguage = targetLang
            }
        }
    }

    override suspend fun transcribe(
        samples: FloatArray,
        sampleRate: Int,
        language: SupportedLanguage,
        directToEnglish: Boolean
    ): SttResult = withContext(Dispatchers.Default) {
        val initResult = initialize(language, directToEnglish)
        initResult.getOrThrow()

        mutex.withLock {
            val active = recognizer ?: throw IllegalStateException("SenseVoice not initialized")
            val startNs = System.nanoTime()
            var rawText = ""
            active.createStream().use { stream ->
                stream.acceptWaveform(samples, sampleRate)
                active.decode(stream)
                rawText = active.getResult(stream).text
            }
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            val cleaned = TAG_REGEX.replace(rawText, "").trim()
            SttResult(text = cleaned, latencyMs = elapsedMs, isAlreadyTranslatedToEnglish = false)
        }
    }

    override fun release() {
        recognizer?.release()
        recognizer = null
        configuredLanguage = null
    }

    private fun mapSenseVoiceLanguage(language: SupportedLanguage): String =
        when (language) {
            SupportedLanguage.KOREAN -> "ko"
            SupportedLanguage.ENGLISH -> "en"
            SupportedLanguage.JAPANESE -> "ja"
            SupportedLanguage.CHINESE -> "zh"
            else -> "auto"
        }

    private companion object {
        val TAG_REGEX = Regex("<\\|[^|]+\\|>")
    }
}
