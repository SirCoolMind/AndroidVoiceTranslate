package com.voicetranslate.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voicetranslate.app.core.AppSettings
import com.voicetranslate.app.core.AudioSourceMode
import com.voicetranslate.app.core.LlmBackend
import com.voicetranslate.app.core.RuntimeResourceSnapshot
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
    runtimeSnapshot: RuntimeResourceSnapshot,
    modelStates: Map<String, ModelState>,
    onStartOverlay: () -> Unit,
    onStopOverlay: () -> Unit,
    onOpenModelsTab: () -> Unit,
    viewModel: MainViewModel
) {
    val fetchedApiModels by viewModel.fetchedApiModels.collectAsState()
    val apiFetchStatus by viewModel.apiFetchStatus.collectAsState()
    val isFetchingApiModels by viewModel.isFetchingApiModels.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero: Live Subtitle Overlay + Runtime Resource Strip
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioTokens.BgSurface),
                border = BorderStroke(1.dp, StudioTokens.BorderSubtle),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val dotColor = when {
                            pipelineState.errorMessage != null -> StudioTokens.DangerFg
                            pipelineState.isPaused -> StudioTokens.WarningFg
                            pipelineState.isListening -> StudioTokens.SuccessFg
                            else -> StudioTokens.TextMuted
                        }
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (pipelineState.isOverlayActive) {
                                "Overlay Active — ${pipelineState.statusMessage}"
                            } else {
                                "Live Subtitle Overlay"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = StudioTokens.TextPrimary
                        )
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Open Weverse, Twitch, or YouTube after starting. Use Mic fallback if an app blocks internal capture.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTokens.TextSecondary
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

                    Spacer(Modifier.height(10.dp))

                    val selectedSttModelId = settings.sttEngine.modelId
                    val sttReady = selectedSttModelId == null ||
                        modelStates[selectedSttModelId] is ModelState.Ready
                    val llmNeedsMediaPipeFile =
                        settings.translationEngine == TranslationEngineType.ON_DEVICE_LLM &&
                            settings.llmBackend == LlmBackend.ON_DEVICE_MEDIAPIPE &&
                            modelStates[ModelCatalog.LLM_ID] !is ModelState.Ready

                    if (!pipelineState.isOverlayActive && (!sttReady || llmNeedsMediaPipeFile)) {
                        Surface(
                            color = StudioTokens.DangerBg,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, StudioTokens.DangerBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenModelsTab)
                        ) {
                            Text(
                                text = "Selected engine model is not ready yet. Tap here to open Models tab.",
                                color = StudioTokens.DangerFg,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (pipelineState.isOverlayActive) {
                            Button(
                                onClick = onStopOverlay,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StudioTokens.DangerBg,
                                    contentColor = StudioTokens.DangerFg
                                ),
                                border = BorderStroke(1.dp, StudioTokens.DangerBorder),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Stop Overlay")
                            }
                            OutlinedButton(
                                onClick = viewModel::togglePause,
                                modifier = Modifier.weight(0.75f)
                            ) {
                                Icon(
                                    imageVector = if (pipelineState.isPaused) {
                                        Icons.Default.PlayArrow
                                    } else {
                                        Icons.Default.Pause
                                    },
                                    contentDescription = null
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (pipelineState.isPaused) "Resume" else "Pause")
                            }
                        } else {
                            Button(
                                onClick = onStartOverlay,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StudioTokens.AccentPrimary,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Start Subtitle Overlay")
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = StudioTokens.BorderSubtle)
                    Spacer(Modifier.height(10.dp))

                    // Runtime Engine ON/OFF & RAM Monitor strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            text = if (runtimeSnapshot.sttIsOn) {
                                "STT: ON (${runtimeSnapshot.sttName})"
                            } else {
                                "STT: OFF"
                            },
                            active = runtimeSnapshot.sttIsOn
                        )
                        StatusPill(
                            text = if (runtimeSnapshot.trIsOn) {
                                "TR: ${runtimeSnapshot.trBadgeDetail} (${runtimeSnapshot.trName})"
                            } else {
                                "TR: ${runtimeSnapshot.trBadgeDetail.ifBlank { "OFF" }}"
                            },
                            active = runtimeSnapshot.trIsOn
                        )
                        Surface(
                            color = StudioTokens.BgInput,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, StudioTokens.BorderSubtle)
                        ) {
                            Text(
                                text = "RAM ${runtimeSnapshot.appRamMb} MB",
                                color = StudioTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (runtimeSnapshot.anyLocalModelLoaded || pipelineState.isListening) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = viewModel::unloadAllModels,
                            enabled = runtimeSnapshot.anyLocalModelLoaded || pipelineState.isListening,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                Icons.Default.Memory,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Unload Models & Free RAM")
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

        // Translation Engine Selector + LLM API Panel
        item {
            SectionCard(title = "Translation Engine (Swappable)") {
                TranslationEngineType.entries.forEach { engine ->
                    val ready = when (engine) {
                        TranslationEngineType.ML_KIT -> true
                        TranslationEngineType.WHISPER_DIRECT -> settings.sttEngine.isWhisper
                        TranslationEngineType.ON_DEVICE_LLM -> {
                            settings.llmBackend != LlmBackend.ON_DEVICE_MEDIAPIPE ||
                                modelStates[ModelCatalog.LLM_ID] is ModelState.Ready
                        }
                    }
                    val badge = when (engine) {
                        TranslationEngineType.ML_KIT -> "Auto (~30MB)"
                        TranslationEngineType.WHISPER_DIRECT ->
                            if (settings.sttEngine.isWhisper) "Active w/ Whisper" else "Needs Whisper STT"
                        TranslationEngineType.ON_DEVICE_LLM ->
                            if (settings.llmBackend == LlmBackend.ON_DEVICE_MEDIAPIPE) {
                                if (ready) "MediaPipe Ready" else "Import .task"
                            } else {
                                settings.llmBackend.shortLabel
                            }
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

                if (settings.translationEngine == TranslationEngineType.ON_DEVICE_LLM) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = StudioTokens.BorderSubtle)
                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = "LLM Backend & Slang Settings",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = StudioTokens.FocusRing
                    )
                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LlmBackend.entries.forEach { backend ->
                            FilterChip(
                                selected = settings.llmBackend == backend,
                                onClick = { viewModel.setLlmBackend(backend) },
                                label = { Text(backend.shortLabel) }
                            )
                        }
                    }

                    if (settings.llmBackend != LlmBackend.ON_DEVICE_MEDIAPIPE) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Tip: Use your PC's Wi-Fi IP (e.g. http://192.168.1.x:1234/v1) or USB-C `adb reverse tcp:1234 tcp:1234` with http://127.0.0.1:1234/v1.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTokens.TextMuted
                        )
                        Spacer(Modifier.height(8.dp))

                        OutlinedTextField(
                            value = settings.llmApiBaseUrl,
                            onValueChange = viewModel::setLlmApiBaseUrl,
                            label = { Text("API Base URL") },
                            placeholder = { Text(settings.llmBackend.defaultBaseUrl) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = settings.llmApiModel,
                                onValueChange = viewModel::setLlmApiModel,
                                label = { Text("Model ID (blank = auto)") },
                                placeholder = { Text("qwen2.5-3b-instruct") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                enabled = !isFetchingApiModels,
                                onClick = viewModel::fetchLlmApiModels
                            ) {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = "Fetch",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (isFetchingApiModels) "..." else "Fetch")
                            }
                        }

                        if (apiFetchStatus.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = apiFetchStatus,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (apiFetchStatus.startsWith("Failed")) {
                                    StudioTokens.DangerFg
                                } else {
                                    StudioTokens.SuccessFg
                                }
                            )
                        }

                        if (fetchedApiModels.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                fetchedApiModels.forEach { modelName ->
                                    FilterChip(
                                        selected = settings.llmApiModel == modelName,
                                        onClick = { viewModel.setLlmApiModel(modelName) },
                                        label = { Text(modelName, maxLines = 1) }
                                    )
                                }
                            }
                        }

                        if (settings.llmBackend == LlmBackend.CUSTOM_API) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = settings.llmApiKey,
                                onValueChange = viewModel::setLlmApiKey,
                                label = { Text("API Key (optional)") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    ToggleRow(
                        label = "Uncensored slang & swearing (preserve banmal & profanity)",
                        checked = settings.llmUncensoredSlang,
                        onCheckedChange = viewModel::setLlmUncensoredSlang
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
                    color = StudioTokens.SuccessFg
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
private fun StatusPill(text: String, active: Boolean) {
    Surface(
        color = if (active) StudioTokens.SuccessBg else StudioTokens.BgInput,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(
            1.dp,
            if (active) StudioTokens.SuccessBorder else StudioTokens.BorderSubtle
        )
    ) {
        Text(
            text = text,
            color = if (active) StudioTokens.SuccessFg else StudioTokens.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = StudioTokens.BgSurface),
        border = BorderStroke(1.dp, StudioTokens.BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = StudioTokens.FocusRing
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
                Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTokens.TextMuted)
                Text(
                    selected.displayName,
                    fontWeight = FontWeight.SemiBold,
                    color = StudioTokens.TextPrimary
                )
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
            BorderStroke(1.5.dp, StudioTokens.Accent)
        } else {
            BorderStroke(1.dp, StudioTokens.BorderSubtle)
        },
        color = if (selected) StudioTokens.BgElevated else StudioTokens.BgInput,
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
                        color = StudioTokens.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        color = if (badgeReady) StudioTokens.SuccessBg else StudioTokens.BgSurface,
                        border = BorderStroke(
                            1.dp,
                            if (badgeReady) StudioTokens.SuccessBorder else StudioTokens.BorderSubtle
                        ),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = badge,
                            color = if (badgeReady) StudioTokens.SuccessFg else StudioTokens.TextMuted,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTokens.TextSecondary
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
            color = StudioTokens.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
