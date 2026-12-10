package com.voicetranslate.app.engines

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.voicetranslate.app.core.SttEngine
import com.voicetranslate.app.core.SttEngineType
import com.voicetranslate.app.core.SttResult
import com.voicetranslate.app.core.SupportedLanguage
import com.voicetranslate.app.models.ModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ZipformerKoreanSttEngine(
    private val modelManager: ModelManager
) : SttEngine {

    override val type: SttEngineType = SttEngineType.ZIPFORMER_KO

    private val mutex = Mutex()
    @Volatile
    private var recognizer: OfflineRecognizer? = null

    override val isLoaded: Boolean
        get() = recognizer != null

    override suspend fun initialize(
        language: SupportedLanguage,
        directToEnglish: Boolean
    ): Result<Unit> = withContext(Dispatchers.Default) {
        mutex.withLock {
            runCatching {
                if (recognizer != null) return@runCatching

                val files = modelManager.resolveZipformerKoreanFiles()
                    ?: throw IllegalStateException("Zipformer Korean model not downloaded. Open Models tab to download it.")

                val config = OfflineRecognizerConfig(
                    featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                    modelConfig = OfflineModelConfig(
                        transducer = OfflineTransducerModelConfig(
                            encoder = files.encoderPath,
                            decoder = files.decoderPath,
                            joiner = files.joinerPath
                        ),
                        tokens = files.tokensPath,
                        modelType = "transducer",
                        numThreads = 4,
                        provider = "cpu",
                        debug = false
                    )
                )

                recognizer = OfflineRecognizer(assetManager = null, config = config)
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
            val active = recognizer ?: throw IllegalStateException("Zipformer Korean not initialized")
            val startNs = System.nanoTime()
            var text = ""
            active.createStream().use { stream ->
                stream.acceptWaveform(samples, sampleRate)
                active.decode(stream)
                text = active.getResult(stream).text.trim()
            }
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            SttResult(text = text, latencyMs = elapsedMs, isAlreadyTranslatedToEnglish = false)
        }
    }

    override fun release() {
        recognizer?.release()
        recognizer = null
    }
}
