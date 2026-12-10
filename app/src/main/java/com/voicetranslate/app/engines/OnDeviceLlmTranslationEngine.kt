package com.voicetranslate.app.engines

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.voicetranslate.app.core.ApiLogStore
import com.voicetranslate.app.core.AppSettings
import com.voicetranslate.app.core.LlmBackend
import com.voicetranslate.app.core.SettingsRepository
import com.voicetranslate.app.core.SupportedLanguage
import com.voicetranslate.app.core.TranslationEngine
import com.voicetranslate.app.core.TranslationEngineType
import com.voicetranslate.app.core.TranslationResult
import com.voicetranslate.app.models.ModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class OnDeviceLlmTranslationEngine(
    private val context: Context,
    private val modelManager: ModelManager,
    private val settingsRepository: SettingsRepository,
    private val apiLogStore: ApiLogStore
) : TranslationEngine {

    override val type: TranslationEngineType = TranslationEngineType.ON_DEVICE_LLM

    private val mutex = Mutex()
    @Volatile
    private var llmInference: LlmInference? = null
    private var loadedPath: String? = null
    private var cachedApiModel: Pair<String, String>? = null
    private val resolvedEffortMode = mutableMapOf<String, String?>()

    override val isLoaded: Boolean
        get() = llmInference != null

    override suspend fun initialize(
        source: SupportedLanguage,
        target: SupportedLanguage
    ): Result<Unit> = withContext(Dispatchers.Default) {
        val settings = settingsRepository.settingsFlow.first()
        mutex.withLock {
            runCatching {
                if (settings.llmBackend != LlmBackend.ON_DEVICE_MEDIAPIPE) {
                    releaseMediaPipeLocked()
                    return@runCatching
                }

                val path = modelManager.resolveLlmModelPath()
                    ?: throw IllegalStateException(
                        "No LLM .task/.bin model imported. Open Models tab to import one, " +
                            "or switch LLM Backend to LM Studio / Ollama."
                    )

                if (llmInference != null && loadedPath == path) {
                    return@runCatching
                }

                releaseMediaPipeLocked()

                val options = LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(path)
                    .setMaxTokens(512)
                    .build()

                llmInference = LlmInference.createFromOptions(context, options)
                loadedPath = path
            }
        }
    }

    override suspend fun translate(
        text: String,
        source: SupportedLanguage,
        target: SupportedLanguage
    ): TranslationResult = withContext(Dispatchers.Default) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return@withContext TranslationResult("", 0L)

        val settings = settingsRepository.settingsFlow.first()
        if (settings.llmBackend == LlmBackend.ON_DEVICE_MEDIAPIPE) {
            translateWithMediaPipe(trimmed, source, target, settings)
        } else {
            translateWithOpenAiApi(trimmed, source, target, settings)
        }
    }

    private suspend fun translateWithMediaPipe(
        trimmed: String,
        source: SupportedLanguage,
        target: SupportedLanguage,
        settings: AppSettings
    ): TranslationResult {
        initialize(source, target).getOrThrow()

        return mutex.withLock {
            val active = llmInference ?: throw IllegalStateException("Local LLM not initialized")
            val systemPrompt = buildSystemPrompt(source, target, settings.llmUncensoredSlang)
            val prompt = "$systemPrompt\n\nText: $trimmed\nTranslation:"

            val startNs = System.nanoTime()
            val raw = active.generateResponse(prompt).orEmpty()
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

            TranslationResult(
                text = cleanLlmOutput(raw.removePrefix("Translation:")),
                latencyMs = elapsedMs
            )
        }
    }

    private suspend fun translateWithOpenAiApi(
        trimmed: String,
        source: SupportedLanguage,
        target: SupportedLanguage,
        settings: AppSettings
    ): TranslationResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            releaseMediaPipeLocked()

            val rawBase = settings.llmApiBaseUrl.ifBlank { settings.llmBackend.defaultBaseUrl }
            val v1Base = normalizeOpenAiBaseUrl(rawBase)
            val endpoint = "$v1Base/chat/completions"
            val modelName = resolveApiModel(v1Base, settings)
            val systemPrompt = buildSystemPrompt(source, target, settings.llmUncensoredSlang)

            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", trimmed))
            }

            val isGoogleOrThinking = v1Base.contains("generativelanguage.googleapis.com", ignoreCase = true) ||
                modelName.contains("gemma-4", ignoreCase = true) ||
                modelName.contains("gemini", ignoreCase = true)

            val effortKey = "$v1Base|$modelName"
            val effortCandidates: List<String?> = if (!isGoogleOrThinking) {
                listOf(null)
            } else if (resolvedEffortMode.containsKey(effortKey)) {
                listOf(resolvedEffortMode[effortKey])
            } else {
                listOf("none", "minimal", null)
            }

            val startNs = System.nanoTime()
            var lastError: IllegalStateException? = null
            var result: TranslationResult? = null
            for (effort in effortCandidates) {
                val bodyJson = JSONObject().apply {
                    put("model", modelName)
                    put("messages", messages)
                    put("temperature", 0.2)
                    put("max_tokens", 512)
                    put("stream", false)
                    if (effort != null) {
                        put("reasoning_effort", effort)
                    }
                }
                val bodyStr = bodyJson.toString(2)

                val reqBuilder = Request.Builder()
                    .url(endpoint)
                    .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                if (settings.llmApiKey.isNotBlank()) {
                    reqBuilder.addHeader("Authorization", "Bearer ${settings.llmApiKey.trim()}")
                }

                val attemptStartNs = System.nanoTime()
                try {
                    apiClient.newCall(reqBuilder.build()).execute().use { resp ->
                        val respText = resp.body?.string().orEmpty()
                        val attemptMs = (System.nanoTime() - attemptStartNs) / 1_000_000L
                        if (!resp.isSuccessful) {
                            val summary = extractConciseApiError(resp.code, respText)
                            apiLogStore.record(
                                method = "POST",
                                url = endpoint,
                                model = modelName,
                                effort = effort,
                                statusCode = resp.code,
                                latencyMs = attemptMs,
                                isError = true,
                                requestBody = bodyStr,
                                responseBody = respText,
                                errorMessage = summary
                            )
                            if (resp.code == 400 && effort != null) {
                                lastError = IllegalStateException(summary)
                                return@use
                            }
                            throw IllegalStateException(summary)
                        }
                        if (isGoogleOrThinking) {
                            resolvedEffortMode[effortKey] = effort
                        }
                        apiLogStore.record(
                            method = "POST",
                            url = endpoint,
                            model = modelName,
                            effort = effort,
                            statusCode = resp.code,
                            latencyMs = attemptMs,
                            isError = false,
                            requestBody = bodyStr,
                            responseBody = respText
                        )
                        val payload = JSONObject(respText)
                        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                        val choices = payload.optJSONArray("choices")
                        val rawContent = if (choices != null && choices.length() > 0) {
                            choices.getJSONObject(0).optJSONObject("message")?.optString("content", "").orEmpty()
                        } else {
                            ""
                        }
                        result = TranslationResult(
                            text = cleanLlmOutput(rawContent),
                            latencyMs = elapsedMs
                        )
                    }
                } catch (ise: IllegalStateException) {
                    throw ise
                } catch (e: Exception) {
                    val attemptMs = (System.nanoTime() - attemptStartNs) / 1_000_000L
                    apiLogStore.record(
                        method = "POST",
                        url = endpoint,
                        model = modelName,
                        effort = effort,
                        statusCode = null,
                        latencyMs = attemptMs,
                        isError = true,
                        requestBody = bodyStr,
                        responseBody = "",
                        errorMessage = "${e.javaClass.simpleName}: ${e.message}"
                    )
                    throw e
                }
                if (result != null) break
            }
            result ?: throw (lastError ?: IllegalStateException("LLM API request failed"))
        }
    }

    private suspend fun resolveApiModel(v1Base: String, settings: AppSettings): String {
        val explicit = settings.llmApiModel.trim()
        if (explicit.isNotEmpty()) return explicit

        cachedApiModel?.let { (cachedBase, cachedModel) ->
            if (cachedBase == v1Base) return cachedModel
        }

        val fetched = fetchApiModels(v1Base, settings.llmApiKey, apiLogStore).getOrNull()
        if (!fetched.isNullOrEmpty()) {
            cachedApiModel = v1Base to fetched.first()
            return fetched.first()
        }

        return if (settings.llmBackend == LlmBackend.OLLAMA) "qwen2.5:3b" else "local-model"
    }

    private fun releaseMediaPipeLocked() {
        runCatching { llmInference?.close() }
        llmInference = null
        loadedPath = null
    }

    override fun release() {
        releaseMediaPipeLocked()
    }

    companion object {
        private val THINK_BLOCK_RE = Regex(
            "<(?:think|thought)>.*?</(?:think|thought)>|<\\|channel>thought.*?<channel\\|>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val CLOSE_THINK_TAG_RE = Regex(
            "</(?:think|thought)>|<channel\\|>",
            RegexOption.IGNORE_CASE
        )
        private val OPEN_THINK_TAG_RE = Regex(
            "<(?:think|thought)>|<\\|channel>thought",
            RegexOption.IGNORE_CASE
        )
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private val apiClient = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        fun normalizeOpenAiBaseUrl(url: String): String {
            var clean = url.trim().trimEnd('/')
            if (clean.isEmpty()) return "http://127.0.0.1:1234/v1"
            for (suffix in listOf("/chat/completions", "/completions", "/models")) {
                if (clean.lowercase().endsWith(suffix)) {
                    clean = clean.dropLast(suffix.length).trimEnd('/')
                }
            }
            val afterScheme = if ("://" in clean) clean.substringAfter("://") else clean
            val pathPart = if ('/' in afterScheme) afterScheme.substringAfter('/') else ""
            val hasVersion = pathPart.split('/').any {
                val lower = it.lowercase()
                lower.startsWith("v1") || lower.startsWith("v2")
            }
            if (pathPart.isEmpty() || !hasVersion) {
                clean = "$clean/v1"
            }
            return clean
        }

        private fun extractConciseApiError(code: Int, respText: String): String {
            val parsedMsg = runCatching {
                val root = JSONObject(respText)
                root.optJSONObject("error")?.optString("message")
                    ?.takeIf { it.isNotBlank() }
                    ?: root.optString("message").takeIf { it.isNotBlank() }
            }.getOrNull()
            val detail = (parsedMsg ?: respText).replace('\n', ' ').trim().take(180)
            return if (detail.isNotBlank()) {
                "LLM API HTTP $code: $detail (see History → API Logs)"
            } else {
                "LLM API HTTP $code (see History → API Logs)"
            }
        }

        suspend fun fetchApiModels(
            baseUrl: String,
            apiKey: String = "",
            apiLogStore: ApiLogStore? = null
        ): Result<List<String>> =
            withContext(Dispatchers.IO) {
                runCatching {
                    val v1Base = normalizeOpenAiBaseUrl(baseUrl)
                    val url = "$v1Base/models"
                    val reqBuilder = Request.Builder().url(url).get()
                    if (apiKey.isNotBlank()) {
                        reqBuilder.addHeader("Authorization", "Bearer ${apiKey.trim()}")
                    }
                    val startNs = System.nanoTime()
                    try {
                        apiClient.newCall(reqBuilder.build()).execute().use { resp ->
                            val respText = resp.body?.string().orEmpty()
                            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                            if (!resp.isSuccessful) {
                                val summary = extractConciseApiError(resp.code, respText)
                                apiLogStore?.record(
                                    method = "GET",
                                    url = url,
                                    model = "",
                                    statusCode = resp.code,
                                    latencyMs = elapsedMs,
                                    isError = true,
                                    responseBody = respText,
                                    errorMessage = summary
                                )
                                throw IllegalStateException(summary)
                            }
                            apiLogStore?.record(
                                method = "GET",
                                url = url,
                                model = "",
                                statusCode = resp.code,
                                latencyMs = elapsedMs,
                                isError = false,
                                responseBody = respText
                            )
                            val payload = JSONObject(respText)
                            val out = mutableListOf<String>()
                            val dataArr = payload.optJSONArray("data")
                            if (dataArr != null) {
                                for (i in 0 until dataArr.length()) {
                                    val id = dataArr.optJSONObject(i)?.optString("id").orEmpty()
                                    if (id.isNotBlank()) out.add(id)
                                }
                            }
                            if (out.isEmpty()) {
                                val modelsArr = payload.optJSONArray("models")
                                if (modelsArr != null) {
                                    for (i in 0 until modelsArr.length()) {
                                        val obj = modelsArr.optJSONObject(i)
                                        val id = obj?.optString("id").orEmpty()
                                            .ifBlank { obj?.optString("name").orEmpty() }
                                        if (id.isNotBlank()) out.add(id)
                                    }
                                }
                            }
                            out
                        }
                    } catch (ise: IllegalStateException) {
                        throw ise
                    } catch (e: Exception) {
                        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                        apiLogStore?.record(
                            method = "GET",
                            url = url,
                            model = "",
                            statusCode = null,
                            latencyMs = elapsedMs,
                            isError = true,
                            errorMessage = "${e.javaClass.simpleName}: ${e.message}"
                        )
                        throw e
                    }
                }
            }

        fun cleanLlmOutput(raw: String): String {
            var text = THINK_BLOCK_RE.replace(raw, "")
            // Handle orphan closing tag (e.g. Google OpenAI endpoint omitting opening <thought>)
            val lastClose = CLOSE_THINK_TAG_RE.findAll(text).lastOrNull()
            if (lastClose != null) {
                text = text.substring(lastClose.range.last + 1)
            }
            // Handle unclosed opening tag if output stopped mid-thought
            val firstOpen = OPEN_THINK_TAG_RE.find(text)
            if (firstOpen != null) {
                text = text.substring(0, firstOpen.range.first)
            }
            val stripped = text.trim().trim('"').trim()
            return stripped.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(" ")
        }

        fun buildSystemPrompt(
            source: SupportedLanguage,
            target: SupportedLanguage,
            uncensoredSlang: Boolean
        ): String {
            val srcName = if (source == SupportedLanguage.AUTO) {
                "spoken speech"
            } else {
                "spoken ${source.displayName}"
            }
            val tgtName = target.displayName
            return if (uncensoredSlang) {
                "You are a live stream subtitle translator converting $srcName into natural $tgtName. " +
                    "Preserve casual speech (banmal), internet/idol slang, hype reactions, and profanity/swearing " +
                    "(such as 씨발, 개빡치네, 미쳤다) faithfully and colloquially without censoring or softening them. " +
                    "Output ONLY the translated subtitle text on one clean line with no quotes, notes, or explanations."
            } else {
                "You are a live stream subtitle translator converting $srcName into natural $tgtName. " +
                    "Keep casual spoken phrasing natural while keeping strong profanity mild. " +
                    "Output ONLY the translated subtitle text with no quotes, notes, or explanations."
            }
        }
    }
}
