package com.voicetranslate.app.engines

import android.content.Context
import android.media.projection.MediaProjection
import android.os.Debug
import android.util.Log
import com.voicetranslate.app.audio.AudioCaptureController
import com.voicetranslate.app.audio.VadSegmenter
import com.voicetranslate.app.core.ApiLogStore
import com.voicetranslate.app.core.AppSettings
import com.voicetranslate.app.core.AudioSourceMode
import com.voicetranslate.app.core.KoreanRomanizer
import com.voicetranslate.app.core.LlmBackend
import com.voicetranslate.app.core.RuntimeResourceSnapshot
import com.voicetranslate.app.core.SettingsRepository
import com.voicetranslate.app.core.SttEngine
import com.voicetranslate.app.core.SttEngineType
import com.voicetranslate.app.core.SubtitleItem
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
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

data class PipelineUiState(
    val isOverlayActive: Boolean = false,
    val isListening: Boolean = false,
    val isPaused: Boolean = false,
    val isLocked: Boolean = false,
    val statusMessage: String = "Idle",
    val errorMessage: String? = null,
    val originalText: String = "",
    val translatedText: String = "",
    val subtitles: List<SubtitleItem> = emptyList(),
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
    private val transcriptStore: TranscriptStore,
    private val apiLogStore: ApiLogStore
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
        TranslationEngineType.ON_DEVICE_LLM to OnDeviceLlmTranslationEngine(
            context,
            modelManager,
            settingsRepository,
            apiLogStore
        )
    )

    private val _state = MutableStateFlow(PipelineUiState())
    val state: StateFlow<PipelineUiState> = _state.asStateFlow()

    private val nextSubId = AtomicLong(1L)
    private var latestSettings = AppSettings()
    private var mediaProjection: MediaProjection? = null
    private var captureJob: Job? = null

    init {
        scope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                val previous = latestSettings
                latestSettings = settings

                if (previous.sttEngine != settings.sttEngine ||
                    previous.translationEngine != settings.translationEngine ||
                    previous.llmBackend != settings.llmBackend
                ) {
                    unloadInactiveEngines(
                        keepStt = settings.sttEngine,
                        keepTr = settings.translationEngine,
                        forceReleaseLlm = previous.llmBackend != settings.llmBackend &&
                            settings.llmBackend != LlmBackend.ON_DEVICE_MEDIAPIPE
                    )
                }

                val restartNeeded = _state.value.isOverlayActive && !_state.value.isPaused && (
                    previous.audioSource != settings.audioSource ||
                        previous.sttEngine != settings.sttEngine ||
                        previous.sourceLanguage != settings.sourceLanguage ||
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
        releaseAllEngines()
        _state.update {
            PipelineUiState(
                isOverlayActive = false,
                isListening = false,
                isPaused = false,
                isLocked = false,
                statusMessage = "Stopped",
                hasInternalAudioToken = false
            )
        }
    }

    fun clearSubtitles() {
        _state.update {
            it.copy(
                originalText = "",
                translatedText = "",
                subtitles = emptyList(),
                sttLatencyMs = 0L,
                translationLatencyMs = 0L,
                errorMessage = null
            )
        }
    }

    fun setLocked(locked: Boolean) {
        _state.update { it.copy(isLocked = locked) }
    }

    fun unloadInactiveEngines(
        keepStt: SttEngineType?,
        keepTr: TranslationEngineType?,
        forceReleaseLlm: Boolean = false
    ) {
        var released = false
        for ((engType, eng) in sttEngines) {
            if (engType != keepStt && eng.isLoaded) {
                eng.release()
                released = true
            }
        }
        for ((trType, tr) in translationEngines) {
            if ((trType != keepTr || (forceReleaseLlm && trType == TranslationEngineType.ON_DEVICE_LLM)) &&
                tr.isLoaded
            ) {
                tr.release()
                released = true
            }
        }
        if (released) {
            System.gc()
        }
    }

    fun unloadAllModels() {
        captureJob?.cancel()
        captureJob = null
        releaseAllEngines()
        _state.update { cur ->
            cur.copy(
                isListening = false,
                isPaused = cur.isOverlayActive,
                isInternalAudioSilentWarning = false,
                statusMessage = if (cur.isOverlayActive) {
                    "Paused (Models unloaded)"
                } else {
                    "Idle (Models unloaded)"
                }
            )
        }
    }

    private fun releaseAllEngines() {
        var released = false
        for (eng in sttEngines.values) {
            if (eng.isLoaded) {
                eng.release()
                released = true
            }
        }
        for (tr in translationEngines.values) {
            if (tr.isLoaded) {
                tr.release()
                released = true
            }
        }
        if (released) {
            System.gc()
        }
    }

    fun getRuntimeSnapshot(): RuntimeResourceSnapshot {
        val s = latestSettings
        val ui = _state.value
        val activeStt = sttEngines[s.sttEngine]
        val sttOn = if (s.sttEngine == SttEngineType.ANDROID_SPEECH) {
            ui.isListening
        } else {
            activeStt?.isLoaded == true
        }

        val (trName, trOn, trDetail) = when (s.translationEngine) {
            TranslationEngineType.WHISPER_DIRECT -> {
                if (s.sttEngine.isWhisper) {
                    Triple("Whisper→EN", sttOn, if (sttOn) "DIRECT" else "OFF")
                } else {
                    val mlKitOn = translationEngines[TranslationEngineType.ML_KIT]?.isLoaded == true
                    Triple("ML Kit (Fallback)", mlKitOn, if (mlKitOn) "ON" else "OFF")
                }
            }

            TranslationEngineType.ML_KIT -> {
                val mlKitOn = translationEngines[TranslationEngineType.ML_KIT]?.isLoaded == true
                Triple("ML Kit", mlKitOn, if (mlKitOn) "ON" else "OFF")
            }

            TranslationEngineType.ON_DEVICE_LLM -> {
                if (s.llmBackend == LlmBackend.ON_DEVICE_MEDIAPIPE) {
                    val llmOn = translationEngines[TranslationEngineType.ON_DEVICE_LLM]?.isLoaded == true
                    Triple("MediaPipe LLM", llmOn, if (llmOn) "ON" else "OFF")
                } else {
                    Triple(
                        s.llmBackend.shortLabel,
                        ui.isListening,
                        if (ui.isListening) "API" else "READY"
                    )
                }
            }
        }

        val anyLocalLoaded = sttEngines.values.any { it.isLoaded } ||
            translationEngines.values.any { it.isLoaded }

        val memInfo = Debug.MemoryInfo()
        Debug.getMemoryInfo(memInfo)
        val ramMb = (memInfo.totalPss / 1024).coerceAtLeast(0)

        return RuntimeResourceSnapshot(
            sttName = s.sttEngine.shortName,
            sttIsOn = sttOn,
            trName = trName,
            trIsOn = trOn,
            trBadgeDetail = trDetail,
            anyLocalModelLoaded = anyLocalLoaded,
            appRamMb = ramMb
        )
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

    private fun upsertSubtitle(
        item: SubtitleItem,
        sttLatencyMs: Long,
        translationLatencyMs: Long,
        errorMessage: String?
    ) {
        _state.update { cur ->
            val updated = (cur.subtitles.filterNot { it.id == item.id } + item)
                .takeLast(MAX_OVERLAY_HISTORY)
            cur.copy(
                originalText = item.originalText,
                translatedText = item.translatedText,
                subtitles = updated,
                sttLatencyMs = sttLatencyMs,
                translationLatencyMs = translationLatencyMs,
                errorMessage = errorMessage
            )
        }
    }

    private suspend fun handleSttOutput(
        originalText: String,
        sttLatencyMs: Long,
        alreadyTranslated: Boolean
    ) {
        val current = latestSettings
        val subId = nextSubId.getAndIncrement()

        if (alreadyTranslated) {
            val item = SubtitleItem(
                id = subId,
                originalText = "(Whisper Direct → English)",
                romanizedText = "",
                translatedText = originalText,
                sttLatencyMs = sttLatencyMs,
                translationLatencyMs = 0L
            )
            upsertSubtitle(item, sttLatencyMs, 0L, null)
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

        val rom = if (KoreanRomanizer.containsHangul(originalText)) {
            KoreanRomanizer.romanize(originalText)
        } else {
            ""
        }

        // Show Hangul + Romanization immediately while translation runs
        upsertSubtitle(
            item = SubtitleItem(
                id = subId,
                originalText = originalText,
                romanizedText = rom,
                translatedText = "...",
                sttLatencyMs = sttLatencyMs,
                translationLatencyMs = 0L
            ),
            sttLatencyMs = sttLatencyMs,
            translationLatencyMs = 0L,
            errorMessage = null
        )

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
            val fallbackNote = if (current.translationEngine == TranslationEngineType.WHISPER_DIRECT &&
                !current.sttEngine.isWhisper
            ) {
                "Whisper Direct requires Whisper STT; used ML Kit fallback."
            } else {
                null
            }
            upsertSubtitle(
                item = SubtitleItem(
                    id = subId,
                    originalText = originalText,
                    romanizedText = rom,
                    translatedText = tr.text,
                    sttLatencyMs = sttLatencyMs,
                    translationLatencyMs = tr.latencyMs
                ),
                sttLatencyMs = sttLatencyMs,
                translationLatencyMs = tr.latencyMs,
                errorMessage = fallbackNote
            )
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
            upsertSubtitle(
                item = SubtitleItem(
                    id = subId,
                    originalText = originalText,
                    romanizedText = rom,
                    translatedText = originalText,
                    sttLatencyMs = sttLatencyMs,
                    translationLatencyMs = 0L
                ),
                sttLatencyMs = sttLatencyMs,
                translationLatencyMs = 0L,
                errorMessage = err.message ?: "Translation failed"
            )
        }
    }

    companion object {
        private const val MAX_OVERLAY_HISTORY = 60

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
}
