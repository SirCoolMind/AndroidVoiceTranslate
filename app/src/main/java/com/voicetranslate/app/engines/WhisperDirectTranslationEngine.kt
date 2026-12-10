package com.voicetranslate.app.engines

import com.voicetranslate.app.core.SupportedLanguage
import com.voicetranslate.app.core.TranslationEngine
import com.voicetranslate.app.core.TranslationEngineType
import com.voicetranslate.app.core.TranslationResult

class WhisperDirectTranslationEngine : TranslationEngine {

    override val type: TranslationEngineType = TranslationEngineType.WHISPER_DIRECT
    override val isLoaded: Boolean = false

    override suspend fun initialize(
        source: SupportedLanguage,
        target: SupportedLanguage
    ): Result<Unit> = Result.success(Unit)

    override suspend fun translate(
        text: String,
        source: SupportedLanguage,
        target: SupportedLanguage
    ): TranslationResult {
        // When paired with Whisper STT, the STT step already produced English directly.
        return TranslationResult(text = text, latencyMs = 0L)
    }

    override fun release() = Unit
}
