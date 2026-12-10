package com.voicetranslate.app.engines

import android.content.Context
import android.media.projection.MediaProjection
import android.util.Log
import com.voicetranslate.app.audio.AudioCaptureController
import com.voicetranslate.app.audio.VadSegmenter
import com.voicetranslate.app.core.AppSettings
import com.voicetranslate.app.core.AudioSourceMode
import com.voicetranslate.app.core.SettingsRepository
import com.voicetranslate.app.core.SttEngine
import com.voicetranslate.app.core.SttEngineType
import com.voicetranslate.app.core.TranscriptStore
import com.voicetranslate.app.core.TranslationEngine
import com.voicetranslate.app.core.TranslationEngineType
import com.voicetranslate.app.models.ModelManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs

data class PipelineUiState(
    val isOverlayActive: Boolean = false,
    val isListening: Boolean = false,
    val isPaused: Boolean = false,
    val statusMessage: String = "Idle",
    val errorMessage: String? = null,
    val originalText: String = "",
    val translatedText: String = "",
    val sttLatencyMs: Long = 0L,
    val translationLatencyMs: Long = 0L,
    val isInternalAudioSilentWarning: Boolean = false,
    val isUsingSileroVad: Boolean = false,
    val hasInternalAudioToken: Boolean = false
)

class TranslationPipeline(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val modelManager: ModelManager,
    private val transcriptStore: TranscriptStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val audioCapture = AudioCaptureController()

    private val sttEngines: Map<SttEngineType, SttEngine> = mapOf(
        SttEngineType.SENSE_VOICE to SenseVoiceSttEngine(modelManager),
        SttEngineType.ZIPFORMER_KO to ZipformerKoreanSttEngine(modelManager),
        SttEngineType.WHISPER_TINY to WhisperSttEngine(SttEngineType.WHISPER_TINY, modelManager),
        SttEngineType.WHISPER_BASE to WhisperSttEngine(SttEngineType.WHISPER_BASE, modelManager),
        SttEngineType.WHISPER_SMALL to WhisperSttEngine(SttEngineType.WHISPER_SMALL, modelManager),
        SttEngineType.WHISPER_TURBO to WhisperSttEngine(SttEngineType.WHISPER_TURBO, modelManager),
        SttEngineType.ANDROID_SPEECH to AndroidSpeechSttEngine(context)
    )

    fun getSttEngine(type: SttEngineType): SttEngine? = sttEngines[type]

    fun getTranslationEngine(type: TranslationEngineType): TranslationEngine? = translationEngines[type]

    private val translationEngines: Map<TranslationEngineType, TranslationEngine> = mapOf(
        TranslationEngineType.ML_KIT to MlKitTranslationEngine(),
        TranslationEngineType.WHISPER_DIRECT to WhisperDirectTranslationEngine(),
        TranslationEngineType.ON_DEVICE_LLM to OnDeviceLlmTranslationEngine(context, modelManager)
    )

    private val _state = MutableStateFlow(PipelineUiState())
    val state: StateFlow<PipelineUiState> = _state.asStateFlow()

    private var latestSettings = AppSettings()
    private var mediaProjection: MediaProjection? = null
    private var captureJob: Job? = null

    init {
        scope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                val previous = latestSettings
                latestSettings = settings
                val restartNeeded = _state.value.isOverlayActive && !_state.value.isPaused && (
                    previous.audioSource != settings.audioSource ||
                        previous.sttEngine != settings.sttEngine ||
                        previous.vadMaxChunkSeconds != settings.vadMaxChunkSeconds ||
                        previous.vadMinSilenceSeconds != settings.vadMinSilenceSeconds
                    )
                if (restartNeeded) {
                    restartCaptureLoop()
                }
            }
        }

        scope.launch {
            audioCapture.isInternalAudioSilent
                .collect { silent ->
                    _state.update { it.copy(isInternalAudioSilentWarning = silent) }
                }
        }
    }

    fun setMediaProjection(projection: MediaProjection?) {
        mediaProjection?.stop()
        mediaProjection = projection
        _state.update { it.copy(hasInternalAudioToken = projection != null) }
    }

    fun startOverlaySession() {
        _state.update {
            it.copy(
                isOverlayActive = true,
                isPaused = false,
                errorMessage = null
            )
        }
        restartCaptureLoop()
    }

    fun togglePause() {
        val nextPaused = !_state.value.isPaused
        _state.update { it.copy(isPaused = nextPaused) }
        if (nextPaused) {
            captureJob?.cancel()
            captureJob = null
            _state.update { it.copy(isListening = false, statusMessage = "Paused") }
        } else {
            restartCaptureLoop()
        }
    }

    fun stopSession() {
        captureJob?.cancel()
        captureJob = null
        mediaProjection?.stop()
        mediaProjection = null
        _state.update {
            PipelineUiState(
                isOverlayActive = false,
                isListening = false,
                isPaused = false,
                statusMessage = "Stopped",
                hasInternalAudioToken = false
            )
        }
    }

    fun switchAudioSource(mode: AudioSourceMode) {
        scope.launch {
            settingsRepository.update { it.copy(audioSource = mode) }
        }
    }

    fun cycleSttEngine() {
        scope.launch {
            val all = SttEngineType.entries
            val next = all[(all.indexOf(latestSettings.sttEngine) + 1) % all.size]
            settingsRepository.update { it.copy(sttEngine = next) }
        }
    }

    fun cycleTranslationEngine() {
        scope.launch {
            val all = TranslationEngineType.entries
            val next = all[(all.indexOf(latestSettings.translationEngine) + 1) % all.size]
            settingsRepository.update { it.copy(translationEngine = next) }
        }
    }

    private fun restartCaptureLoop() {
        captureJob?.cancel()
        captureJob = scope.launch {
            val settings = latestSettings

            if (settings.audioSource == AudioSourceMode.INTERNAL_AUDIO && mediaProjection == null) {
                _state.update {
                    it.copy(
                        isListening = false,
                        statusMessage = "Internal audio permission required — switch to Mic or restart",
                        errorMessage = "No MediaProjection token active"
                    )
                }
                return@launch
            }

            val stt = sttEngines[settings.sttEngine] ?: return@launch
            val directToEnglish = settings.translationEngine == TranslationEngineType.WHISPER_DIRECT &&
                settings.sttEngine.isWhisper

            _state.update {
                it.copy(
                    isListening = true,
                    errorMessage = null,
                    statusMessage = "Loading ${settings.sttEngine.shortName}..."
                )
            }

            val initResult = stt.initialize(settings.sourceLanguage, directToEnglish)
            if (initResult.isFailure) {
                _state.update {
                    it.copy(
                        isListening = false,
                        errorMessage = initResult.exceptionOrNull()?.message ?: "Failed to load STT",
                        statusMessage = "Engine Error"
                    )
                }
                return@launch
            }

            if (settings.sttEngine == SttEngineType.ANDROID_SPEECH) {
                runAndroidSpeechLoop(stt as AndroidSpeechSttEngine)
            } else {
                runPcmVadLoop(stt)
            }
        }
    }

    private suspend fun runAndroidSpeechLoop(androidStt: AndroidSpeechSttEngine) {
        val settings = latestSettings
        if (settings.audioSource != AudioSourceMode.MICROPHONE) {
            _state.update {
                it.copy(
                    isListening = false,
                    errorMessage = "Android SpeechRecognizer only supports Microphone mode. Switch source to Mic.",
                    statusMessage = "Mic required for AndroidSTT"
                )
            }
            return
        }

        _state.update {
            it.copy(
                isListening = true,
                statusMessage = "Listening (AndroidSTT • Mic)",
                isUsingSileroVad = false
            )
        }

        try {
            androidStt.listenContinuously(settings.sourceLanguage).collect { result ->
                handleSttOutput(
                    originalText = result.text,
                    sttLatencyMs = result.latencyMs,
                    alreadyTranslated = false
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isListening = false,
                    errorMessage = e.message ?: "Android SpeechRecognizer error",
                    statusMessage = "Error"
                )
            }
        }
    }

    private suspend fun runPcmVadLoop(stt: SttEngine) {
        val settings = latestSettings
        val sileroPath = modelManager.resolveSileroVadPath()
        val vad = VadSegmenter(
            sileroModelPath = sileroPath,
            minSilenceDurationSec = settings.vadMinSilenceSeconds,
            maxSpeechDurationSec = settings.vadMaxChunkSeconds
        )

        _state.update {
            it.copy(
                isListening = true,
                isUsingSileroVad = vad.isUsingSilero,
                statusMessage = buildString {
                    append("Listening (${settings.audioSource.shortLabel}")
                    if (!vad.isUsingSilero) append(" • Energy VAD")
                    append(")")
                }
            )
        }

        val segmentChannel = Channel<FloatArray>(
            capacity = 8,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )

        try {
            coroutineScope {
                val consumerJob = launch(Dispatchers.Default) {
                    for (rawSegment in segmentChannel) {
                        val segment = normalizeSegment(rawSegment)
                        val current = latestSettings
                        val directToEn = current.translationEngine == TranslationEngineType.WHISPER_DIRECT &&
                            current.sttEngine.isWhisper
                        val activeStt = sttEngines[current.sttEngine] ?: stt

                        val sttResult = activeStt.transcribe(
                            samples = segment,
                            sampleRate = AudioCaptureController.SAMPLE_RATE,
                            language = current.sourceLanguage,
                            directToEnglish = directToEn
                        )

                        Log.d(
                            "VoiceTranslate",
                            "[${current.sttEngine.shortName}/${current.sourceLanguage.code}] " +
                                "${"%.2f".format(segment.size / 16000f)}s -> ${sttResult.latencyMs}ms: ${sttResult.text}"
                        )

                        if (sttResult.text.isNotBlank()) {
                            handleSttOutput(
                                originalText = sttResult.text,
                                sttLatencyMs = sttResult.latencyMs,
                                alreadyTranslated = sttResult.isAlreadyTranslatedToEnglish
                            )
                        }
                    }
                }

                try {
                    audioCapture.captureAudioFlow(settings.audioSource, mediaProjection)
                        .collect { pcmChunk ->
                            val segments = vad.acceptSamples(pcmChunk)
                            for (segment in segments) {
                                segmentChannel.trySend(segment)
                            }
                        }
                } finally {
                    segmentChannel.close()
                    consumerJob.join()
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isListening = false,
                    errorMessage = e.message ?: "Audio pipeline error",
                    statusMessage = "Error"
                )
            }
        } finally {
            vad.release()
        }
    }

    companion object {
        fun normalizeSegment(samples: FloatArray): FloatArray {
            var peak = 0f
            for (s in samples) {
                val a = abs(s)
                if (a > peak) peak = a
            }
            if (peak < 0.005f || peak >= 0.75f) return samples
            val gain = (0.85f / peak).coerceAtMost(6.0f)
            return FloatArray(samples.size) { i ->
                (samples[i] * gain).coerceIn(-1f, 1f)
            }
        }
    }

    private suspend fun handleSttOutput(
        originalText: String,
        sttLatencyMs: Long,
        alreadyTranslated: Boolean
    ) {
        val current = latestSettings

        if (alreadyTranslated) {
            _state.update {
                it.copy(
                    originalText = "(Whisper Direct → English)",
                    translatedText = originalText,
                    sttLatencyMs = sttLatencyMs,
                    translationLatencyMs = 0L,
                    errorMessage = null
                )
            }
            transcriptStore.add(
                originalText = "",
                translatedText = originalText,
                sttEngine = current.sttEngine,
                translationEngine = TranslationEngineType.WHISPER_DIRECT,
                sttLatencyMs = sttLatencyMs,
                translationLatencyMs = 0L,
                audioSource = current.audioSource
            )
            return
        }

        // Show original transcript immediately while translation runs
        _state.update {
            it.copy(
                originalText = originalText,
                sttLatencyMs = sttLatencyMs,
                errorMessage = null
            )
        }

        val effectiveTrType = if (current.translationEngine == TranslationEngineType.WHISPER_DIRECT &&
            !current.sttEngine.isWhisper
        ) {
            TranslationEngineType.ML_KIT
        } else {
            current.translationEngine
        }

        val translator = translationEngines[effectiveTrType] ?: return
        runCatching {
            translator.translate(originalText, current.sourceLanguage, current.targetLanguage)
        }.onSuccess { tr ->
            _state.update {
                it.copy(
                    originalText = originalText,
                    translatedText = tr.text,
                    sttLatencyMs = sttLatencyMs,
                    translationLatencyMs = tr.latencyMs,
                    errorMessage = if (current.translationEngine == TranslationEngineType.WHISPER_DIRECT &&
                        !current.sttEngine.isWhisper
                    ) {
                        "Whisper Direct requires Whisper STT; used ML Kit fallback."
                    } else {
                        null
                    }
                )
            }
            transcriptStore.add(
                originalText = originalText,
                translatedText = tr.text,
                sttEngine = current.sttEngine,
                translationEngine = effectiveTrType,
                sttLatencyMs = sttLatencyMs,
                translationLatencyMs = tr.latencyMs,
                audioSource = current.audioSource
            )
        }.onFailure { err ->
            _state.update {
                it.copy(
                    translatedText = originalText,
                    errorMessage = err.message ?: "Translation failed"
                )
            }
        }
    }
}
