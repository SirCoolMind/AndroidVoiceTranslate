package com.voicetranslate.app.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

class TranscriptStore {
    private val nextId = AtomicLong(1L)
    private val _entries = MutableStateFlow<List<TranscriptEntry>>(emptyList())
    val entries: StateFlow<List<TranscriptEntry>> = _entries.asStateFlow()

    fun add(
        originalText: String,
        translatedText: String,
        sttEngine: SttEngineType,
        translationEngine: TranslationEngineType,
        sttLatencyMs: Long,
        translationLatencyMs: Long,
        audioSource: AudioSourceMode
    ) {
        val entry = TranscriptEntry(
            id = nextId.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            originalText = originalText,
            translatedText = translatedText,
            sttEngine = sttEngine,
            translationEngine = translationEngine,
            sttLatencyMs = sttLatencyMs,
            translationLatencyMs = translationLatencyMs,
            audioSource = audioSource
        )
        _entries.update { current ->
            (listOf(entry) + current).take(MAX_ENTRIES)
        }
    }

    fun clear() {
        _entries.value = emptyList()
    }

    fun exportAsText(): String {
        val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        return _entries.value.reversed().joinToString("\n\n") { entry ->
            val time = formatter.format(Date(entry.timestampMs))
            buildString {
                append("[$time] ${entry.sttEngine.shortName} (${entry.sttLatencyMs}ms) -> ")
                append("${entry.translationEngine.shortName} (${entry.translationLatencyMs}ms) [${entry.audioSource.shortLabel}]\n")
                if (entry.originalText.isNotBlank()) {
                    append("SRC: ${entry.originalText}\n")
                }
                append("TR : ${entry.translatedText}")
            }
        }
    }

    private companion object {
        const val MAX_ENTRIES = 300
    }
}
