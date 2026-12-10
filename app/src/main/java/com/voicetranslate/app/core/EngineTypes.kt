package com.voicetranslate.app.core

import com.google.mlkit.nl.translate.TranslateLanguage

enum class AudioSourceMode(val displayName: String, val shortLabel: String) {
    INTERNAL_AUDIO("Internal App Audio", "Internal"),
    MICROPHONE("Device Microphone", "Mic")
}

enum class SttEngineType(
    val displayName: String,
    val shortName: String,
    val description: String,
    val modelId: String?
) {
    SENSE_VOICE(
        displayName = "SenseVoice Small (int8)",
        shortName = "SenseVoice",
        description = "Fastest multilingual model (KO/JA/ZH/EN) (~156 MB).",
        modelId = "sensevoice_small_int8"
    ),
    ZIPFORMER_KO(
        displayName = "Zipformer Korean",
        shortName = "Zipformer-KO",
        description = "Korean-only spontaneous speech model (~315 MB). Never hallucinates Chinese.",
        modelId = "zipformer_korean"
    ),
    WHISPER_TINY(
        displayName = "Whisper Tiny",
        shortName = "Whisper-T",
        description = "Lightweight multilingual Whisper baseline (~116 MB).",
        modelId = "whisper_tiny"
    ),
    WHISPER_BASE(
        displayName = "Whisper Base",
        shortName = "Whisper-B",
        description = "Balanced Whisper accuracy & speed (~208 MB).",
        modelId = "whisper_base"
    ),
    WHISPER_SMALL(
        displayName = "Whisper Small",
        shortName = "Whisper-S",
        description = "High-accuracy Whisper model for S24 Ultra (~639 MB).",
        modelId = "whisper_small"
    ),
    WHISPER_TURBO(
        displayName = "Whisper Large-v3-Turbo",
        shortName = "Whisper-Turbo",
        description = "Best for fast Korean speech, slang & swearing (~538 MB).",
        modelId = "whisper_turbo"
    ),
    ANDROID_SPEECH(
        displayName = "Android SpeechRecognizer",
        shortName = "AndroidSTT",
        description = "Zero-download OS recognizer (works in Microphone mode).",
        modelId = null
    );

    val isWhisper: Boolean
        get() = this == WHISPER_TINY ||
            this == WHISPER_BASE ||
            this == WHISPER_SMALL ||
            this == WHISPER_TURBO
}

enum class TranslationEngineType(
    val displayName: String,
    val shortName: String,
    val description: String
) {
    ML_KIT(
        displayName = "ML Kit On-Device",
        shortName = "ML Kit",
        description = "Ultra-fast (<50ms) literal translation (~30 MB per language)."
    ),
    WHISPER_DIRECT(
        displayName = "Whisper Direct → EN",
        shortName = "Whisper-EN",
        description = "Single-pass speech-to-English using Whisper (skips separate translator)."
    ),
    ON_DEVICE_LLM(
        displayName = "Local / LAN LLM (Slang & Casual)",
        shortName = "Local LLM",
        description = "MediaPipe .task or LM Studio / Ollama / Custom API for natural idol slang & swearing."
    )
}

enum class LlmBackend(
    val displayName: String,
    val shortLabel: String,
    val defaultBaseUrl: String
) {
    ON_DEVICE_MEDIAPIPE(
        displayName = "On-Device MediaPipe (.task)",
        shortLabel = "MediaPipe",
        defaultBaseUrl = ""
    ),
    LM_STUDIO(
        displayName = "LM Studio API (LAN / USB)",
        shortLabel = "LM Studio",
        defaultBaseUrl = "http://127.0.0.1:1234/v1"
    ),
    OLLAMA(
        displayName = "Ollama API (LAN / USB)",
        shortLabel = "Ollama",
        defaultBaseUrl = "http://127.0.0.1:11434/v1"
    ),
    CUSTOM_API(
        displayName = "Custom OpenAI-Compatible API",
        shortLabel = "Custom API",
        defaultBaseUrl = "http://127.0.0.1:1234/v1"
    )
}

enum class SupportedLanguage(
    val code: String,
    val displayName: String,
    val mlKitCode: String?,
    val bcp47: String
) {
    AUTO("auto", "Auto Detect", null, "ko-KR"),
    KOREAN("ko", "Korean", TranslateLanguage.KOREAN, "ko-KR"),
    ENGLISH("en", "English", TranslateLanguage.ENGLISH, "en-US"),
    JAPANESE("ja", "Japanese", TranslateLanguage.JAPANESE, "ja-JP"),
    CHINESE("zh", "Chinese", TranslateLanguage.CHINESE, "zh-CN"),
    MALAY("ms", "Malay", TranslateLanguage.MALAY, "ms-MY"),
    INDONESIAN("id", "Indonesian", TranslateLanguage.INDONESIAN, "id-ID");

    companion object {
        val sourceLanguages: List<SupportedLanguage> = listOf(
            KOREAN, AUTO, JAPANESE, CHINESE, ENGLISH, MALAY, INDONESIAN
        )
        val targetLanguages: List<SupportedLanguage> = listOf(
            ENGLISH, KOREAN, JAPANESE, CHINESE, MALAY, INDONESIAN
        )

        fun fromCode(code: String?, fallback: SupportedLanguage): SupportedLanguage =
            entries.firstOrNull { it.code == code } ?: fallback
    }
}

data class TranscriptEntry(
    val id: Long,
    val timestampMs: Long,
    val originalText: String,
    val translatedText: String,
    val sttEngine: SttEngineType,
    val translationEngine: TranslationEngineType,
    val sttLatencyMs: Long,
    val translationLatencyMs: Long,
    val audioSource: AudioSourceMode
)

data class SubtitleItem(
    val id: Long,
    val originalText: String,
    val romanizedText: String,
    val translatedText: String,
    val sttLatencyMs: Long,
    val translationLatencyMs: Long
)

data class RuntimeResourceSnapshot(
    val sttName: String = "",
    val sttIsOn: Boolean = false,
    val trName: String = "",
    val trIsOn: Boolean = false,
    val trBadgeDetail: String = "",
    val anyLocalModelLoaded: Boolean = false,
    val appRamMb: Int = 0
)

data class AppSettings(
    val sourceLanguage: SupportedLanguage = SupportedLanguage.KOREAN,
    val targetLanguage: SupportedLanguage = SupportedLanguage.ENGLISH,
    val sttEngine: SttEngineType = SttEngineType.SENSE_VOICE,
    val translationEngine: TranslationEngineType = TranslationEngineType.ML_KIT,
    val audioSource: AudioSourceMode = AudioSourceMode.INTERNAL_AUDIO,
    val vadMaxChunkSeconds: Float = 6.0f,
    val vadMinSilenceSeconds: Float = 0.35f,
    val showOriginalText: Boolean = true,
    val showRomanization: Boolean = true,
    val showLatencyBadge: Boolean = true,
    val overlayFontSizeSp: Float = 17f,
    val overlayOpacity: Float = 0.84f,
    val overlayWidthDp: Int = 350,
    val overlayHeightDp: Int = 220,
    val llmBackend: LlmBackend = LlmBackend.ON_DEVICE_MEDIAPIPE,
    val llmApiBaseUrl: String = "http://127.0.0.1:1234/v1",
    val llmApiModel: String = "",
    val llmApiKey: String = "",
    val llmUncensoredSlang: Boolean = true
)
