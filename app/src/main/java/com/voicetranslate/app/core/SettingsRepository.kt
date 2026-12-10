package com.voicetranslate.app.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "voice_translate_prefs")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val SOURCE_LANG = stringPreferencesKey("source_lang")
        val TARGET_LANG = stringPreferencesKey("target_lang")
        val STT_ENGINE = stringPreferencesKey("stt_engine")
        val TRANSLATION_ENGINE = stringPreferencesKey("translation_engine")
        val AUDIO_SOURCE = stringPreferencesKey("audio_source")
        val VAD_MAX_CHUNK_SEC = floatPreferencesKey("vad_max_chunk_sec")
        val VAD_MIN_SILENCE_SEC = floatPreferencesKey("vad_min_silence_sec")
        val SHOW_ORIGINAL = booleanPreferencesKey("show_original")
        val SHOW_ROMANIZATION = booleanPreferencesKey("show_romanization")
        val SHOW_LATENCY = booleanPreferencesKey("show_latency")
        val OVERLAY_FONT_SIZE = floatPreferencesKey("overlay_font_size")
        val OVERLAY_OPACITY = floatPreferencesKey("overlay_opacity")
        val OVERLAY_WIDTH_DP = intPreferencesKey("overlay_width_dp")
        val OVERLAY_HEIGHT_DP = intPreferencesKey("overlay_height_dp")
        val LLM_BACKEND = stringPreferencesKey("llm_backend")
        val LLM_API_BASE_URL = stringPreferencesKey("llm_api_base_url")
        val LLM_API_MODEL = stringPreferencesKey("llm_api_model")
        val LLM_API_KEY = stringPreferencesKey("llm_api_key")
        val LLM_UNCENSORED_SLANG = booleanPreferencesKey("llm_uncensored_slang")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        fromPrefs(prefs)
    }

    private fun fromPrefs(prefs: Preferences): AppSettings = AppSettings(
        sourceLanguage = SupportedLanguage.fromCode(
            prefs[Keys.SOURCE_LANG],
            SupportedLanguage.KOREAN
        ),
        targetLanguage = SupportedLanguage.fromCode(
            prefs[Keys.TARGET_LANG],
            SupportedLanguage.ENGLISH
        ),
        sttEngine = prefs[Keys.STT_ENGINE]?.let {
            runCatching { SttEngineType.valueOf(it) }.getOrNull()
        } ?: SttEngineType.SENSE_VOICE,
        translationEngine = prefs[Keys.TRANSLATION_ENGINE]?.let {
            runCatching { TranslationEngineType.valueOf(it) }.getOrNull()
        } ?: TranslationEngineType.ML_KIT,
        audioSource = prefs[Keys.AUDIO_SOURCE]?.let {
            runCatching { AudioSourceMode.valueOf(it) }.getOrNull()
        } ?: AudioSourceMode.INTERNAL_AUDIO,
        vadMaxChunkSeconds = prefs[Keys.VAD_MAX_CHUNK_SEC] ?: 6.0f,
        vadMinSilenceSeconds = prefs[Keys.VAD_MIN_SILENCE_SEC] ?: 0.35f,
        showOriginalText = prefs[Keys.SHOW_ORIGINAL] ?: true,
        showRomanization = prefs[Keys.SHOW_ROMANIZATION] ?: true,
        showLatencyBadge = prefs[Keys.SHOW_LATENCY] ?: true,
        overlayFontSizeSp = prefs[Keys.OVERLAY_FONT_SIZE] ?: 17f,
        overlayOpacity = prefs[Keys.OVERLAY_OPACITY] ?: 0.84f,
        overlayWidthDp = prefs[Keys.OVERLAY_WIDTH_DP] ?: 350,
        overlayHeightDp = prefs[Keys.OVERLAY_HEIGHT_DP] ?: 220,
        llmBackend = prefs[Keys.LLM_BACKEND]?.let {
            runCatching { LlmBackend.valueOf(it) }.getOrNull()
        } ?: LlmBackend.ON_DEVICE_MEDIAPIPE,
        llmApiBaseUrl = prefs[Keys.LLM_API_BASE_URL] ?: "http://127.0.0.1:1234/v1",
        llmApiModel = prefs[Keys.LLM_API_MODEL] ?: "",
        llmApiKey = prefs[Keys.LLM_API_KEY] ?: "",
        llmUncensoredSlang = prefs[Keys.LLM_UNCENSORED_SLANG] ?: true
    )

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs ->
            val current = fromPrefs(prefs)
            val updated = transform(current)
            prefs[Keys.SOURCE_LANG] = updated.sourceLanguage.code
            prefs[Keys.TARGET_LANG] = updated.targetLanguage.code
            prefs[Keys.STT_ENGINE] = updated.sttEngine.name
            prefs[Keys.TRANSLATION_ENGINE] = updated.translationEngine.name
            prefs[Keys.AUDIO_SOURCE] = updated.audioSource.name
            prefs[Keys.VAD_MAX_CHUNK_SEC] = updated.vadMaxChunkSeconds.coerceIn(2.0f, 15.0f)
            prefs[Keys.VAD_MIN_SILENCE_SEC] = updated.vadMinSilenceSeconds.coerceIn(0.2f, 2.0f)
            prefs[Keys.SHOW_ORIGINAL] = updated.showOriginalText
            prefs[Keys.SHOW_ROMANIZATION] = updated.showRomanization
            prefs[Keys.SHOW_LATENCY] = updated.showLatencyBadge
            prefs[Keys.OVERLAY_FONT_SIZE] = updated.overlayFontSizeSp.coerceIn(13f, 26f)
            prefs[Keys.OVERLAY_OPACITY] = updated.overlayOpacity.coerceIn(0.4f, 0.98f)
            prefs[Keys.OVERLAY_WIDTH_DP] = updated.overlayWidthDp.coerceIn(240, 800)
            prefs[Keys.OVERLAY_HEIGHT_DP] = updated.overlayHeightDp.coerceIn(130, 700)
            prefs[Keys.LLM_BACKEND] = updated.llmBackend.name
            prefs[Keys.LLM_API_BASE_URL] = updated.llmApiBaseUrl
            prefs[Keys.LLM_API_MODEL] = updated.llmApiModel
            prefs[Keys.LLM_API_KEY] = updated.llmApiKey
            prefs[Keys.LLM_UNCENSORED_SLANG] = updated.llmUncensoredSlang
        }
    }
}
