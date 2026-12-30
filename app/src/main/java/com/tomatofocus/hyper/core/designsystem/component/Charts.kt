package com.tomatofocus.hyper.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tomatofocus.hyper.core.designsystem.theme.TomatoText
import com.tomatofocus.hyper.core.designsystem.theme.TomatoTheme
import com.tomatofocus.hyper.core.util.TimeFormatter
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.miuixShape
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max

data class BarDatum(
    val label: String,
    val valueMs: Long,
    val detailTitle: String = label,
)

@Composable
fun FocusBarChart(
    data: List<BarDatum>,
    modifier: Modifier = Modifier,
    height: Dp = 176.dp,
    barColor: Color = MiuixTheme.colorScheme.primary,
    selectedColor: Color = TomatoTheme.colors.success,
) {
    if (data.isEmpty()) return
    var selectedIndex by remember(data) { mutableIntStateOf(-1) }
    val maxVal = max(data.maxOf { it.valueMs }, 60_000L)
    val trackColor = TomatoTheme.colors.ringTrack
    val secondaryText = TomatoTheme.colors.textSecondary
    val primaryText = TomatoTheme.colors.textPrimary

    Column(modifier = modifier.fillMaxWidth()) {
        if (selectedIndex in data.indices) {
            val item = data[selectedIndex]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.detailTitle,
                    fontSize = 13.sp,
                    color = secondaryText,
                )
                Text(
                    text = TimeFormatter.formatDurationHuman(item.valueMs),
                    style = TomatoText.tabularNumber(13, FontWeight.SemiBold, selectedColor),
                )
            }
        } else {
            Spacer(modifier = Modifier.height(26.dp))
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .pointerInput(data) {
                    detectTapGestures { offset ->
                        val slot = size.width / data.size.toFloat()
                        val idx = (offset.x / slot).toInt().coerceIn(0, data.lastIndex)
                        selectedIndex = if (selectedIndex == idx) -1 else idx
                    }
                },
        ) {
            val count = data.size
            val slotW = size.width / count.toFloat()
            val barW = (slotW * (if (count > 20) 0.56f else 0.44f)).coerceIn(3.dp.toPx(), 24.dp.toPx())
            val chartH = size.height - 20.dp.toPx()

            // Horizontal guideline at 50% and 100%
            drawLine(
                color = trackColor,
                start = Offset(0f, 0f),
                end = Offset(size.width, 0f),
                strokeWidth = 1.dp.toPx(),
            )
            drawLine(
                color = trackColor,
                start = Offset(0f, chartH / 2f),
                end = Offset(size.width, chartH / 2f),
                strokeWidth = 1.dp.toPx(),
            )
            drawLine(
                color = trackColor,
                start = Offset(0f, chartH),
                end = Offset(size.width, chartH),
                strokeWidth = 1.dp.toPx(),
            )

            data.forEachIndexed { idx, datum ->
                val x = idx * slotW + (slotW - barW) / 2f
                val ratio = (datum.valueMs.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                val barH = if (datum.valueMs > 0L) max(ratio * chartH, 4.dp.toPx()) else 0f
                val top = chartH - barH
                val color = if (idx == selectedIndex) selectedColor else if (datum.valueMs > 0L) barColor else trackColor.copy(alpha = 0.35f)
                val drawH = if (barH > 0f) barH else 2.dp.toPx()
                val drawTop = if (barH > 0f) top else chartH - drawH
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, drawTop),
                    size = Size(barW, drawH),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )
            }
        }

        // Bottom labels (sparsified when many bars)
        val step = when {
            data.size > 24 -> 6
            data.size > 15 -> 4
            else -> 1
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            data.forEachIndexed { idx, datum ->
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (idx % step == 0 || idx == data.lastIndex && data.size <= 12) {
                        Text(
                            text = datum.label,
                            fontSize = 10.sp,
                            color = if (idx == selectedIndex) primaryText else secondaryText,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

data class TimelineBlock(
    val sessionId: Long,
    val startAt: Long,
    val endAt: Long,
    val color: Color,
    val label: String,
)

@Composable
fun FocusTimelineStrip(
    blocks: List<TimelineBlock>,
    dayStartMs: Long,
    onBlockClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val trackColor = TomatoTheme.colors.ringTrack
    val secondary = TomatoTheme.colors.textSecondary
    val dayLenMs = (24L * 3600_000L).toFloat()

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(miuixShape(10.dp))
                .pointerInput(blocks, dayStartMs) {
                    detectTapGestures { offset ->
                        val ratio = (offset.x / size.width).coerceIn(0f, 1f)
                        val tappedMs = dayStartMs + (ratio * dayLenMs).toLong()
                        blocks.firstOrNull { tappedMs in it.startAt..it.endAt }?.let {
                            onBlockClick(it.sessionId)
                        }
                    }
                },
        ) {
            drawRoundRect(
                color = trackColor,
                size = size,
                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
            )
            // Subtle 6h ticks
            listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
                drawLine(
                    color = secondary.copy(alpha = 0.2f),
                    start = Offset(size.width * frac, 4.dp.toPx()),
                    end = Offset(size.width * frac, size.height - 4.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            blocks.forEach { block ->
                val s = ((block.startAt - dayStartMs).coerceAtLeast(0L) / dayLenMs).coerceIn(0f, 1f)
                val e = ((block.endAt - dayStartMs).coerceAtLeast(0L) / dayLenMs).coerceIn(0f, 1f)
                val x = s * size.width
                val w = max((e - s) * size.width, 4.dp.toPx())
                drawRoundRect(
                    color = block.color,
                    topLeft = Offset(x, 3.dp.toPx()),
                    size = Size(w, size.height - 6.dp.toPx()),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("0", "6", "12", "18", "24").forEach { hour ->
                Text(text = hour, fontSize = 11.sp, color = secondary)
            }
        }
    }
}

data class DonutSlice(
    val label: String,
    val valueMs: Long,
    val color: Color,
)

@Composable
fun SubjectDonutChart(
    slices: List<DonutSlice>,
    modifier: Modifier = Modifier,
) {
    val total = slices.sumOf { it.valueMs }.coerceAtLeast(1L)
    val trackColor = TomatoTheme.colors.ringTrack
    val textPrimary = TomatoTheme.colors.textPrimary
    val textSecondary = TomatoTheme.colors.textSecondary

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(116.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(112.dp)) {
                val stroke = 16.dp.toPx()
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val topLeft = Offset(stroke / 2f, stroke / 2f)
                if (slices.isEmpty() || slices.all { it.valueMs <= 0L }) {
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Butt),
                    )
                } else {
                    var start = -90f
                    slices.forEach { s ->
                        if (s.valueMs <= 0L) return@forEach
                        val sweep = (s.valueMs.toFloat() / total.toFloat()) * 360f
                        drawArc(
                            color = s.color,
                            startAngle = start,
                            sweepAngle = max(sweep - 1.5f, 1f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(stroke, cap = StrokeCap.Butt),
                        )
                        start += sweep
                    }
                }
            }
            Text(
                text = TimeFormatter.formatDurationCompact(slices.sumOf { it.valueMs }),
                style = TomatoText.tabularNumber(14, FontWeight.SemiBold, textPrimary),
            )
        }
        Spacer(modifier = Modifier.width(18.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            slices.take(5).forEach { slice ->
                val pct = ((slice.valueMs * 100f) / total).toInt()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(miuixShape(50.dp))
                            .background(slice.color),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = slice.label,
                        fontSize = 14.sp,
                        color = textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "$pct%",
                        style = TomatoText.tabularNumber(13, FontWeight.Medium, textSecondary),
                    )
                }
            }
        }
    }
}

@Composable
fun YearHeatmapChart(
    dayValuesMs: List<Long>, // 365 days ending today or Dec 31
    goalMs: Long,
    modifier: Modifier = Modifier,
    baseColor: Color = MiuixTheme.colorScheme.primary,
) {
    val emptyColor = TomatoTheme.colors.ringTrack
    val cols = (dayValuesMs.size + 6) / 7
    val safeGoal = goalMs.coerceAtLeast(15 * 60_000L)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp),
    ) {
        if (cols <= 0) return@Canvas
        val gap = 2.dp.toPx()
        val cellSize = ((size.width - gap * (cols - 1)) / cols).coerceAtMost((size.height - gap * 6) / 7f)
        val totalW = cellSize * cols + gap * (cols - 1)
        val offsetX = (size.width - totalW) / 2f

        dayValuesMs.forEachIndexed { idx, value ->
            val col = idx / 7
            val row = idx % 7
            val ratio = value.toFloat() / safeGoal.toFloat()
            val color = when {
                value <= 0L -> emptyColor
                ratio < 0.35f -> baseColor.copy(alpha = 0.28f)
                ratio < 0.7f -> baseColor.copy(alpha = 0.50f)
                ratio < 1.0f -> baseColor.copy(alpha = 0.74f)
                else -> baseColor
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(offsetX + col * (cellSize + gap), row * (cellSize + gap)),
                size = Size(cellSize, cellSize),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            )
        }
    }
}

data class GanttBlock(
    val startAt: Long,
    val endAt: Long,
    val color: Color,
    val label: String,
)

@Composable
fun SessionGanttBar(
    blocks: List<GanttBlock>,
    sessionStart: Long,
    sessionEnd: Long,
    modifier: Modifier = Modifier,
) {
    val span = (sessionEnd - sessionStart).coerceAtLeast(1L).toFloat()
    val track = TomatoTheme.colors.ringTrack
    val zone = remember { ZoneId.systemDefault() }
    val fmt = remember { java.time.format.DateTimeFormatter.ofPattern("HH:mm") }
    val startLabel = remember(sessionStart) { Instant.ofEpochMilli(sessionStart).atZone(zone).format(fmt) }
    val endLabel = remember(sessionEnd) { Instant.ofEpochMilli(sessionEnd).atZone(zone).format(fmt) }

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(miuixShape(8.dp)),
        ) {
            drawRoundRect(
                color = track,
                size = size,
                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
            )
            blocks.forEach { b ->
                val s = ((b.startAt - sessionStart).coerceAtLeast(0L) / span).coerceIn(0f, 1f)
                val e = ((b.endAt - sessionStart).coerceAtLeast(0L) / span).coerceIn(0f, 1f)
                val w = max((e - s) * size.width, 2.dp.toPx())
                drawRect(
                    color = b.color,
                    topLeft = Offset(s * size.width, 0f),
                    size = Size(w, size.height),
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = startLabel, fontSize = 11.sp, color = TomatoTheme.colors.textSecondary)
            Text(text = endLabel, fontSize = 11.sp, color = TomatoTheme.colors.textSecondary)
        }
    }
}
