package com.voicetranslate.app.benchmark

import android.content.Context
import android.util.Log
import com.voicetranslate.app.core.SttEngineType
import com.voicetranslate.app.core.SupportedLanguage
import com.voicetranslate.app.core.TranslationEngineType
import com.voicetranslate.app.engines.TranslationPipeline
import com.voicetranslate.app.models.ModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class BenchmarkClip(
    val id: String,
    val assetPath: String,
    val title: String,
    val category: String,
    val expectedKorean: String?
)

data class ClipBenchmarkResult(
    val clip: BenchmarkClip,
    val durationMs: Long,
    val recognizedText: String,
    val translatedText: String,
    val accuracyPercent: Float?,
    val latencyMs: Long,
    val error: String? = null
)

data class EngineBenchmarkSummary(
    val engine: SttEngineType,
    val averageAccuracyPercent: Float,
    val averageLatencyMs: Long,
    val clipResults: List<ClipBenchmarkResult>
)

data class BenchmarkUiState(
    val isRunning: Boolean = false,
    val progressLabel: String = "",
    val summaries: List<EngineBenchmarkSummary> = emptyList()
)

class BenchmarkRunner(
    private val context: Context,
    private val modelManager: ModelManager,
    private val pipeline: TranslationPipeline
) {
    private val _state = MutableStateFlow(BenchmarkUiState())
    val state: StateFlow<BenchmarkUiState> = _state.asStateFlow()

    val clips: List<BenchmarkClip> = listOf(
        BenchmarkClip(
            id = "ko_casual_idol",
            assetPath = "test_audio/ko_casual_idol.wav",
            title = "Casual Idol / Weverse",
            category = "1.0x Normal",
            expectedKorean = "여러분 오늘 방송 와줘서 진짜 고마워요 밥은 다 먹었어요"
        ),
        BenchmarkClip(
            id = "ko_fast_stream",
            assetPath = "test_audio/ko_fast_stream.wav",
            title = "Fast Twitch / YouTube",
            category = "1.28x Fast",
            expectedKorean = "아니 잠깐만요 이거 진짜 말이 안 되잖아요 방금 보셨어요 미쳤다 진짜"
        ),
        BenchmarkClip(
            id = "ko_slang_swear",
            assetPath = "test_audio/ko_slang_swear.wav",
            title = "Slang & Swearing (씨발/개빡)",
            category = "1.15x Casual",
            expectedKorean = "아 씨발 진짜 개빡치네 왜 자꾸 죽는 거야 미친 거 아니야"
        ),
        BenchmarkClip(
            id = "ko_native",
            assetPath = "test_audio/ko_native.wav",
            title = "Native Human Speaker",
            category = "Real Voice",
            expectedKorean = null
        )
    )

    suspend fun runAllDownloadedEngines() = withContext(Dispatchers.Default) {
        if (_state.value.isRunning) return@withContext

        modelManager.refreshAllStates()
        val offlineEngines = listOf(
            SttEngineType.SENSE_VOICE,
            SttEngineType.ZIPFORMER_KO,
            SttEngineType.WHISPER_TINY,
            SttEngineType.WHISPER_BASE,
            SttEngineType.WHISPER_SMALL,
            SttEngineType.WHISPER_TURBO
        ).filter { engine ->
            val id = engine.modelId
            id != null && modelManager.isModelReady(id)
        }

        if (offlineEngines.isEmpty()) {
            _state.value = BenchmarkUiState(
                isRunning = false,
                progressLabel = "No offline STT models downloaded yet."
            )
            return@withContext
        }

        _state.value = BenchmarkUiState(
            isRunning = true,
            progressLabel = "Loading ${clips.size} Korean audio clips..."
        )

        val loadedAudio = clips.map { clip ->
            clip to WavReader.readAssetWav(context, clip.assetPath)
        }

        val translator = pipeline.getTranslationEngine(TranslationEngineType.ML_KIT)
        val summaries = mutableListOf<EngineBenchmarkSummary>()

        Log.i(TAG, "=== Starting On-Device Korean Benchmark (${offlineEngines.size} engines, ${clips.size} clips) ===")

        for (engineType in offlineEngines) {
            val stt = pipeline.getSttEngine(engineType) ?: continue
            _state.value = _state.value.copy(
                progressLabel = "Initializing ${engineType.displayName}..."
            )

            val initResult = stt.initialize(SupportedLanguage.KOREAN, directToEnglish = false)
            if (initResult.isFailure) {
                val err = initResult.exceptionOrNull()?.message ?: "Init failed"
                Log.e(TAG, "[${engineType.shortName}] Init failed: $err")
                summaries.add(
                    EngineBenchmarkSummary(
                        engine = engineType,
                        averageAccuracyPercent = 0f,
                        averageLatencyMs = 0L,
                        clipResults = loadedAudio.map { (clip, audio) ->
                            ClipBenchmarkResult(
                                clip = clip,
                                durationMs = audio.durationMs,
                                recognizedText = "",
                                translatedText = "",
                                accuracyPercent = if (clip.expectedKorean != null) 0f else null,
                                latencyMs = 0L,
                                error = err
                            )
                        }
                    )
                )
                continue
            }

            val clipResults = mutableListOf<ClipBenchmarkResult>()
            for ((clip, audio) in loadedAudio) {
                _state.value = _state.value.copy(
                    progressLabel = "Testing ${engineType.shortName}: ${clip.title}..."
                )

                val result = runCatching {
                    stt.transcribe(
                        samples = audio.samples,
                        sampleRate = audio.sampleRate,
                        language = SupportedLanguage.KOREAN,
                        directToEnglish = false
                    )
                }

                if (result.isSuccess) {
                    val sttOut = result.getOrThrow()
                    val acc = clip.expectedKorean?.let { expected ->
                        AccuracyMetrics.characterAccuracyPercent(expected, sttOut.text)
                    }
                    val translated = if (sttOut.text.isNotBlank() && translator != null) {
                        runCatching {
                            translator.translate(
                                sttOut.text,
                                SupportedLanguage.KOREAN,
                                SupportedLanguage.ENGLISH
                            ).text
                        }.getOrDefault("")
                    } else {
                        ""
                    }

                    Log.i(
                        TAG,
                        "[${engineType.shortName}] ${clip.id} | acc=${acc?.let { "%.1f%%".format(it) } ?: "N/A"} | " +
                            "${sttOut.latencyMs}ms | STT=\"${sttOut.text}\" | EN=\"$translated\""
                    )

                    clipResults.add(
                        ClipBenchmarkResult(
                            clip = clip,
                            durationMs = audio.durationMs,
                            recognizedText = sttOut.text,
                            translatedText = translated,
                            accuracyPercent = acc,
                            latencyMs = sttOut.latencyMs
                        )
                    )
                } else {
                    val err = result.exceptionOrNull()?.message ?: "Transcribe error"
                    Log.e(TAG, "[${engineType.shortName}] ${clip.id} ERROR: $err")
                    clipResults.add(
                        ClipBenchmarkResult(
                            clip = clip,
                            durationMs = audio.durationMs,
                            recognizedText = "",
                            translatedText = "",
                            accuracyPercent = if (clip.expectedKorean != null) 0f else null,
                            latencyMs = 0L,
                            error = err
                        )
                    )
                }
            }

            val scored = clipResults.mapNotNull { it.accuracyPercent }
            val avgAcc = if (scored.isNotEmpty()) scored.average().toFloat() else 0f
            val avgLat = if (clipResults.isNotEmpty()) {
                clipResults.map { it.latencyMs }.average().toLong()
            } else {
                0L
            }

            summaries.add(
                EngineBenchmarkSummary(
                    engine = engineType,
                    averageAccuracyPercent = avgAcc,
                    averageLatencyMs = avgLat,
                    clipResults = clipResults
                )
            )
            Log.i(TAG, ">>> SUMMARY [${engineType.shortName}]: AvgAcc=${"%.1f".format(avgAcc)}% | AvgLatency=${avgLat}ms")
        }

        val ranked = summaries.sortedByDescending { it.averageAccuracyPercent }
        Log.i(TAG, "=== Benchmark Complete ===")

        _state.value = BenchmarkUiState(
            isRunning = false,
            progressLabel = "Done — tested ${ranked.size} engines across ${clips.size} clips.",
            summaries = ranked
        )
    }

    private companion object {
        const val TAG = "BenchmarkRunner"
    }
}
