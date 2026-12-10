package com.voicetranslate.app.core

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class ApiLogEntry(
    val id: Long,
    val timestampMs: Long,
    val method: String,
    val url: String,
    val model: String,
    val effort: String?,
    val statusCode: Int?,
    val latencyMs: Long,
    val isError: Boolean,
    val requestBody: String,
    val responseBody: String,
    val errorMessage: String?
)

class ApiLogStore(context: Context) {

    private val nextId = AtomicLong(1L)
    private val fileLock = Any()

    private val internalLogFile: File = File(context.filesDir, "logs/api_requests.log").apply {
        parentFile?.mkdirs()
    }
    private val externalLogFile: File? = runCatching {
        context.getExternalFilesDir(null)?.let { base ->
            File(base, "logs/api_requests.log").apply { parentFile?.mkdirs() }
        }
    }.getOrNull()

    val primaryLogPath: String
        get() = (externalLogFile ?: internalLogFile).absolutePath

    private val _entries = MutableStateFlow<List<ApiLogEntry>>(emptyList())
    val entries: StateFlow<List<ApiLogEntry>> = _entries.asStateFlow()

    fun record(
        method: String,
        url: String,
        model: String,
        effort: String? = null,
        statusCode: Int? = null,
        latencyMs: Long = 0L,
        isError: Boolean,
        requestBody: String = "",
        responseBody: String = "",
        errorMessage: String? = null
    ) {
        val entry = ApiLogEntry(
            id = nextId.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            method = method,
            url = url,
            model = model,
            effort = effort,
            statusCode = statusCode,
            latencyMs = latencyMs,
            isError = isError,
            requestBody = requestBody,
            responseBody = responseBody,
            errorMessage = errorMessage
        )

        _entries.update { cur ->
            (listOf(entry) + cur).take(MAX_IN_MEMORY)
        }

        val formatted = formatEntry(entry)
        if (isError) {
            Log.e(TAG, formatted)
        } else {
            Log.i(TAG, "[$method $url] model=$model status=$statusCode (${latencyMs}ms)")
        }

        synchronized(fileLock) {
            appendToFile(internalLogFile, formatted)
            externalLogFile?.let { appendToFile(it, formatted) }
        }
    }

    fun clear() {
        _entries.value = emptyList()
        synchronized(fileLock) {
            runCatching { internalLogFile.writeText("") }
            externalLogFile?.let { runCatching { it.writeText("") } }
        }
    }

    fun exportAsText(errorsOnly: Boolean = false): String {
        val list = if (errorsOnly) {
            _entries.value.filter { it.isError }
        } else {
            _entries.value
        }
        return list.reversed().joinToString("\n") { formatEntry(it) }
    }

    private fun formatEntry(entry: ApiLogEntry): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        val ts = fmt.format(Date(entry.timestampMs))
        val statusLabel = entry.statusCode?.let { "HTTP $it" } ?: "NETWORK/ERR"
        return buildString {
            appendLine("============================================================")
            append("[$ts] ${if (entry.isError) "ERROR" else "OK"} | $statusLabel | ")
            append("${entry.method} ${entry.url} | model=${entry.model.ifBlank { "(auto)" }}")
            if (!entry.effort.isNullOrBlank()) append(" | effort=${entry.effort}")
            appendLine(" | ${entry.latencyMs}ms")
            if (!entry.errorMessage.isNullOrBlank()) {
                appendLine("Error: ${entry.errorMessage}")
            }
            if (entry.requestBody.isNotBlank()) {
                appendLine("Request:")
                appendLine(entry.requestBody)
            }
            if (entry.responseBody.isNotBlank()) {
                appendLine("Response:")
                appendLine(entry.responseBody)
            }
        }
    }

    private fun appendToFile(file: File, text: String) {
        runCatching {
            file.parentFile?.mkdirs()
            if (file.exists() && file.length() > MAX_FILE_BYTES) {
                val backup = File(file.parentFile, "${file.name}.prev")
                backup.delete()
                file.renameTo(backup)
            }
            file.appendText(text)
        }
    }

    private companion object {
        const val TAG = "LlmApiLog"
        const val MAX_IN_MEMORY = 200
        const val MAX_FILE_BYTES = 2L * 1024L * 1024L
    }
}
