package com.voicetranslate.app.models

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

sealed interface ModelState {
    data object NotDownloaded : ModelState
    data class Downloading(val progress: Float, val downloadedMb: Float, val totalMb: Float) : ModelState
    data object Extracting : ModelState
    data class Ready(val dirPath: String, val sizeBytes: Long, val detail: String = "") : ModelState
    data class Error(val message: String) : ModelState
}

data class ResolvedWhisperFiles(
    val encoderPath: String,
    val decoderPath: String,
    val tokensPath: String
)

data class ResolvedSenseVoiceFiles(
    val modelPath: String,
    val tokensPath: String
)

data class ResolvedTransducerFiles(
    val encoderPath: String,
    val decoderPath: String,
    val joinerPath: String,
    val tokensPath: String
)

class ModelManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val modelsRoot = File(context.filesDir, "models").apply { mkdirs() }
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _states = MutableStateFlow<Map<String, ModelState>>(emptyMap())
    val states: StateFlow<Map<String, ModelState>> = _states.asStateFlow()

    init {
        refreshAllStates()
    }

    fun refreshAllStates() {
        val next = ModelCatalog.allModels.associate { spec ->
            spec.id to inspectDiskState(spec)
        }
        _states.value = next
    }

    fun getState(modelId: String): ModelState =
        _states.value[modelId] ?: ModelState.NotDownloaded

    fun isModelReady(modelId: String): Boolean =
        getState(modelId) is ModelState.Ready

    fun resolveSileroVadPath(): String? {
        val dir = modelDir(ModelCatalog.SILERO_VAD_ID)
        return findFirstFile(dir) { it.name.endsWith(".onnx") }?.absolutePath
    }

    fun resolveSenseVoiceFiles(): ResolvedSenseVoiceFiles? {
        val dir = modelDir(ModelCatalog.SENSEVOICE_ID)
        val onnxFiles = collectFiles(dir).filter { it.name.endsWith(".onnx") }
        val modelFile = onnxFiles.firstOrNull { it.name.contains("int8") }
            ?: onnxFiles.firstOrNull { it.name.startsWith("model") }
            ?: onnxFiles.firstOrNull()
        val tokensFile = findFirstFile(dir) { it.name == "tokens.txt" || it.name.endsWith("tokens.txt") }
        if (modelFile == null || tokensFile == null) return null
        return ResolvedSenseVoiceFiles(modelFile.absolutePath, tokensFile.absolutePath)
    }

    fun resolveWhisperFiles(modelId: String): ResolvedWhisperFiles? {
        val dir = modelDir(modelId)
        val files = collectFiles(dir)
        val onnxFiles = files.filter { it.name.endsWith(".onnx") }
        val encoder = onnxFiles.firstOrNull { it.name.contains("encoder") && it.name.contains("int8") }
            ?: onnxFiles.firstOrNull { it.name.contains("encoder") }
        val decoder = onnxFiles.firstOrNull { it.name.contains("decoder") && it.name.contains("int8") }
            ?: onnxFiles.firstOrNull { it.name.contains("decoder") }
        val tokens = files.firstOrNull { it.name.endsWith("tokens.txt") }
        if (encoder == null || decoder == null || tokens == null) return null
        return ResolvedWhisperFiles(encoder.absolutePath, decoder.absolutePath, tokens.absolutePath)
    }

    fun resolveZipformerKoreanFiles(): ResolvedTransducerFiles? {
        val dir = modelDir(ModelCatalog.ZIPFORMER_KO_ID)
        val files = collectFiles(dir)
        val onnxFiles = files.filter { it.name.endsWith(".onnx") }
        val encoder = onnxFiles.firstOrNull { it.name.contains("encoder") && it.name.contains("int8") }
            ?: onnxFiles.firstOrNull { it.name.contains("encoder") }
        val decoder = onnxFiles.firstOrNull { it.name.contains("decoder") && it.name.contains("int8") }
            ?: onnxFiles.firstOrNull { it.name.contains("decoder") }
        val joiner = onnxFiles.firstOrNull { it.name.contains("joiner") && it.name.contains("int8") }
            ?: onnxFiles.firstOrNull { it.name.contains("joiner") }
        val tokens = files.firstOrNull { it.name.endsWith("tokens.txt") }
        if (encoder == null || decoder == null || joiner == null || tokens == null) return null
        return ResolvedTransducerFiles(
            encoderPath = encoder.absolutePath,
            decoderPath = decoder.absolutePath,
            joinerPath = joiner.absolutePath,
            tokensPath = tokens.absolutePath
        )
    }

    fun resolveLlmModelPath(): String? {
        val dir = modelDir(ModelCatalog.LLM_ID)
        return findFirstFile(dir) {
            it.name.endsWith(".task", ignoreCase = true) ||
                it.name.endsWith(".bin", ignoreCase = true) ||
                it.name.endsWith(".litertlm", ignoreCase = true)
        }?.absolutePath
    }

    fun startDownload(modelId: String, overrideUrl: String? = null) {
        val spec = ModelCatalog.byId(modelId) ?: return
        val url = overrideUrl?.takeIf { it.isNotBlank() } ?: spec.downloadUrl ?: return

        activeJobs[modelId]?.cancel()
        activeCalls.remove(modelId)?.cancel()
        cancelledIds.remove(modelId)

        val job = scope.launch {
            val targetDir = modelDir(modelId)
            val tempFile = File(context.cacheDir, "${modelId}_download.tmp")
            try {
                updateState(modelId, ModelState.Downloading(0f, 0f, 0f))

                val request = Request.Builder().url(url).build()
                val call = httpClient.newCall(request)
                activeCalls[modelId] = call
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("HTTP ${response.code}: ${response.message}")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty response body")
                    val totalBytes = body.contentLength()
                    var downloadedBytes = 0L
                    var lastEmitTime = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (isActive && !cancelledIds.contains(modelId)) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloadedBytes += read

                                val now = System.currentTimeMillis()
                                if (now - lastEmitTime > 120) {
                                    lastEmitTime = now
                                    val progress = if (totalBytes > 0) {
                                        (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
                                    } else {
                                        0f
                                    }
                                    updateState(
                                        modelId,
                                        ModelState.Downloading(
                                            progress = progress,
                                            downloadedMb = downloadedBytes / (1024f * 1024f),
                                            totalMb = if (totalBytes > 0) totalBytes / (1024f * 1024f) else 0f
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                if (!isActive || cancelledIds.contains(modelId)) {
                    throw CancellationException("Cancelled")
                }

                targetDir.deleteRecursively()
                targetDir.mkdirs()

                if (spec.isArchive || url.endsWith(".tar.bz2", ignoreCase = true)) {
                    updateState(modelId, ModelState.Extracting)
                    extractTarBz2(tempFile, targetDir)
                } else {
                    val fileName = guessFileName(url, spec)
                    tempFile.copyTo(File(targetDir, fileName), overwrite = true)
                }

                tempFile.delete()
                updateState(modelId, inspectDiskState(spec))
            } catch (ce: CancellationException) {
                tempFile.delete()
                updateState(modelId, inspectDiskState(spec))
            } catch (e: Exception) {
                tempFile.delete()
                if (cancelledIds.contains(modelId)) {
                    updateState(modelId, inspectDiskState(spec))
                } else {
                    updateState(modelId, ModelState.Error(e.message ?: "Download failed"))
                }
            } finally {
                cancelledIds.remove(modelId)
                activeCalls.remove(modelId)
                activeJobs.remove(modelId)
            }
        }
        activeJobs[modelId] = job
    }

    fun cancelDownload(modelId: String) {
        cancelledIds.add(modelId)
        activeCalls.remove(modelId)?.cancel()
        activeJobs.remove(modelId)?.cancel()
        ModelCatalog.byId(modelId)?.let { spec ->
            updateState(modelId, inspectDiskState(spec))
        }
    }

    suspend fun importLocalFile(modelId: String, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val spec = ModelCatalog.byId(modelId)
                ?: throw IllegalArgumentException("Unknown model: $modelId")
            val targetDir = modelDir(modelId)
            targetDir.deleteRecursively()
            targetDir.mkdirs()

            val displayName = resolveUriDisplayName(uri) ?: "imported_model.bin"
            updateState(modelId, ModelState.Extracting)

            if (displayName.endsWith(".tar.bz2", ignoreCase = true)) {
                val tempArchive = File(context.cacheDir, "${modelId}_import.tar.bz2")
                try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(tempArchive).use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        }
                    } ?: throw IllegalStateException("Cannot open selected file")
                    extractTarBz2(tempArchive, targetDir)
                } finally {
                    tempArchive.delete()
                }
            } else {
                val destFile = File(targetDir, displayName)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                } ?: throw IllegalStateException("Cannot open selected file")
            }

            val inspected = inspectDiskState(spec)
            updateState(modelId, inspected)
            if (inspected !is ModelState.Ready) {
                throw IllegalStateException("Imported file did not contain expected model files for ${spec.name}")
            }
        }.onFailure { err ->
            updateState(modelId, ModelState.Error(err.message ?: "Import failed"))
        }
    }

    fun deleteModel(modelId: String) {
        cancelDownload(modelId)
        modelDir(modelId).deleteRecursively()
        val spec = ModelCatalog.byId(modelId)
        if (spec != null) {
            updateState(modelId, inspectDiskState(spec))
        }
    }

    private fun modelDir(modelId: String): File = File(modelsRoot, modelId)

    private fun inspectDiskState(spec: ModelSpec): ModelState {
        val dir = modelDir(spec.id)
        if (!dir.exists()) return ModelState.NotDownloaded

        val valid = when (spec.id) {
            ModelCatalog.SILERO_VAD_ID -> resolveSileroVadPath() != null
            ModelCatalog.SENSEVOICE_ID -> resolveSenseVoiceFiles() != null
            ModelCatalog.ZIPFORMER_KO_ID -> resolveZipformerKoreanFiles() != null
            ModelCatalog.WHISPER_TINY_ID,
            ModelCatalog.WHISPER_BASE_ID,
            ModelCatalog.WHISPER_SMALL_ID,
            ModelCatalog.WHISPER_TURBO_ID -> resolveWhisperFiles(spec.id) != null
            ModelCatalog.LLM_ID -> resolveLlmModelPath() != null
            else -> false
        }
        if (!valid) return ModelState.NotDownloaded

        val sizeBytes = dirSize(dir)
        val detail = if (spec.id == ModelCatalog.LLM_ID) {
            File(resolveLlmModelPath().orEmpty()).name
        } else {
            ""
        }
        return ModelState.Ready(dir.absolutePath, sizeBytes, detail)
    }

    private fun extractTarBz2(archiveFile: File, targetDir: File) {
        val canonicalRoot = targetDir.canonicalPath
        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis).use { bis ->
                BZip2CompressorInputStream(bis).use { bzIn ->
                    TarArchiveInputStream(bzIn).use { tarIn ->
                        var entry = tarIn.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val outFile = File(targetDir, entry.name)
                                val canonicalOut = outFile.canonicalPath
                                if (!canonicalOut.startsWith(canonicalRoot + File.separator)) {
                                    throw SecurityException("Blocked unsafe tar entry: ${entry.name}")
                                }
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { out ->
                                    tarIn.copyTo(out, bufferSize = 64 * 1024)
                                }
                            }
                            entry = tarIn.nextEntry
                        }
                    }
                }
            }
        }
    }

    private fun guessFileName(url: String, spec: ModelSpec): String {
        val lastSegment = url.substringAfterLast('/').substringBefore('?').trim()
        return if (lastSegment.isNotBlank() && lastSegment.contains('.')) {
            lastSegment
        } else if (spec.kind == ModelKind.LLM) {
            "model.task"
        } else {
            "${spec.id}.onnx"
        }
    }

    private fun resolveUriDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIdx != -1 && cursor.moveToFirst()) {
                return cursor.getString(nameIdx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun collectFiles(dir: File): List<File> {
        if (!dir.exists()) return emptyList()
        return dir.walkTopDown().filter { it.isFile }.toList()
    }

    private fun findFirstFile(dir: File, predicate: (File) -> Boolean): File? =
        collectFiles(dir).firstOrNull(predicate)

    private fun dirSize(dir: File): Long =
        collectFiles(dir).sumOf { it.length() }

    private fun updateState(modelId: String, state: ModelState) {
        _states.update { current -> current + (modelId to state) }
    }
}
