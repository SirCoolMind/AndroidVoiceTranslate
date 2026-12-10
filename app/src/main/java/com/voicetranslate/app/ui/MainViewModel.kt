package com.voicetranslate.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voicetranslate.app.benchmark.BenchmarkClip
import com.voicetranslate.app.benchmark.BenchmarkUiState
import com.voicetranslate.app.core.ApiLogEntry
import com.voicetranslate.app.core.AppContainer
import com.voicetranslate.app.core.AppSettings
import com.voicetranslate.app.core.AudioSourceMode
import com.voicetranslate.app.core.LlmBackend
import com.voicetranslate.app.core.RuntimeResourceSnapshot
import com.voicetranslate.app.core.SttEngineType
import com.voicetranslate.app.core.SupportedLanguage
import com.voicetranslate.app.core.TranscriptEntry
import com.voicetranslate.app.core.TranslationEngineType
import com.voicetranslate.app.engines.OnDeviceLlmTranslationEngine
import com.voicetranslate.app.engines.PipelineUiState
import com.voicetranslate.app.models.ModelState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = AppContainer.get(application)

    val settings: StateFlow<AppSettings> = container.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val pipelineState: StateFlow<PipelineUiState> = container.pipeline.state

    val modelStates: StateFlow<Map<String, ModelState>> = container.modelManager.states

    val transcripts: StateFlow<List<TranscriptEntry>> = container.transcriptStore.entries

    val apiLogs: StateFlow<List<ApiLogEntry>> = container.apiLogStore.entries

    val apiLogFilePath: String = container.apiLogStore.primaryLogPath

    val benchmarkState: StateFlow<BenchmarkUiState> = container.benchmarkRunner.state

    val benchmarkClips: List<BenchmarkClip> = container.benchmarkRunner.clips

    private val _runtimeSnapshot = MutableStateFlow(RuntimeResourceSnapshot())
    val runtimeSnapshot: StateFlow<RuntimeResourceSnapshot> = _runtimeSnapshot.asStateFlow()

    private val _fetchedApiModels = MutableStateFlow<List<String>>(emptyList())
    val fetchedApiModels: StateFlow<List<String>> = _fetchedApiModels.asStateFlow()

    private val _apiFetchStatus = MutableStateFlow("")
    val apiFetchStatus: StateFlow<String> = _apiFetchStatus.asStateFlow()

    private val _isFetchingApiModels = MutableStateFlow(false)
    val isFetchingApiModels: StateFlow<Boolean> = _isFetchingApiModels.asStateFlow()

    init {
        viewModelScope.launch {
            while (isActive) {
                refreshRuntimeSnapshot()
                delay(2_000L)
            }
        }
    }

    fun refreshRuntimeSnapshot() {
        viewModelScope.launch {
            val snap = withContext(Dispatchers.Default) {
                container.pipeline.getRuntimeSnapshot()
            }
            _runtimeSnapshot.value = snap
        }
    }

    fun runBenchmark() {
        viewModelScope.launch {
            container.benchmarkRunner.runAllDownloadedEngines()
            refreshRuntimeSnapshot()
        }
    }

    fun refreshModelStates() {
        container.modelManager.refreshAllStates()
    }

    fun togglePause() {
        container.pipeline.togglePause()
        refreshRuntimeSnapshot()
    }

    fun unloadAllModels() {
        container.pipeline.unloadAllModels()
        refreshRuntimeSnapshot()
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

    fun setLlmBackend(backend: LlmBackend) = updateSettings { cur ->
        val knownDefaults = LlmBackend.entries.map { it.defaultBaseUrl }.toSet()
        val nextUrl = if (backend.defaultBaseUrl.isNotEmpty() &&
            (cur.llmApiBaseUrl.isBlank() || cur.llmApiBaseUrl in knownDefaults)
        ) {
            backend.defaultBaseUrl
        } else {
            cur.llmApiBaseUrl
        }
        cur.copy(llmBackend = backend, llmApiBaseUrl = nextUrl)
    }

    fun setLlmApiBaseUrl(url: String) = updateSettings {
        it.copy(llmApiBaseUrl = url)
    }

    fun setLlmApiModel(model: String) = updateSettings {
        it.copy(llmApiModel = model)
    }

    fun setLlmApiKey(key: String) = updateSettings {
        it.copy(llmApiKey = key)
    }

    fun setLlmUncensoredSlang(uncensored: Boolean) = updateSettings {
        it.copy(llmUncensoredSlang = uncensored)
    }

    fun fetchLlmApiModels() {
        val current = settings.value
        val baseUrl = current.llmApiBaseUrl.ifBlank { current.llmBackend.defaultBaseUrl }
        if (baseUrl.isBlank()) {
            _apiFetchStatus.value = "Enter a base URL first."
            return
        }
        _isFetchingApiModels.value = true
        _apiFetchStatus.value = "Querying $baseUrl..."
        viewModelScope.launch {
            val res = OnDeviceLlmTranslationEngine.fetchApiModels(
                baseUrl = baseUrl,
                apiKey = current.llmApiKey,
                apiLogStore = container.apiLogStore
            )
            _isFetchingApiModels.value = false
            res.onSuccess { models ->
                _fetchedApiModels.value = models
                if (models.isEmpty()) {
                    _apiFetchStatus.value = "Connected, but server returned 0 loaded models."
                } else {
                    _apiFetchStatus.value = "Found ${models.size} model(s)."
                    if (settings.value.llmApiModel.isBlank()) {
                        setLlmApiModel(models.first())
                    }
                }
            }.onFailure { err ->
                _apiFetchStatus.value = "Failed: ${err.message ?: "Cannot reach server"}"
            }
        }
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

    fun clearApiLogs() {
        container.apiLogStore.clear()
    }

    fun exportApiLogsText(errorsOnly: Boolean): String =
        container.apiLogStore.exportAsText(errorsOnly)

    private fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            container.settingsRepository.update(transform)
            refreshRuntimeSnapshot()
        }
    }
}
