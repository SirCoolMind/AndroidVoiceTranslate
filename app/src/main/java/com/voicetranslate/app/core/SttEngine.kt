package com.voicetranslate.app.core

data class SttResult(
    val text: String,
    val latencyMs: Long,
    val isAlreadyTranslatedToEnglish: Boolean = false
)

interface SttEngine {
    val type: SttEngineType
    val isLoaded: Boolean

    suspend fun initialize(language: SupportedLanguage, directToEnglish: Boolean): Result<Unit>

    suspend fun transcribe(
        samples: FloatArray,
        sampleRate: Int,
        language: SupportedLanguage,
        directToEnglish: Boolean
    ): SttResult

    fun release()
}
