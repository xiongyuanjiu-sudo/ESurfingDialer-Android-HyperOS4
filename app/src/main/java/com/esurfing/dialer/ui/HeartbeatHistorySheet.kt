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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    GlassBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = "KEEP 心跳时间记录",
    ) {
        val records = snapshot.heartbeatHistory.asReversed()
        val s = snapshot.session
        val lastKeepText = if (snapshot.lastKeepAtMs > 0L) {
            formatTimestamp(snapshot.lastKeepAtMs, HB_FULL_FMT)
        } else {
            "暂无记录"
        }
        val onlineDurationText = if (snapshot.connectedSinceMs > 0L) {
            formatDuration((System.currentTimeMillis() - snapshot.connectedSinceMs).coerceAtLeast(0L))
        } else {
            "未建立会话"
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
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
                    SummaryRow("累计成功心跳", "${snapshot.keepSuccessCount} 次")
                    SummaryRow("最近一次心跳", lastKeepText)
                    SummaryRow(
                        "下次保活倒计时",
                        if (snapshot.keepIntervalSec > 0) "${snapshot.nextKeepRemainingSec}s / 周期 ${snapshot.keepIntervalSec}s"
                        else "未激活",
                    )
                    SummaryRow("本次会话在线", onlineDurationText)
                    if (s.userIp.isNotEmpty() || s.acIp.isNotEmpty()) {
                        SummaryRow("认证 IP / 网关", "${s.userIp.ifEmpty { "-" }} / ${s.acIp.ifEmpty { "-" }}")
                    }
                    if (s.algorithmName != "未协商") {
                        SummaryRow("加密协议", "${s.algorithmName}${if (s.dynamicZsm) " (动态ZSM)" else ""}")
                    }
                }
            }

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    text = "立即发送心跳",
                    onClick = onSendKeepNow,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
                TextButton(
                    text = "清空记录",
                    onClick = onClearHistory,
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
                        text = "历史时间线（最近 ${records.size} 条）",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider()
                    if (records.isEmpty()) {
                        Text(
                            text = "尚未产生 KEEP 心跳记录。认证成功后将按校园网网关下发的周期自动记录每次心跳时间与耗时。",
                            fontSize = 13.sp,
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
}

@Composable
private fun HeartbeatRecordRow(rec: HeartbeatRecord) {
    val dotColor = if (rec.success) Color(0xFF00B578) else Color(0xFFD94A4A)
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
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(dotColor.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "${rec.trigger} · ${if (rec.success) "成功" else "失败"}",
                        fontSize = 11.sp,
                        color = dotColor,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Text(
                text = buildString {
                    if (rec.seq > 0) append("#${rec.seq} · ")
                    append("耗时 ${rec.latencyMs}ms")
                    if (rec.nextIntervalSec > 0) append(" · 下次间隔 ${rec.nextIntervalSec}s")
                    if (rec.detail.isNotEmpty()) append(" · ${rec.detail}")
                },
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

fun formatHeartbeatShortTime(timestampMs: Long): String =
    formatTimestamp(timestampMs, HB_TIME_FMT)

private fun formatTimestamp(timestampMs: Long, fmt: DateTimeFormatter): String =
    runCatching {
        Instant.ofEpochMilli(timestampMs).atZone(ZoneId.systemDefault()).format(fmt)
    }.getOrDefault("--:--:--")

private fun formatDuration(durationMs: Long): String {
    val totalSec = durationMs / 1000L
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return when {
        hours > 0 -> "${hours}小时 ${minutes}分"
        minutes > 0 -> "${minutes}分 ${secs}秒"
        else -> "${secs}秒"
    }
}
