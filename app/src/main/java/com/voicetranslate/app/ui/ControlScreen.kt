package com.voicetranslate.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voicetranslate.app.core.AppSettings
import com.voicetranslate.app.core.AudioSourceMode
import com.voicetranslate.app.core.SttEngineType
import com.voicetranslate.app.core.SupportedLanguage
import com.voicetranslate.app.core.TranslationEngineType
import com.voicetranslate.app.engines.PipelineUiState
import com.voicetranslate.app.models.ModelCatalog
import com.voicetranslate.app.models.ModelState
import kotlin.math.roundToInt

@Composable
fun ControlScreen(
    settings: AppSettings,
    pipelineState: PipelineUiState,
    modelStates: Map<String, ModelState>,
    onStartOverlay: () -> Unit,
    onStopOverlay: () -> Unit,
    onOpenModelsTab: () -> Unit,
    viewModel: MainViewModel
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Launch / Stop Overlay Card
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = if (pipelineState.isOverlayActive) {
                            "Overlay Running (${pipelineState.statusMessage})"
                        } else {
                            "Ready to Translate Live Audio"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Open Weverse or YouTube after starting. Use Mic fallback if an app blocks internal capture.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                    Spacer(Modifier.height(12.dp))

                    // Audio source chips
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudioSourceMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.audioSource == mode,
                                onClick = { viewModel.setAudioSource(mode) },
                                label = { Text(mode.displayName) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (mode == AudioSourceMode.INTERNAL_AUDIO) {
                                            Icons.Default.GraphicEq
                                        } else {
                                            Icons.Default.Mic
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    val selectedSttModelId = settings.sttEngine.modelId
                    val sttReady = selectedSttModelId == null ||
                        modelStates[selectedSttModelId] is ModelState.Ready
                    val llmReady = settings.translationEngine != TranslationEngineType.ON_DEVICE_LLM ||
                        modelStates[ModelCatalog.LLM_ID] is ModelState.Ready

                    if (!pipelineState.isOverlayActive && (!sttReady || !llmReady)) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenModelsTab)
                        ) {
                            Text(
                                text = "Selected engine model is not downloaded yet. Tap here to open Models tab.",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    if (pipelineState.isOverlayActive) {
                        Button(
                            onClick = onStopOverlay,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Stop Subtitle Overlay")
                        }
                    } else {
                        Button(
                            onClick = onStartOverlay,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Start Subtitle Overlay")
                        }
                    }
                }
            }
        }

        // Language Pair
        item {
            SectionCard(title = "Languages") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LanguageDropdown(
                        label = "Source Speech",
                        selected = settings.sourceLanguage,
                        options = SupportedLanguage.sourceLanguages,
                        onSelect = viewModel::setSourceLanguage,
                        modifier = Modifier.weight(1f)
                    )
                    LanguageDropdown(
                        label = "Translate To",
                        selected = settings.targetLanguage,
                        options = SupportedLanguage.targetLanguages,
                        onSelect = viewModel::setTargetLanguage,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // STT Engine Selector
        item {
            SectionCard(title = "Speech-to-Text Engine (Swappable)") {
                SttEngineType.entries.forEach { engine ->
                    val ready = engine.modelId == null || modelStates[engine.modelId] is ModelState.Ready
                    EngineOptionRow(
                        selected = settings.sttEngine == engine,
                        title = engine.displayName,
                        subtitle = engine.description,
                        badge = if (ready) "Ready" else "Not Downloaded",
                        badgeReady = ready,
                        onClick = { viewModel.setSttEngine(engine) }
                    )
                }
            }
        }

        // Translation Engine Selector
        item {
            SectionCard(title = "Translation Engine (Swappable)") {
                TranslationEngineType.entries.forEach { engine ->
                    val ready = when (engine) {
                        TranslationEngineType.ML_KIT -> true
                        TranslationEngineType.WHISPER_DIRECT -> settings.sttEngine.isWhisper
                        TranslationEngineType.ON_DEVICE_LLM ->
                            modelStates[ModelCatalog.LLM_ID] is ModelState.Ready
                    }
                    val badge = when (engine) {
                        TranslationEngineType.ML_KIT -> "Auto (~30MB)"
                        TranslationEngineType.WHISPER_DIRECT ->
                            if (settings.sttEngine.isWhisper) "Active w/ Whisper" else "Needs Whisper STT"
                        TranslationEngineType.ON_DEVICE_LLM ->
                            if (ready) "Ready" else "Import .task"
                    }
                    EngineOptionRow(
                        selected = settings.translationEngine == engine,
                        title = engine.displayName,
                        subtitle = engine.description,
                        badge = badge,
                        badgeReady = ready,
                        onClick = { viewModel.setTranslationEngine(engine) }
                    )
                }
            }
        }

        // VAD & Overlay Tuning
        item {
            SectionCard(title = "VAD & Overlay Tuning") {
                val sileroReady = modelStates[ModelCatalog.SILERO_VAD_ID] is ModelState.Ready
                Text(
                    text = if (sileroReady) {
                        "Silero VAD active (accurate pause detection)"
                    } else {
                        "Silero VAD not downloaded — using basic energy fallback"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))

                Text(
                    text = "Max speech chunk: ${"%.1f".format(settings.vadMaxChunkSeconds)}s",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.vadMaxChunkSeconds,
                    onValueChange = viewModel::setVadMaxChunkSeconds,
                    valueRange = 2.0f..12.0f
                )

                Text(
                    text = "Pause silence threshold: ${"%.2f".format(settings.vadMinSilenceSeconds)}s",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.vadMinSilenceSeconds,
                    onValueChange = viewModel::setVadMinSilenceSeconds,
                    valueRange = 0.25f..1.5f
                )

                Text(
                    text = "Overlay font size: ${settings.overlayFontSizeSp.roundToInt()}sp",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.overlayFontSizeSp,
                    onValueChange = viewModel::setOverlayFontSize,
                    valueRange = 13f..24f
                )

                Text(
                    text = "Overlay opacity: ${(settings.overlayOpacity * 100).roundToInt()}%",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.overlayOpacity,
                    onValueChange = viewModel::setOverlayOpacity,
                    valueRange = 0.45f..0.96f
                )

                ToggleRow(
                    label = "Show original speech text above translation",
                    checked = settings.showOriginalText,
                    onCheckedChange = viewModel::setShowOriginalText
                )
                ToggleRow(
                    label = "Show Korean romanization (romaji)",
                    checked = settings.showRomanization,
                    onCheckedChange = viewModel::setShowRomanization
                )
                ToggleRow(
                    label = "Show STT / Translation latency badge",
                    checked = settings.showLatencyBadge,
                    onCheckedChange = viewModel::setShowLatencyBadge
                )
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun LanguageDropdown(
    label: String,
    selected: SupportedLanguage,
    options: List<SupportedLanguage>,
    onSelect: (SupportedLanguage) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall)
                Text(selected.displayName, fontWeight = FontWeight.SemiBold)
            }
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { lang ->
                DropdownMenuItem(
                    text = { Text(lang.displayName) },
                    onClick = {
                        onSelect(lang)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun EngineOptionRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    badge: String,
    badgeReady: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        border = if (selected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        color = if (badgeReady) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
