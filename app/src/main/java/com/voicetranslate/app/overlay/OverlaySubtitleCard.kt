package com.voicetranslate.app.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voicetranslate.app.core.AppSettings
import com.voicetranslate.app.core.AudioSourceMode
import com.voicetranslate.app.core.KoreanRomanizer
import com.voicetranslate.app.core.SubtitleItem
import com.voicetranslate.app.engines.PipelineUiState
import com.voicetranslate.app.ui.StudioTokens
import kotlinx.coroutines.launch

@Composable
fun OverlaySubtitleCard(
    pipelineState: PipelineUiState,
    settings: AppSettings,
    onDrag: (Float, Float) -> Unit,
    onResize: (Float, Float) -> Unit,
    onResizeEnd: () -> Unit,
    onFontDelta: (Float) -> Unit,
    onClear: () -> Unit,
    onToggleLock: () -> Unit,
    onTogglePause: () -> Unit,
    onSwitchAudioSource: () -> Unit,
    onSwitchToMic: () -> Unit,
    onCycleStt: () -> Unit,
    onCycleTranslation: () -> Unit,
    onClose: () -> Unit
) {
    var controlsExpanded by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val subtitles = pipelineState.subtitles
    val reversedSubtitles = remember(subtitles) { subtitles.asReversed() }
    val isScrolledUp by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 36
        }
    }
    var stickToBottom by remember { mutableStateOf(true) }

    LaunchedEffect(listState.isScrollInProgress, isScrolledUp) {
        if (listState.isScrollInProgress) {
            stickToBottom = !isScrolledUp
        } else if (!isScrolledUp) {
            stickToBottom = true
        }
    }

    val latestSignature = subtitles.lastOrNull()?.let {
        "${it.id}:${it.translatedText}:${it.originalText}"
    }

    LaunchedEffect(subtitles.size, latestSignature, stickToBottom) {
        if (reversedSubtitles.isNotEmpty() && stickToBottom) {
            listState.scrollToItem(0, 0)
        }
    }

    val cardShape = RoundedCornerShape(14.dp)
    val bgColor = StudioTokens.BgCanvas.copy(alpha = settings.overlayOpacity.coerceIn(0.4f, 0.98f))
    val statusDotColor = when {
        pipelineState.errorMessage != null -> StudioTokens.DangerFg
        pipelineState.isPaused -> StudioTokens.WarningFg
        pipelineState.isListening -> StudioTokens.SuccessFg
        else -> StudioTokens.TextMuted
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(cardShape)
            .background(bgColor)
            .border(1.dp, Color.White.copy(alpha = 0.15f), cardShape)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp)
        ) {
            // Header row: status dot, engine pill, latency badge, jump-to-latest, Clear, Lock, Bar, Close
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
                        tint = Color.White.copy(alpha = 0.45f),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${settings.sttEngine.shortName} → ${settings.translationEngine.shortName}",
                        color = StudioTokens.FocusRing,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (settings.showLatencyBadge &&
                        (pipelineState.sttLatencyMs > 0 || pipelineState.translationLatencyMs > 0)
                    ) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            color = Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(5.dp)
                        ) {
                            Text(
                                text = "STT ${pipelineState.sttLatencyMs}ms · TR ${pipelineState.translationLatencyMs}ms",
                                color = StudioTokens.SuccessFg,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                maxLines = 1
                            )
                        }
                    }

                    if (isScrolledUp && subtitles.size > 1) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            color = StudioTokens.AccentPrimary.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.clickable {
                                stickToBottom = true
                                coroutineScope.launch {
                                    if (reversedSubtitles.isNotEmpty()) {
                                        listState.animateScrollToItem(0, 0)
                                    }
                                }
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowDownward,
                                    contentDescription = "Jump to latest",
                                    tint = Color.White,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(Modifier.width(2.dp))
                                Text(
                                    text = "Latest",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (subtitles.isNotEmpty()) {
                        IconButton(onClick = onClear, modifier = Modifier.size(26.dp)) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = "Clear subtitles",
                                tint = StudioTokens.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    IconButton(onClick = onToggleLock, modifier = Modifier.size(26.dp)) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Lock click-through",
                            tint = if (pipelineState.isLocked) {
                                StudioTokens.WarningFg
                            } else {
                                StudioTokens.TextSecondary
                            },
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    IconButton(
                        onClick = { controlsExpanded = !controlsExpanded },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            imageVector = if (controlsExpanded) {
                                Icons.Default.ExpandLess
                            } else {
                                Icons.Default.ExpandMore
                            },
                            contentDescription = "Toggle Bar",
                            tint = StudioTokens.TextSecondary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(26.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Overlay",
                            tint = StudioTokens.DangerFg,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Internal audio silent warning (1-tap fallback to Mic)
            if (pipelineState.isInternalAudioSilentWarning &&
                settings.audioSource == AudioSourceMode.INTERNAL_AUDIO
            ) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(7.dp))
                        .background(StudioTokens.WarningBg)
                        .border(1.dp, StudioTokens.WarningBorder, RoundedCornerShape(7.dp))
                        .clickable(onClick = onSwitchToMic)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = StudioTokens.WarningFg,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "No internal audio detected — tap to switch to Mic",
                        color = StudioTokens.RomanizationColor,
                        fontSize = 11.sp
                    )
                }
            }

            // Error banner if engine failed or model missing
            pipelineState.errorMessage?.let { err ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = err,
                    color = StudioTokens.DangerFg,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(StudioTokens.DangerBg.copy(alpha = 0.75f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Spacer(Modifier.height(6.dp))

            // Scrollable subtitle history area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (subtitles.isEmpty()) {
                    val emptyText = if (pipelineState.isPaused) {
                        "Paused — tap Play to resume"
                    } else {
                        pipelineState.statusMessage
                    }
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.BottomStart
                    ) {
                        Text(
                            text = emptyText,
                            color = StudioTokens.TextSecondary,
                            fontSize = settings.overlayFontSizeSp.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = (settings.overlayFontSizeSp + 5f).sp
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(reversedSubtitles, key = { _, item -> item.id }) { idx, item ->
                            val isLatest = idx == 0
                            SubtitleHistoryBlock(
                                item = item,
                                isLatest = isLatest,
                                settings = settings
                            )
                        }
                    }
                }
            }

            // Collapsible mini toolbar
            AnimatedVisibility(visible = controlsExpanded) {
                Column {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 22.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MiniChip(
                            label = if (pipelineState.isPaused) "Play" else "Pause",
                            icon = if (pipelineState.isPaused) {
                                Icons.Default.PlayArrow
                            } else {
                                Icons.Default.Pause
                            },
                            tint = if (pipelineState.isPaused) {
                                StudioTokens.SuccessFg
                            } else {
                                StudioTokens.TextPrimary
                            },
                            onClick = onTogglePause
                        )
                        MiniChip(
                            label = settings.audioSource.shortLabel,
                            icon = if (settings.audioSource == AudioSourceMode.INTERNAL_AUDIO) {
                                Icons.Default.GraphicEq
                            } else {
                                Icons.Default.Mic
                            },
                            tint = StudioTokens.SuccessFg,
                            onClick = onSwitchAudioSource
                        )
                        MiniChip(
                            label = "STT",
                            icon = Icons.Default.SwapHoriz,
                            tint = StudioTokens.FocusRing,
                            onClick = onCycleStt
                        )
                        MiniChip(
                            label = "TR",
                            icon = Icons.Default.SwapHoriz,
                            tint = Color(0xFFD8B4FE),
                            onClick = onCycleTranslation
                        )
                        Spacer(Modifier.weight(1f))
                        TextChip(label = "A-", onClick = { onFontDelta(-2f) })
                        TextChip(label = "A+", onClick = { onFontDelta(2f) })
                    }
                }
            }
        }

        // Bottom-right diagonal resize grip (visible when not click-through locked)
        if (!pipelineState.isLocked) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(28.dp)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = onResizeEnd,
                            onDragCancel = onResizeEnd
                        ) { change, dragAmount ->
                            change.consume()
                            onResize(dragAmount.x, dragAmount.y)
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeColor = Color.White.copy(alpha = 0.45f)
                    val w = size.width
                    val h = size.height
                    for (offsetDp in listOf(5.dp, 9.dp, 13.dp)) {
                        val off = offsetDp.toPx()
                        drawLine(
                            color = strokeColor,
                            start = Offset(w - 4.dp.toPx() - off, h - 4.dp.toPx()),
                            end = Offset(w - 4.dp.toPx(), h - 4.dp.toPx() - off),
                            strokeWidth = 1.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitleHistoryBlock(
    item: SubtitleItem,
    isLatest: Boolean,
    settings: AppSettings
) {
    val alpha = if (isLatest) 1.0f else 0.72f
    val subFontSp = (settings.overlayFontSizeSp - 3f).coerceAtLeast(11f)

    val romText = remember(item.originalText, item.romanizedText) {
        item.romanizedText.ifBlank {
            if (KoreanRomanizer.containsHangul(item.originalText)) {
                KoreanRomanizer.romanize(item.originalText)
            } else {
                ""
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isLatest) {
                    Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(9.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                } else {
                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                }
            )
    ) {
        if (settings.showOriginalText && item.originalText.isNotBlank()) {
            Text(
                text = item.originalText,
                color = StudioTokens.TextSecondary.copy(alpha = 0.9f * alpha),
                fontSize = subFontSp.sp,
                lineHeight = (subFontSp + 4f).sp
            )
        }
        if (settings.showRomanization && romText.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = romText,
                color = StudioTokens.RomanizationColor.copy(alpha = 0.96f * alpha),
                fontSize = subFontSp.sp,
                fontStyle = FontStyle.Italic,
                lineHeight = (subFontSp + 4f).sp
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = item.translatedText,
            color = StudioTokens.TextPrimary.copy(alpha = alpha),
            fontSize = settings.overlayFontSizeSp.sp,
            fontWeight = if (isLatest) FontWeight.SemiBold else FontWeight.Medium,
            lineHeight = (settings.overlayFontSizeSp + 5f).sp
        )
        if (!isLatest) {
            Spacer(Modifier.height(5.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        }
    }
}

@Composable
private fun MiniChip(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        color = Color.White.copy(alpha = 0.10f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(3.dp))
            Text(
                text = label,
                color = StudioTokens.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun TextChip(
    label: String,
    onClick: () -> Unit
) {
    Surface(
        color = Color.White.copy(alpha = 0.10f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = StudioTokens.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
