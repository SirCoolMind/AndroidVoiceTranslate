package com.voicetranslate.app.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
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
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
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
            overlayOpacity = prefs[Keys.OVERLAY_OPACITY] ?: 0.84f
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs ->
            val current = AppSettings(
                sourceLanguage = SupportedLanguage.fromCode(prefs[Keys.SOURCE_LANG], SupportedLanguage.KOREAN),
                targetLanguage = SupportedLanguage.fromCode(prefs[Keys.TARGET_LANG], SupportedLanguage.ENGLISH),
                sttEngine = prefs[Keys.STT_ENGINE]?.let { runCatching { SttEngineType.valueOf(it) }.getOrNull() } ?: SttEngineType.SENSE_VOICE,
                translationEngine = prefs[Keys.TRANSLATION_ENGINE]?.let { runCatching { TranslationEngineType.valueOf(it) }.getOrNull() } ?: TranslationEngineType.ML_KIT,
                audioSource = prefs[Keys.AUDIO_SOURCE]?.let { runCatching { AudioSourceMode.valueOf(it) }.getOrNull() } ?: AudioSourceMode.INTERNAL_AUDIO,
                vadMaxChunkSeconds = prefs[Keys.VAD_MAX_CHUNK_SEC] ?: 6.0f,
                vadMinSilenceSeconds = prefs[Keys.VAD_MIN_SILENCE_SEC] ?: 0.35f,
                showOriginalText = prefs[Keys.SHOW_ORIGINAL] ?: true,
                showRomanization = prefs[Keys.SHOW_ROMANIZATION] ?: true,
                showLatencyBadge = prefs[Keys.SHOW_LATENCY] ?: true,
                overlayFontSizeSp = prefs[Keys.OVERLAY_FONT_SIZE] ?: 17f,
                overlayOpacity = prefs[Keys.OVERLAY_OPACITY] ?: 0.84f
            )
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
        }
    }
}
