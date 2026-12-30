package com.tomatofocus.hyper.feature.stats

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tomatofocus.hyper.core.data.db.AppUsageSegmentEntity
import com.tomatofocus.hyper.core.data.db.SessionMode
import com.tomatofocus.hyper.core.data.db.SessionStatus
import com.tomatofocus.hyper.core.designsystem.component.FocusBarChart
import com.tomatofocus.hyper.core.designsystem.component.FocusTimelineStrip
import com.tomatofocus.hyper.core.designsystem.component.SubjectDonutChart
import com.tomatofocus.hyper.core.designsystem.component.YearHeatmapChart
import com.tomatofocus.hyper.core.designsystem.theme.TomatoText
import com.tomatofocus.hyper.core.designsystem.theme.TomatoTheme
import com.tomatofocus.hyper.core.hyperos.HyperOsIntents
import com.tomatofocus.hyper.core.util.TimeFormatter
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.miuixCapsuleShape
import top.yukonga.miuix.kmp.theme.miuixShape
import top.yukonga.miuix.kmp.utils.overScrollVertical
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun StatsScreen(
    viewModel: StatsViewModel,
    bottomContentPadding: PaddingValues,
    onOpenSessionDetail: (Long) -> Unit,
    onOpenAppDetail: (String, String) -> Unit,
) {
    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    val context = LocalContext.current
    val st by viewModel.uiState.collectAsState()
    val scrollBehavior = MiuixScrollBehavior()
    val zone = remember { ZoneId.systemDefault() }
    val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm") }
    var showUsageAccessDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = TomatoTheme.colors.pageBackground,
        topBar = {
            TopAppBar(
                title = "统计",
                color = TomatoTheme.colors.pageBackground,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .overScrollVertical(),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 6.dp,
                bottom = bottomContentPadding.calculateBottomPadding() + 24.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Period selector + date switcher
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TabRow(
                        tabs = listOf("日", "周", "月", "年"),
                        selectedTabIndex = st.period.ordinal,
                        onTabSelected = { idx -> viewModel.selectPeriod(StatsPeriod.entries[idx]) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 38.dp,
                        cornerRadius = 19.dp,
                        colors = TabRowDefaults.tabRowColors(
                            backgroundColor = TomatoTheme.colors.subtleSurface,
                            selectedBackgroundColor = TomatoTheme.colors.cardSurface,
                            contentColor = TomatoTheme.colors.textSecondary,
                            selectedContentColor = TomatoTheme.colors.textPrimary,
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { viewModel.shiftPeriod(-1) }) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一周期")
                        }
                        Text(
                            text = st.rangeTitle,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TomatoTheme.colors.textPrimary,
                        )
                        IconButton(onClick = { viewModel.shiftPeriod(1) }) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "下一周期")
                        }
                    }
                }
            }

            // Overview Card
            item {
                val deltaText = when {
                    st.prevFocusMs <= 0L && st.totalFocusMs > 0L -> "较上期新增"
                    st.prevFocusMs <= 0L -> "较上期持平"
                    else -> {
                        val pct = (((st.totalFocusMs - st.prevFocusMs) * 100f) / st.prevFocusMs).toInt()
                        if (pct >= 0) "较上期 ↑$pct%" else "较上期 ↓${-pct}%"
                    }
                }
                val deltaColor = if (st.totalFocusMs >= st.prevFocusMs) TomatoTheme.colors.success else TomatoTheme.colors.warning

                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1.2f)) {
                            Text(
                                text = TimeFormatter.formatDurationCompact(st.totalFocusMs),
                                style = TomatoText.tabularTimerStyle(30, FontWeight.Bold, TomatoTheme.colors.textPrimary),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = deltaText,
                                fontSize = 12.sp,
                                color = deltaColor,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "${st.completedPomodoros} 🍅 · 完成率 ${st.completionRatePct}%",
                                style = TomatoText.tabularNumber(13, FontWeight.Medium, TomatoTheme.colors.textPrimary),
                            )
                            Text(
                                text = "连续 ${st.currentStreak} 天 · 最长 ${st.bestStreak} 天",
                                style = TomatoText.tabularNumber(12, FontWeight.Normal, TomatoTheme.colors.textSecondary),
                            )
                        }
                    }
                }
            }

            // Bar Chart Card
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = when (st.period) {
                                StatsPeriod.DAY -> "时段分布"
                                StatsPeriod.WEEK -> "每日专注"
                                StatsPeriod.MONTH -> "月度趋势"
                                StatsPeriod.YEAR -> "年度月分布"
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TomatoTheme.colors.textPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FocusBarChart(data = st.bars)
                    }
                }
            }

            // Day Timeline Strip
            if (st.period == StatsPeriod.DAY && st.timelineBlocks.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("今日时间轴", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TomatoTheme.colors.textPrimary)
                            Spacer(modifier = Modifier.height(12.dp))
                            FocusTimelineStrip(
                                blocks = st.timelineBlocks,
                                dayStartMs = st.dayStartMs,
                                onBlockClick = onOpenSessionDetail,
                            )
                        }
                    }
                }
            }

            // Year Heatmap Card
            if (st.period == StatsPeriod.YEAR && st.heatmapValuesMs.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("年度热力图", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TomatoTheme.colors.textPrimary)
                            Spacer(modifier = Modifier.height(12.dp))
                            YearHeatmapChart(
                                dayValuesMs = st.heatmapValuesMs,
                                goalMs = st.goalMs,
                            )
                        }
                    }
                }
            }

            // Apps used during focus
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("专注时用的应用", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TomatoTheme.colors.textPrimary)
                            if (st.period == StatsPeriod.DAY) {
                                TextButton(
                                    text = if (st.showFullDayCompare && st.hasUsageAccess) "隐藏全天" else "对比全天",
                                    onClick = {
                                        if (st.hasUsageAccess) viewModel.toggleFullDayCompare()
                                        else showUsageAccessDialog = true
                                    },
                                )
                            }
                        }

                        if (st.appStats.isEmpty()) {
                            Text("本周期暂无应用使用记录", fontSize = 13.sp, color = TomatoTheme.colors.textSecondary)
                        } else {
                            val maxMs = st.appStats.maxOf { it.durationMs }.coerceAtLeast(1L)
                            st.appStats.take(10).forEach { row ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(miuixShape(10.dp))
                                        .clickable {
                                            if (row.packageName != AppUsageSegmentEntity.SCREEN_OFF_PACKAGE) {
                                                onOpenAppDetail(row.packageName, row.label)
                                            }
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (row.packageName == AppUsageSegmentEntity.SCREEN_OFF_PACKAGE) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(miuixShape(9.dp))
                                                .background(TomatoTheme.colors.subtleSurface),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(Icons.Rounded.NightlightRound, null, tint = TomatoTheme.colors.textSecondary, modifier = Modifier.size(18.dp))
                                        }
                                    } else {
                                        val icon = remember(row.packageName) { viewModel.appCatalog.getAppIcon(row.packageName, 84) }
                                        if (icon != null) {
                                            Image(icon, null, modifier = Modifier.size(32.dp).clip(miuixShape(9.dp)))
                                        } else {
                                            Box(
                                                modifier = Modifier.size(32.dp).clip(miuixShape(9.dp)).background(TomatoTheme.colors.subtleSurface),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(row.label.take(1), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TomatoTheme.colors.textSecondary)
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(row.label, fontSize = 14.sp, color = TomatoTheme.colors.textPrimary, maxLines = 1)
                                            val rightLabel = buildString {
                                                append(TimeFormatter.formatDurationCompact(row.durationMs))
                                                if (row.fullDayMs != null && row.fullDayMs > 0L) {
                                                    append(" / 全天 ${TimeFormatter.formatDurationCompact(row.fullDayMs)}")
                                                }
                                            }
                                            Text(
                                                rightLabel,
                                                style = TomatoText.tabularNumber(12, FontWeight.Medium, TomatoTheme.colors.textSecondary),
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(5.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(miuixCapsuleShape())
                                                .background(TomatoTheme.colors.ringTrack),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth((row.durationMs.toFloat() / maxMs).coerceIn(0.04f, 1f))
                                                    .height(6.dp)
                                                    .clip(miuixCapsuleShape())
                                                    .background(
                                                        if (row.packageName == AppUsageSegmentEntity.SCREEN_OFF_PACKAGE) Color(0xFF7B8794)
                                                        else MiuixTheme.colorScheme.primary
                                                    ),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (st.totalBlocks > 0) {
                            val summary = st.blockedBreakdown.take(4).joinToString(" · ") { "${it.label}×${it.count}" }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(miuixShape(10.dp))
                                    .background(TomatoTheme.colors.danger.copy(alpha = 0.08f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = "拦截分心 ${st.totalBlocks} 次：$summary",
                                    fontSize = 12.sp,
                                    color = TomatoTheme.colors.danger,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }

            // Subject Donut Chart
            if (st.donutSlices.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("科目占比", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TomatoTheme.colors.textPrimary)
                            Spacer(modifier = Modifier.height(14.dp))
                            SubjectDonutChart(slices = st.donutSlices)
                        }
                    }
                }
            }

            // Focus History List
            if (st.sessions.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column {
                            Text(
                                "专注记录",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TomatoTheme.colors.textPrimary,
                                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp),
                            )
                            st.sessions.take(25).forEach { s ->
                                val tag = s.tagId?.let { st.tagsById[it] }
                                val startStr = Instant.ofEpochMilli(s.startAt).atZone(zone).format(timeFmt)
                                val endStr = s.endAt?.let { Instant.ofEpochMilli(it).atZone(zone).format(timeFmt) } ?: "--:--"
                                val modeStr = if (s.mode == SessionMode.STOPWATCH) "正计时" else (tag?.name ?: "知时专注")
                                val statusIcon = when (s.status) {
                                    SessionStatus.COMPLETED -> "✓"
                                    SessionStatus.ABORTED_EMERGENCY -> "!"
                                    else -> "·"
                                }
                                SuperArrow(
                                    title = "$startStr-$endStr  $modeStr",
                                    summary = "${TimeFormatter.formatDurationHuman(s.effectiveMs)}${if (s.guardDegraded) " · 应用锁曾离线" else ""}",
                                    endActions = {
                                        Text(
                                            statusIcon,
                                            color = if (s.status == SessionStatus.COMPLETED) TomatoTheme.colors.success else TomatoTheme.colors.warning,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    },
                                    onClick = { onOpenSessionDetail(s.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    SuperDialog(
        show = showUsageAccessDialog,
        title = "开启使用情况访问",
        summary = "授权后即可对比全天应用屏幕使用时间，并校准专注期间的精确时长。",
        onDismissRequest = { showUsageAccessDialog = false },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton("取消", { showUsageAccessDialog = false }, modifier = Modifier.weight(1f))
            Button(
                onClick = {
                    showUsageAccessDialog = false
                    HyperOsIntents.openUsageAccessSettings(context)
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text("立即授权", color = Color.White)
            }
        }
    }
}
