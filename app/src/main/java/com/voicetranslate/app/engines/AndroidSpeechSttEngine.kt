package com.voicetranslate.app.engines

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.voicetranslate.app.core.SttEngine
import com.voicetranslate.app.core.SttEngineType
import com.voicetranslate.app.core.SttResult
import com.voicetranslate.app.core.SupportedLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

class AndroidSpeechSttEngine(
    private val context: Context
) : SttEngine {

    override val type: SttEngineType = SttEngineType.ANDROID_SPEECH
    override val isLoaded: Boolean = false

    override suspend fun initialize(
        language: SupportedLanguage,
        directToEnglish: Boolean
    ): Result<Unit> = withContext(Dispatchers.Main) {
        runCatching {
            val available = SpeechRecognizer.isRecognitionAvailable(context) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
            if (!available) {
                throw IllegalStateException("Android SpeechRecognizer is not available on this device.")
            }
        }
    }

    override suspend fun transcribe(
        samples: FloatArray,
        sampleRate: Int,
        language: SupportedLanguage,
        directToEnglish: Boolean
    ): SttResult {
        throw UnsupportedOperationException(
            "Android SpeechRecognizer uses live microphone streaming rather than PCM buffers."
        )
    }

    fun listenContinuously(language: SupportedLanguage): Flow<SttResult> = callbackFlow {
        var recognizer: SpeechRecognizer? = null
        var utteranceStartMs = System.currentTimeMillis()
        var closed = false

        fun createRecognizer(): SpeechRecognizer {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        }

        fun startListening() {
            if (closed || !isActive) return
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.bcp47)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            utteranceStartMs = System.currentTimeMillis()
            runCatching { recognizer?.startListening(intent) }
        }

        val active = createRecognizer()
        recognizer = active
        active.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                utteranceStartMs = System.currentTimeMillis()
            }

            override fun onBeginningOfSpeech() {
                utteranceStartMs = System.currentTimeMillis()
            }

            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                if (!closed && isActive) {
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                        { startListening() },
                        300L
                    )
                }
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull()?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    val latency = (System.currentTimeMillis() - utteranceStartMs).coerceAtLeast(1L)
                    trySend(SttResult(text = text, latencyMs = latency))
                }
                if (!closed && isActive) {
                    startListening()
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        delay(100L)
        startListening()

        awaitClose {
            closed = true
            runCatching {
                recognizer?.stopListening()
                recognizer?.destroy()
            }
            recognizer = null
        }
    }.flowOn(Dispatchers.Main)

    override fun release() {
        // Lifecycle managed by listenContinuously flow
    }
}
