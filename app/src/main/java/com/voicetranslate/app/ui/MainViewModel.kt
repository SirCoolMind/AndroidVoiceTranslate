package com.voicetranslate.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voicetranslate.app.benchmark.BenchmarkClip
import com.voicetranslate.app.benchmark.BenchmarkUiState
import com.voicetranslate.app.core.AppContainer
import com.voicetranslate.app.core.AppSettings
import com.voicetranslate.app.core.AudioSourceMode
import com.voicetranslate.app.core.SttEngineType
import com.voicetranslate.app.core.SupportedLanguage
import com.voicetranslate.app.core.TranscriptEntry
import com.voicetranslate.app.core.TranslationEngineType
import com.voicetranslate.app.engines.PipelineUiState
import com.voicetranslate.app.models.ModelState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = AppContainer.get(application)

    val settings: StateFlow<AppSettings> = container.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val pipelineState: StateFlow<PipelineUiState> = container.pipeline.state

    val modelStates: StateFlow<Map<String, ModelState>> = container.modelManager.states

    val transcripts: StateFlow<List<TranscriptEntry>> = container.transcriptStore.entries

    val benchmarkState: StateFlow<BenchmarkUiState> = container.benchmarkRunner.state

    val benchmarkClips: List<BenchmarkClip> = container.benchmarkRunner.clips

    fun runBenchmark() {
        viewModelScope.launch {
            container.benchmarkRunner.runAllDownloadedEngines()
        }
    }

    fun refreshModelStates() {
        container.modelManager.refreshAllStates()
    }

    fun setSourceLanguage(lang: SupportedLanguage) = updateSettings {
        it.copy(sourceLanguage = lang)
    }

    fun setTargetLanguage(lang: SupportedLanguage) = updateSettings {
        it.copy(targetLanguage = lang)
    }

    fun setSttEngine(engine: SttEngineType) = updateSettings {
        it.copy(sttEngine = engine)
    }

    fun setTranslationEngine(engine: TranslationEngineType) = updateSettings {
        it.copy(translationEngine = engine)
    }

    fun setAudioSource(mode: AudioSourceMode) = updateSettings {
        it.copy(audioSource = mode)
    }

    fun setVadMaxChunkSeconds(seconds: Float) = updateSettings {
        it.copy(vadMaxChunkSeconds = seconds)
    }

    fun setVadMinSilenceSeconds(seconds: Float) = updateSettings {
        it.copy(vadMinSilenceSeconds = seconds)
    }

    fun setShowOriginalText(show: Boolean) = updateSettings {
        it.copy(showOriginalText = show)
    }

    fun setShowRomanization(show: Boolean) = updateSettings {
        it.copy(showRomanization = show)
    }

    fun setShowLatencyBadge(show: Boolean) = updateSettings {
        it.copy(showLatencyBadge = show)
    }

    fun setOverlayFontSize(sizeSp: Float) = updateSettings {
        it.copy(overlayFontSizeSp = sizeSp)
    }

    fun setOverlayOpacity(opacity: Float) = updateSettings {
        it.copy(overlayOpacity = opacity)
    }

    fun downloadModel(modelId: String, customUrl: String? = null) {
        container.modelManager.startDownload(modelId, customUrl)
    }

    fun cancelDownload(modelId: String) {
        container.modelManager.cancelDownload(modelId)
    }

    fun deleteModel(modelId: String) {
        container.modelManager.deleteModel(modelId)
    }

    fun importLocalModel(modelId: String, uri: Uri) {
        viewModelScope.launch {
            container.modelManager.importLocalFile(modelId, uri)
        }
    }

    fun clearHistory() {
        container.transcriptStore.clear()
    }

    fun exportTranscriptsText(): String = container.transcriptStore.exportAsText()

    private fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            container.settingsRepository.update(transform)
        }
    }
}
