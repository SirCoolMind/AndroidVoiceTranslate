package com.voicetranslate.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voicetranslate.app.models.ModelCatalog
import com.voicetranslate.app.models.ModelSpec
import com.voicetranslate.app.models.ModelState

@Composable
fun ModelsScreen(
    modelStates: Map<String, ModelState>,
    viewModel: MainViewModel
) {
    var pendingImportModelId by remember { mutableStateOf<String?>(null) }
    var customUrlDialogModel by remember { mutableStateOf<ModelSpec?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetId = pendingImportModelId
        pendingImportModelId = null
        if (uri != null && targetId != null) {
            viewModel.importLocalModel(targetId, uri)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioTokens.BgElevated),
                border = BorderStroke(1.dp, StudioTokens.BorderSubtle),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Recommended Quick Start",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "1. Download Silero VAD (~0.6 MB)\n2. Download SenseVoice Small (~165 MB) for Korean/Asian speech\n3. ML Kit translation downloads automatically (~30 MB) on first use.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        items(ModelCatalog.allModels, key = { it.id }) { spec ->
            val state = modelStates[spec.id] ?: ModelState.NotDownloaded
            ModelCard(
                spec = spec,
                state = state,
                onDownload = {
                    if (spec.downloadUrl != null) {
                        viewModel.downloadModel(spec.id)
                    } else {
                        customUrlDialogModel = spec
                    }
                },
                onCancel = { viewModel.cancelDownload(spec.id) },
                onDelete = { viewModel.deleteModel(spec.id) },
                onImportLocal = {
                    pendingImportModelId = spec.id
                    filePickerLauncher.launch(arrayOf("*/*"))
                },
                onCustomUrl = { customUrlDialogModel = spec }
            )
        }
    }

    customUrlDialogModel?.let { spec ->
        var urlText by remember { mutableStateOf(spec.downloadUrl.orEmpty()) }
        AlertDialog(
            onDismissRequest = { customUrlDialogModel = null },
            title = { Text("Download ${spec.name}") },
            text = {
                Column {
                    Text(
                        text = "Paste a direct download URL (.task / .bin / .tar.bz2 / .onnx):",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        singleLine = true,
                        placeholder = { Text("https://...") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (urlText.isNotBlank()) {
                            viewModel.downloadModel(spec.id, urlText.trim())
                            customUrlDialogModel = null
                        }
                    }
                ) {
                    Text("Download")
                }
            },
            dismissButton = {
                TextButton(onClick = { customUrlDialogModel = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ModelCard(
    spec: ModelSpec,
    state: ModelState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onImportLocal: () -> Unit,
    onCustomUrl: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = StudioTokens.BgSurface),
        border = BorderStroke(1.dp, StudioTokens.BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = spec.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = spec.sizeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (state is ModelState.Ready) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Ready",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = spec.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(10.dp))

            when (state) {
                is ModelState.NotDownloaded -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (spec.downloadUrl != null) {
                            Button(onClick = onDownload) {
                                Icon(Icons.Default.Download, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Download")
                            }
                        } else {
                            OutlinedButton(onClick = onCustomUrl) {
                                Icon(Icons.Default.Link, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("URL")
                            }
                        }
                        if (spec.supportsLocalImport) {
                            OutlinedButton(onClick = onImportLocal) {
                                Icon(Icons.Default.FileOpen, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Import File")
                            }
                        }
                    }
                }

                is ModelState.Downloading -> {
                    if (state.totalMb > 0f) {
                        LinearProgressIndicator(
                            progress = { state.progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Downloading: ${"%.1f".format(state.downloadedMb)} / ${"%.1f".format(state.totalMb)} MB",
                            style = MaterialTheme.typography.labelSmall
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Downloading: ${"%.1f".format(state.downloadedMb)} MB",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = onCancel) {
                        Text("Cancel")
                    }
                }

                is ModelState.Extracting -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Extracting archive...",
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                is ModelState.Ready -> {
                    val mb = state.sizeBytes / (1024f * 1024f)
                    val extra = if (state.detail.isNotBlank()) " • ${state.detail}" else ""
                    Text(
                        text = "Installed (${"%.1f".format(mb)} MB$extra)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Delete")
                    }
                }

                is ModelState.Error -> {
                    Text(
                        text = "Error: ${state.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onDownload) { Text("Retry") }
                        if (spec.supportsLocalImport) {
                            OutlinedButton(onClick = onImportLocal) { Text("Import File") }
                        }
                    }
                }
            }
        }
    }
}
