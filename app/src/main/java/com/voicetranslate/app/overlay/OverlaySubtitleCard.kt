package com.voicetranslate.app.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voicetranslate.app.core.AppSettings
import com.voicetranslate.app.core.AudioSourceMode
import com.voicetranslate.app.core.KoreanRomanizer
import com.voicetranslate.app.engines.PipelineUiState

@Composable
fun OverlaySubtitleCard(
    pipelineState: PipelineUiState,
    settings: AppSettings,
    onDrag: (Float, Float) -> Unit,
    onTogglePause: () -> Unit,
    onSwitchAudioSource: () -> Unit,
    onSwitchToMic: () -> Unit,
    onCycleStt: () -> Unit,
    onCycleTranslation: () -> Unit,
    onClose: () -> Unit
) {
    var controlsExpanded by remember { mutableStateOf(true) }

    val cardShape = RoundedCornerShape(16.dp)
    val bgColor = Color(0xFF0F131A).copy(alpha = settings.overlayOpacity)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(bgColor)
            .border(1.dp, Color.White.copy(alpha = 0.16f), cardShape)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top bar: drag handle, active engine pill, latency badge, collapse & close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.DragIndicator,
                        contentDescription = "Drag",
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${settings.sttEngine.shortName} → ${settings.translationEngine.shortName}",
                        color = Color(0xFF8AB4F8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (settings.showLatencyBadge &&
                        (pipelineState.sttLatencyMs > 0 || pipelineState.translationLatencyMs > 0)
                    ) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            color = Color.White.copy(alpha = 0.10f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "STT ${pipelineState.sttLatencyMs}ms | TR ${pipelineState.translationLatencyMs}ms",
                                color = Color(0xFFA8E6CF),
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { controlsExpanded = !controlsExpanded },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = if (controlsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Toggle Controls",
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Overlay",
                            tint = Color(0xFFFF8A80),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Internal audio silent warning (1-tap fallback to Mic)
            if (pipelineState.isInternalAudioSilentWarning &&
                settings.audioSource == AudioSourceMode.INTERNAL_AUDIO
            ) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF4A3200))
                        .clickable(onClick = onSwitchToMic)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = Color(0xFFFFD54F),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "No internal audio detected (app may block capture). Tap to switch to Mic.",
                        color = Color(0xFFFFECB3),
                        fontSize = 11.sp
                    )
                }
            }

            // Error banner if engine failed or model missing
            pipelineState.errorMessage?.let { err ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = err,
                    color = Color(0xFFFF8A80),
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(6.dp))

            // Optional original speech transcript + Korean romanization
            if (settings.showOriginalText && pipelineState.originalText.isNotBlank()) {
                Text(
                    text = pipelineState.originalText,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = (settings.overlayFontSizeSp - 3f).coerceAtLeast(11f).sp,
                    lineHeight = (settings.overlayFontSizeSp + 1f).sp
                )
                Spacer(Modifier.height(2.dp))
            }
            if (settings.showRomanization &&
                KoreanRomanizer.containsHangul(pipelineState.originalText)
            ) {
                Text(
                    text = KoreanRomanizer.romanize(pipelineState.originalText),
                    color = Color(0xFFFFE082),
                    fontSize = (settings.overlayFontSizeSp - 3f).coerceAtLeast(11f).sp,
                    fontStyle = FontStyle.Italic,
                    lineHeight = (settings.overlayFontSizeSp + 1f).sp
                )
                Spacer(Modifier.height(4.dp))
            } else if (settings.showOriginalText && pipelineState.originalText.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
            }

            // Main translated subtitle line
            val mainText = when {
                pipelineState.translatedText.isNotBlank() -> pipelineState.translatedText
                pipelineState.isPaused -> "Paused — tap Play to resume"
                else -> pipelineState.statusMessage
            }
            Text(
                text = mainText,
                color = Color.White,
                fontSize = settings.overlayFontSizeSp.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = (settings.overlayFontSizeSp + 5f).sp
            )

            // Collapsible mini toolbar
            AnimatedVisibility(visible = controlsExpanded) {
                Column {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MiniChip(
                            label = if (pipelineState.isPaused) "Play" else "Pause",
                            icon = if (pipelineState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            tint = if (pipelineState.isPaused) Color(0xFF81C784) else Color.White,
                            onClick = onTogglePause
                        )
                        MiniChip(
                            label = settings.audioSource.shortLabel,
                            icon = if (settings.audioSource == AudioSourceMode.INTERNAL_AUDIO) {
                                Icons.Default.GraphicEq
                            } else {
                                Icons.Default.Mic
                            },
                            tint = Color(0xFF80CBC4),
                            onClick = onSwitchAudioSource
                        )
                        MiniChip(
                            label = "STT",
                            icon = Icons.Default.SwapHoriz,
                            tint = Color(0xFF8AB4F8),
                            onClick = onCycleStt
                        )
                        MiniChip(
                            label = "TR",
                            icon = Icons.Default.SwapHoriz,
                            tint = Color(0xFFCE93D8),
                            onClick = onCycleTranslation
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        color = Color.White.copy(alpha = 0.12f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
