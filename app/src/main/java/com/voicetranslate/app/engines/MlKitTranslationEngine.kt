package com.voicetranslate.app.engines

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.voicetranslate.app.core.SupportedLanguage
import com.voicetranslate.app.core.TranslationEngine
import com.voicetranslate.app.core.TranslationEngineType
import com.voicetranslate.app.core.TranslationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class MlKitTranslationEngine : TranslationEngine {

    override val type: TranslationEngineType = TranslationEngineType.ML_KIT

    private val mutex = Mutex()
    @Volatile
    private var translator: Translator? = null
    private var currentPair: Pair<String, String>? = null

    override val isLoaded: Boolean
        get() = translator != null

    override suspend fun initialize(
        source: SupportedLanguage,
        target: SupportedLanguage
    ): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val srcCode = source.mlKitCode ?: TranslateLanguage.KOREAN
                val tgtCode = target.mlKitCode ?: TranslateLanguage.ENGLISH
                if (srcCode == tgtCode) return@runCatching

                val pair = srcCode to tgtCode
                if (translator != null && currentPair == pair) {
                    return@runCatching
                }

                translator?.close()
                translator = null

                val options = TranslatorOptions.Builder()
                    .setSourceLanguage(srcCode)
                    .setTargetLanguage(tgtCode)
                    .build()

                val client = Translation.getClient(options)
                val conditions = DownloadConditions.Builder().build()
                client.downloadModelIfNeeded(conditions).await()
                translator = client
                currentPair = pair
            }
        }
    }

    override suspend fun translate(
        text: String,
        source: SupportedLanguage,
        target: SupportedLanguage
    ): TranslationResult = withContext(Dispatchers.IO) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return@withContext TranslationResult("", 0L)

        val srcCode = source.mlKitCode ?: TranslateLanguage.KOREAN
        val tgtCode = target.mlKitCode ?: TranslateLanguage.ENGLISH
        if (srcCode == tgtCode) {
            return@withContext TranslationResult(trimmed, 0L)
        }

        initialize(source, target).getOrThrow()

        mutex.withLock {
            val active = translator ?: throw IllegalStateException("ML Kit translator not initialized")
            val startNs = System.nanoTime()
            val translated = active.translate(trimmed).await().trim()
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            TranslationResult(text = translated, latencyMs = elapsedMs)
        }
    }

    override fun release() {
        translator?.close()
        translator = null
        currentPair = null
    }
}
