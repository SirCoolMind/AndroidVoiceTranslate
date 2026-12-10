package com.voicetranslate.app.engines

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.voicetranslate.app.core.SttEngine
import com.voicetranslate.app.core.SttEngineType
import com.voicetranslate.app.core.SttResult
import com.voicetranslate.app.core.SupportedLanguage
import com.voicetranslate.app.models.ModelCatalog
import com.voicetranslate.app.models.ModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class WhisperSttEngine(
    override val type: SttEngineType,
    private val modelManager: ModelManager
) : SttEngine {

    private val mutex = Mutex()
    @Volatile
    private var recognizer: OfflineRecognizer? = null
    private var configuredKey: String? = null

    override val isLoaded: Boolean
        get() = recognizer != null

    private val modelId: String
        get() = when (type) {
            SttEngineType.WHISPER_TINY -> ModelCatalog.WHISPER_TINY_ID
            SttEngineType.WHISPER_BASE -> ModelCatalog.WHISPER_BASE_ID
            SttEngineType.WHISPER_SMALL -> ModelCatalog.WHISPER_SMALL_ID
            SttEngineType.WHISPER_TURBO -> ModelCatalog.WHISPER_TURBO_ID
            else -> ModelCatalog.WHISPER_TINY_ID
        }

    override suspend fun initialize(
        language: SupportedLanguage,
        directToEnglish: Boolean
    ): Result<Unit> = withContext(Dispatchers.Default) {
        mutex.withLock {
            runCatching {
                val files = modelManager.resolveWhisperFiles(modelId)
                    ?: throw IllegalStateException("${type.displayName} not downloaded. Open Models tab to download it.")

                val langCode = if (language == SupportedLanguage.AUTO) "" else language.code
                val task = if (directToEnglish) "translate" else "transcribe"
                val key = "$langCode:$task"

                if (recognizer != null && configuredKey == key) {
                    return@runCatching
                }

                recognizer?.release()
                recognizer = null

                val config = OfflineRecognizerConfig(
                    featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                    modelConfig = OfflineModelConfig(
                        whisper = OfflineWhisperModelConfig(
                            encoder = files.encoderPath,
                            decoder = files.decoderPath,
                            language = langCode,
                            task = task
                        ),
                        tokens = files.tokensPath,
                        numThreads = 4,
                        provider = "cpu",
                        debug = false
                    )
                )

                recognizer = OfflineRecognizer(assetManager = null, config = config)
                configuredKey = key
            }
        }
    }

    override suspend fun transcribe(
        samples: FloatArray,
        sampleRate: Int,
        language: SupportedLanguage,
        directToEnglish: Boolean
    ): SttResult = withContext(Dispatchers.Default) {
        initialize(language, directToEnglish).getOrThrow()

        mutex.withLock {
            val active = recognizer ?: throw IllegalStateException("${type.displayName} not initialized")
            val startNs = System.nanoTime()
            var text = ""
            active.createStream().use { stream ->
                stream.acceptWaveform(samples, sampleRate)
                active.decode(stream)
                text = active.getResult(stream).text.trim()
            }
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            SttResult(
                text = text,
                latencyMs = elapsedMs,
                isAlreadyTranslatedToEnglish = directToEnglish
            )
        }
    }

    override fun release() {
        recognizer?.release()
        recognizer = null
        configuredKey = null
    }
}
