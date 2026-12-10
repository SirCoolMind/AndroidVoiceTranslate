package com.voicetranslate.app.engines

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.voicetranslate.app.core.SupportedLanguage
import com.voicetranslate.app.core.TranslationEngine
import com.voicetranslate.app.core.TranslationEngineType
import com.voicetranslate.app.core.TranslationResult
import com.voicetranslate.app.models.ModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class OnDeviceLlmTranslationEngine(
    private val context: Context,
    private val modelManager: ModelManager
) : TranslationEngine {

    override val type: TranslationEngineType = TranslationEngineType.ON_DEVICE_LLM

    private val mutex = Mutex()
    private var llmInference: LlmInference? = null
    private var loadedPath: String? = null

    override suspend fun initialize(
        source: SupportedLanguage,
        target: SupportedLanguage
    ): Result<Unit> = withContext(Dispatchers.Default) {
        mutex.withLock {
            runCatching {
                val path = modelManager.resolveLlmModelPath()
                    ?: throw IllegalStateException(
                        "No LLM .task/.bin model imported. Open Models tab to import one."
                    )

                if (llmInference != null && loadedPath == path) {
                    return@runCatching
                }

                llmInference?.close()
                llmInference = null

                val options = LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(path)
                    .setMaxTokens(512)
                    .build()

                llmInference = LlmInference.createFromOptions(context, options)
                loadedPath = path
            }
        }
    }

    override suspend fun translate(
        text: String,
        source: SupportedLanguage,
        target: SupportedLanguage
    ): TranslationResult = withContext(Dispatchers.Default) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return@withContext TranslationResult("", 0L)

        initialize(source, target).getOrThrow()

        mutex.withLock {
            val active = llmInference ?: throw IllegalStateException("Local LLM not initialized")
            val sourceLabel = if (source == SupportedLanguage.AUTO) "speech" else source.displayName
            val prompt = buildString {
                append("Translate the following spoken $sourceLabel to natural ${target.displayName}. ")
                append("Preserve casual tone and slang naturally. Output ONLY the translation, nothing else.\n")
                append("Text: $trimmed\n")
                append("Translation:")
            }

            val startNs = System.nanoTime()
            val raw = active.generateResponse(prompt).orEmpty()
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

            val cleaned = raw
                .removePrefix("Translation:")
                .trim()
                .trim('"')
            TranslationResult(text = cleaned, latencyMs = elapsedMs)
        }
    }

    override fun release() {
        runCatching { llmInference?.close() }
        llmInference = null
        loadedPath = null
    }
}
