package com.voicetranslate.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voicetranslate.app.core.ApiLogEntry
import com.voicetranslate.app.core.KoreanRomanizer
import com.voicetranslate.app.core.TranscriptEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    transcripts: List<TranscriptEntry>,
    apiLogs: List<ApiLogEntry>,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    var subTab by remember { mutableIntStateOf(0) } // 0 = Transcripts, 1 = API Logs
    var errorsOnly by remember { mutableStateOf(false) }

    val errorCount = remember(apiLogs) { apiLogs.count { it.isError } }
    val filteredApiLogs = remember(apiLogs, errorsOnly) {
        if (errorsOnly) apiLogs.filter { it.isError } else apiLogs
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Sub-tab switcher: Transcripts vs API Logs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = subTab == 0,
                onClick = { subTab = 0 },
                label = { Text("Transcripts (${transcripts.size})") }
            )
            FilterChip(
                selected = subTab == 1,
                onClick = { subTab = 1 },
                label = {
                    Text(
                        if (errorCount > 0) {
                            "API Logs (${apiLogs.size} · $errorCount err)"
                        } else {
                            "API Logs (${apiLogs.size})"
                        }
                    )
                }
            )
        }

        if (subTab == 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${transcripts.size} segments logged",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = transcripts.isNotEmpty(),
                        onClick = {
                            copyToClipboard(
                                context,
                                "Transcripts",
                                viewModel.exportTranscriptsText(),
                                "Copied transcript log"
                            )
                        }
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Copy")
                    }
                    OutlinedButton(
                        enabled = transcripts.isNotEmpty(),
                        onClick = viewModel::clearHistory
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }

            if (transcripts.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No transcripts yet.\nStart the overlay and play audio to benchmark engines.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioTokens.TextMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(transcripts, key = { it.id }) { entry ->
                        TranscriptCard(entry)
                    }
                }
            }
        } else {
            // API Logs view
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text(
                    text = "Log file: ${viewModel.apiLogFilePath}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = StudioTokens.TextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = errorsOnly,
                        onClick = { errorsOnly = !errorsOnly },
                        label = { Text("Errors Only ($errorCount)") }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = filteredApiLogs.isNotEmpty(),
                            onClick = {
                                copyToClipboard(
                                    context,
                                    "API Logs",
                                    viewModel.exportApiLogsText(errorsOnly),
                                    "Copied API logs"
                                )
                            }
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Copy")
                        }
                        OutlinedButton(
                            enabled = apiLogs.isNotEmpty(),
                            onClick = viewModel::clearApiLogs
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Clear")
                        }
                    }
                }
            }

            if (filteredApiLogs.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (errorsOnly) {
                            "No API errors recorded."
                        } else {
                            "No API requests yet.\nUse Local / LAN LLM (Custom API / LM Studio / Ollama) to record requests."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioTokens.TextMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredApiLogs, key = { it.id }) { logEntry ->
                        ApiLogCard(logEntry)
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String, toastMsg: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
}

@Composable
private fun TranscriptCard(entry: TranscriptEntry) {
    val formatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = StudioTokens.BgSurface),
        border = BorderStroke(1.dp, StudioTokens.BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${formatter.format(Date(entry.timestampMs))} • ${entry.audioSource.shortLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTokens.TextMuted
                )
                Surface(
                    color = StudioTokens.BgElevated,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, StudioTokens.BorderSubtle)
                ) {
                    Text(
                        text = "${entry.sttEngine.shortName} ${entry.sttLatencyMs}ms → ${entry.translationEngine.shortName} ${entry.translationLatencyMs}ms",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            if (entry.originalText.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = entry.originalText,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTokens.TextSecondary
                )
                if (KoreanRomanizer.containsHangul(entry.originalText)) {
                    Text(
                        text = KoreanRomanizer.romanize(entry.originalText),
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        color = StudioTokens.RomanizationColor
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = entry.translatedText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun ApiLogCard(entry: ApiLogEntry) {
    val formatter = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()) }
    var showRequest by remember { mutableStateOf(entry.isError) }

    val statusText = entry.statusCode?.let { "HTTP $it" } ?: "NET ERR"
    val badgeBg = if (entry.isError) StudioTokens.DangerBg else StudioTokens.SuccessBg
    val badgeBorder = if (entry.isError) StudioTokens.DangerBorder else StudioTokens.SuccessBorder
    val badgeFg = if (entry.isError) StudioTokens.DangerFg else StudioTokens.SuccessFg

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = StudioTokens.BgSurface),
        border = BorderStroke(1.dp, if (entry.isError) StudioTokens.DangerBorder else StudioTokens.BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${formatter.format(Date(entry.timestampMs))} · ${entry.latencyMs}ms",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = StudioTokens.TextMuted
                )
                Surface(
                    color = badgeBg,
                    border = BorderStroke(1.dp, badgeBorder),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = statusText,
                        color = badgeFg,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = "${entry.method} ${entry.url}",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = StudioTokens.FocusRing
            )
            if (entry.model.isNotBlank() || !entry.effort.isNullOrBlank()) {
                Text(
                    text = buildString {
                        if (entry.model.isNotBlank()) append("model=${entry.model}")
                        if (!entry.effort.isNullOrBlank()) append("  effort=${entry.effort}")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = StudioTokens.TextSecondary
                )
            }

            if (!entry.errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                SelectionContainer {
                    Text(
                        text = entry.errorMessage,
                        color = StudioTokens.DangerFg,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (entry.requestBody.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (showRequest) "▼ Hide Request Payload" else "▶ Show Request Payload",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTokens.FocusRing,
                    modifier = Modifier.clickable { showRequest = !showRequest }
                )
                if (showRequest) {
                    Spacer(Modifier.height(4.dp))
                    SelectionContainer {
                        Text(
                            text = entry.requestBody,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = StudioTokens.TextSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(StudioTokens.BgInput)
                                .padding(8.dp)
                        )
                    }
                }
            }

            if (entry.responseBody.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Response:",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTokens.TextMuted
                )
                Spacer(Modifier.height(2.dp))
                SelectionContainer {
                    Text(
                        text = entry.responseBody,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = if (entry.isError) StudioTokens.DangerFg else StudioTokens.TextPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(StudioTokens.BgInput)
                            .padding(8.dp)
                    )
                }
            }
        }
    }
}
