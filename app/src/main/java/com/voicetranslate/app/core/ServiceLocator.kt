package com.voicetranslate.app.core

import android.content.Context
import com.voicetranslate.app.benchmark.BenchmarkRunner
import com.voicetranslate.app.engines.TranslationPipeline
import com.voicetranslate.app.models.ModelManager

class AppContainer(context: Context) {
    val settingsRepository = SettingsRepository(context)
    val modelManager = ModelManager(context)
    val transcriptStore = TranscriptStore()
    val apiLogStore = ApiLogStore(context)
    val pipeline = TranslationPipeline(
        context = context,
        settingsRepository = settingsRepository,
        modelManager = modelManager,
        transcriptStore = transcriptStore,
        apiLogStore = apiLogStore
    )
    val benchmarkRunner = BenchmarkRunner(
        context = context,
        modelManager = modelManager,
        pipeline = pipeline
    )

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun get(context: Context): AppContainer =
            instance ?: synchronized(this) {
                instance ?: AppContainer(context.applicationContext).also { instance = it }
            }
    }
}
