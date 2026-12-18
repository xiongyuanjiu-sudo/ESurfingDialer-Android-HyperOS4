package com.esurfing.dialer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.esurfing.dialer.R
import com.esurfing.dialer.core.engine.DialerSnapshot
import com.esurfing.dialer.core.engine.HeartbeatRecord
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val HB_FULL_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
private val HB_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

@Composable
fun HeartbeatHistorySheet(
    show: Boolean,
    snapshot: DialerSnapshot,
    backdrop: Backdrop?,
    onDismiss: () -> Unit,
    onSendKeepNow: () -> Unit,
    onClearHistory: () -> Unit,
) {
    var confirmClear by remember { mutableStateOf(false) }
    // Cap the sheet to the current window instead of a fixed dp value so landscape / small screens still fit.
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.75f).dp

    GlassBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(R.string.hb_sheet_title),
    ) {
        val records = snapshot.heartbeatHistory.asReversed()
        val s = snapshot.session
        val lastKeepText = if (snapshot.lastKeepAtMs > 0L) {
            formatTimestamp(snapshot.lastKeepAtMs, HB_FULL_FMT)
        } else {
            stringResource(R.string.hb_summary_none)
        }
        val onlineDurationText = if (snapshot.connectedSinceMs > 0L) {
            formatDuration((System.currentTimeMillis() - snapshot.connectedSinceMs).coerceAtLeast(0L))
        } else {
            stringResource(R.string.hb_summary_no_session)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Session summary card
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AppInfoRow(
                        label = stringResource(R.string.hb_summary_keep_total),
                        value = stringResource(R.string.hb_summary_count_value, snapshot.keepSuccessCount),
                    )
                    AppInfoRow(
                        label = stringResource(R.string.hb_summary_last_keep),
                        value = lastKeepText,
                    )
                    AppInfoRow(
                        label = stringResource(R.string.hb_summary_next_keep),
                        value = if (snapshot.keepIntervalSec > 0) {
                            stringResource(
                                R.string.hb_summary_next_keep_value,
                                snapshot.nextKeepRemainingSec,
                                snapshot.keepIntervalSec,
                            )
                        } else {
                            stringResource(R.string.hb_summary_inactive)
                        },
                    )
                    AppInfoRow(
                        label = stringResource(R.string.hb_summary_online_duration),
                        value = onlineDurationText,
                    )
                    if (s.userIp.isNotEmpty() || s.acIp.isNotEmpty()) {
                        AppInfoRow(
                            label = stringResource(R.string.hb_summary_ip_gateway),
                            value = stringResource(R.string.diag_info_gateway_value, s.userIp.ifEmpty { "-" }, s.acIp.ifEmpty { "-" }),
                        )
                    }
                    if (s.algorithmName != "未协商") {
                        AppInfoRow(
                            label = stringResource(R.string.hb_summary_crypto),
                            value = if (s.dynamicZsm) {
                                stringResource(R.string.hb_crypto_dynamic, s.algorithmName)
                            } else {
                                s.algorithmName
                            },
                        )
                    }
                }
            }

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    text = stringResource(R.string.action_keep_now),
                    onClick = onSendKeepNow,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
                TextButton(
                    text = stringResource(R.string.hb_clear_action),
                    onClick = { confirmClear = true },
                    modifier = Modifier.weight(1f),
                )
            }

            // Timeline list
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.hb_timeline_title, records.size),
                        fontSize = AppType.Footnote,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider()
                    if (records.isEmpty()) {
                        Text(
                            text = stringResource(R.string.hb_timeline_empty),
                            fontSize = AppType.Footnote,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    } else {
                        records.forEachIndexed { idx, rec ->
                            HeartbeatRecordRow(rec)
                            if (idx < records.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (confirmClear) {
        AppConfirmDialog(
            title = stringResource(R.string.hb_clear_title),
            message = stringResource(R.string.hb_clear_message),
            confirmText = stringResource(R.string.action_clear),
            destructive = true,
            onConfirm = {
                onClearHistory()
                confirmClear = false
            },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
private fun HeartbeatRecordRow(rec: HeartbeatRecord) {
    val appColors = LocalAppColors.current
    val dotColor = if (rec.success) appColors.success else appColors.danger
    val badgeText = stringResource(
        R.string.hb_record_badge,
        rec.trigger,
        stringResource(if (rec.success) R.string.hb_record_success else R.string.hb_record_fail),
    )
    val seqPart = if (rec.seq > 0) stringResource(R.string.hb_record_seq, rec.seq) else null
    val latencyPart = stringResource(R.string.hb_record_latency, rec.latencyMs)
    val intervalPart = if (rec.nextIntervalSec > 0) {
        stringResource(R.string.hb_record_next_interval, rec.nextIntervalSec)
    } else {
        null
    }
    val detailText = listOfNotNull(seqPart, latencyPart, intervalPart, rec.detail.ifEmpty { null })
        .joinToString(" · ")

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatTimestamp(rec.timestampMs, HB_FULL_FMT),
                    fontSize = AppType.Footnote,
                    fontWeight = FontWeight.SemiBold,
                )
                Box(
                    modifier = Modifier
                        .clip(AppShapes.badge)
                        .background(dotColor.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = badgeText,
                        fontSize = AppType.Micro,
                        color = dotColor,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Text(
                text = detailText,
                fontSize = AppType.Caption,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun formatDuration(durationMs: Long): String {
    val totalSec = durationMs / 1000L
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return when {
        hours > 0 -> stringResource(R.string.hb_duration_hours_minutes, hours, minutes)
        minutes > 0 -> stringResource(R.string.hb_duration_minutes_seconds, minutes, secs)
        else -> stringResource(R.string.hb_duration_seconds, secs)
    }
}

fun formatHeartbeatShortTime(timestampMs: Long): String =
    formatTimestamp(timestampMs, HB_TIME_FMT)

private fun formatTimestamp(timestampMs: Long, fmt: DateTimeFormatter): String =
    runCatching {
        Instant.ofEpochMilli(timestampMs).atZone(ZoneId.systemDefault()).format(fmt)
    }.getOrDefault("--:--:--")
