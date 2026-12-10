package com.voicetranslate.app.core

data class TranslationResult(
    val text: String,
    val latencyMs: Long
)

interface TranslationEngine {
    val type: TranslationEngineType

    suspend fun initialize(source: SupportedLanguage, target: SupportedLanguage): Result<Unit>

    suspend fun translate(
        text: String,
        source: SupportedLanguage,
        target: SupportedLanguage
    ): TranslationResult

    fun release()
}
