package com.voicetranslate.app.models

enum class ModelKind {
    VAD,
    SENSE_VOICE,
    ZIPFORMER_KO,
    WHISPER,
    LLM
}

data class ModelSpec(
    val id: String,
    val name: String,
    val kind: ModelKind,
    val sizeLabel: String,
    val description: String,
    val downloadUrl: String?,
    val isArchive: Boolean,
    val supportsLocalImport: Boolean = true
)

object ModelCatalog {
    const val SILERO_VAD_ID = "silero_vad"
    const val SENSEVOICE_ID = "sensevoice_small_int8"
    const val ZIPFORMER_KO_ID = "zipformer_korean"
    const val WHISPER_TINY_ID = "whisper_tiny"
    const val WHISPER_BASE_ID = "whisper_base"
    const val WHISPER_SMALL_ID = "whisper_small"
    const val WHISPER_TURBO_ID = "whisper_turbo"
    const val LLM_ID = "on_device_llm"

    val allModels: List<ModelSpec> = listOf(
        ModelSpec(
            id = SILERO_VAD_ID,
            name = "Silero VAD",
            kind = ModelKind.VAD,
            sizeLabel = "~0.6 MB",
            description = "Voice activity detector for clean pause-based sentence chunking.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx",
            isArchive = false
        ),
        ModelSpec(
            id = SENSEVOICE_ID,
            name = "SenseVoice Small (int8)",
            kind = ModelKind.SENSE_VOICE,
            sizeLabel = "~156 MB",
            description = "Official FunAudioLLM multilingual model (KO/JA/ZH/EN). Fast on-device STT.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17.tar.bz2",
            isArchive = true
        ),
        ModelSpec(
            id = ZIPFORMER_KO_ID,
            name = "Zipformer Korean (KsponSpeech)",
            kind = ModelKind.ZIPFORMER_KO,
            sizeLabel = "~315 MB",
            description = "Dedicated Korean-only transducer trained on spontaneous Korean speech.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-zipformer-korean-2024-06-24.tar.bz2",
            isArchive = true
        ),
        ModelSpec(
            id = WHISPER_TINY_ID,
            name = "Whisper Tiny",
            kind = ModelKind.WHISPER,
            sizeLabel = "~116 MB",
            description = "Fastest Whisper baseline. Supports direct speech-to-English mode.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-tiny.tar.bz2",
            isArchive = true
        ),
        ModelSpec(
            id = WHISPER_BASE_ID,
            name = "Whisper Base",
            kind = ModelKind.WHISPER,
            sizeLabel = "~208 MB",
            description = "Balanced Whisper accuracy & latency. Supports direct speech-to-English.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-base.tar.bz2",
            isArchive = true
        ),
        ModelSpec(
            id = WHISPER_SMALL_ID,
            name = "Whisper Small",
            kind = ModelKind.WHISPER,
            sizeLabel = "~639 MB",
            description = "High-accuracy Whisper model for S24 Ultra. Supports direct-to-English.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-small.tar.bz2",
            isArchive = true
        ),
        ModelSpec(
            id = WHISPER_TURBO_ID,
            name = "Whisper Large-v3-Turbo",
            kind = ModelKind.WHISPER,
            sizeLabel = "~538 MB",
            description = "Best for fast Korean streamers, casual slang & swearing. Direct-to-EN ready.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-turbo.tar.bz2",
            isArchive = true
        ),
        ModelSpec(
            id = LLM_ID,
            name = "On-Device LLM (.task / .bin)",
            kind = ModelKind.LLM,
            sizeLabel = "1–2 GB",
            description = "Import a MediaPipe Gemma/Qwen .task file from Downloads or paste a direct URL.",
            downloadUrl = null,
            isArchive = false,
            supportsLocalImport = true
        )
    )

    fun byId(id: String): ModelSpec? = allModels.firstOrNull { it.id == id }
}
