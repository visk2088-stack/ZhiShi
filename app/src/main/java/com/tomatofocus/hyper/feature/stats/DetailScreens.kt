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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tomatofocus.hyper.core.data.db.AppUsageSegmentEntity
import com.tomatofocus.hyper.core.data.db.SessionMode
import com.tomatofocus.hyper.core.data.db.SessionStatus
import com.tomatofocus.hyper.core.designsystem.component.GanttBlock
import com.tomatofocus.hyper.core.designsystem.component.SessionGanttBar
import com.tomatofocus.hyper.core.designsystem.theme.TomatoTagPalette
import com.tomatofocus.hyper.core.designsystem.theme.TomatoText
import com.tomatofocus.hyper.core.designsystem.theme.TomatoTheme
import com.tomatofocus.hyper.core.util.TimeFormatter
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.theme.miuixCapsuleShape
import top.yukonga.miuix.kmp.theme.miuixShape
import top.yukonga.miuix.kmp.utils.overScrollVertical
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun SessionDetailScreen(
    sessionId: Long,
    viewModel: StatsViewModel,
    onBack: () -> Unit,
) {
    LaunchedEffect(sessionId) { viewModel.loadSessionDetail(sessionId) }
    val detail by viewModel.sessionDetail.collectAsState()
    val session = detail.session
    val zone = remember { ZoneId.systemDefault() }
    val dtFmt = remember { DateTimeFormatter.ofPattern("M月d日 HH:mm") }
    val tmFmt = remember { DateTimeFormatter.ofPattern("HH:mm:ss") }

    var showDeleteDialog by remember { mutableStateOf(false) }
    var noteDraft by remember(session?.note) { mutableStateOf(session?.note.orEmpty()) }

    Scaffold(
        containerColor = TomatoTheme.colors.pageBackground,
        topBar = {
            SmallTopAppBar(
                title = "专注详情",
                color = TomatoTheme.colors.pageBackground,
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
                },
                actions = {
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(Icons.Rounded.DeleteOutline, "删除记录", tint = TomatoTheme.colors.danger)
                    }
                },
            )
        },
    ) { innerPadding ->
        if (session == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("正在加载…", color = TomatoTheme.colors.textSecondary)
            }
            return@Scaffold
        }

        val endAt = session.endAt ?: (session.startAt + session.effectiveMs)
        val pkgColorMap = remember(detail.appTotals) {
            detail.appTotals.mapIndexed { idx, row ->
                row.packageName to if (row.packageName == AppUsageSegmentEntity.SCREEN_OFF_PACKAGE) {
                    Color(0xFF7B8794)
                } else TomatoTagPalette[idx % TomatoTagPalette.size]
            }.toMap()
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .overScrollVertical(),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = 32.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = TimeFormatter.formatDurationHuman(session.effectiveMs),
                            style = TomatoText.tabularTimerStyle(28, FontWeight.Bold, TomatoTheme.colors.textPrimary),
                        )
                        val modeLabel = if (session.mode == SessionMode.STOPWATCH) "正计时学习" else "倒计时番茄"
                        val statusLabel = when (session.status) {
                            SessionStatus.COMPLETED -> "已完成"
                            SessionStatus.ABORTED -> "提前放弃"
                            SessionStatus.ABORTED_EMERGENCY -> "紧急退出"
                            SessionStatus.INTERRUPTED -> "重启中断"
                            else -> session.status.name
                        }
                        Text(
                            text = "$modeLabel · $statusLabel · ${detail.tag?.name ?: "未分类"}",
                            fontSize = 13.sp,
                            color = TomatoTheme.colors.textSecondary,
                        )
                        Text(
                            text = "${Instant.ofEpochMilli(session.startAt).atZone(zone).format(dtFmt)} — ${Instant.ofEpochMilli(endAt).atZone(zone).format(tmFmt)}",
                            fontSize = 13.sp,
                            color = TomatoTheme.colors.textSecondary,
                        )
                        Text(
                            text = "暂停 ${session.pauseCount} 次（${TimeFormatter.formatDurationCompact(session.pausedMs)}） · 拦截 ${detail.blocks.size} 次",
                            fontSize = 13.sp,
                            color = TomatoTheme.colors.textSecondary,
                        )
                    }
                }
            }

            if (detail.segments.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("应用切换时间轴", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TomatoTheme.colors.textPrimary)
                            SessionGanttBar(
                                blocks = detail.segments.map { seg ->
                                    GanttBlock(
                                        startAt = seg.startAt,
                                        endAt = seg.endAt,
                                        color = pkgColorMap[seg.packageName] ?: Color(0xFF3482FF),
                                        label = seg.labelSnapshot,
                                    )
                                },
                                sessionStart = session.startAt,
                                sessionEnd = endAt,
                            )
                            detail.appTotals.forEach { row ->
                                val dotColor = pkgColorMap[row.packageName] ?: Color(0xFF3482FF)
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size(8.dp).clip(miuixCapsuleShape()).background(dotColor))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    if (row.packageName == AppUsageSegmentEntity.SCREEN_OFF_PACKAGE) {
                                        Icon(Icons.Rounded.NightlightRound, null, tint = TomatoTheme.colors.textSecondary, modifier = Modifier.size(16.dp))
                                    } else {
                                        val icon = remember(row.packageName) { viewModel.appCatalog.getAppIcon(row.packageName, 64) }
                                        if (icon != null) Image(icon, null, modifier = Modifier.size(20.dp).clip(miuixShape(5.dp)))
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(row.label, fontSize = 14.sp, modifier = Modifier.weight(1f), color = TomatoTheme.colors.textPrimary)
                                    Text(
                                        TimeFormatter.formatDurationHuman(row.durationMs),
                                        style = TomatoText.tabularNumber(13, FontWeight.Medium, TomatoTheme.colors.textSecondary),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (detail.blocks.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("拦截记录（${detail.blocks.size}）", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TomatoTheme.colors.danger)
                            detail.blocks.forEach { b ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(b.labelSnapshot, fontSize = 13.sp, color = TomatoTheme.colors.textPrimary)
                                    Text(
                                        Instant.ofEpochMilli(b.at).atZone(zone).format(tmFmt),
                                        style = TomatoText.tabularNumber(12, FontWeight.Normal, TomatoTheme.colors.textSecondary),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("备注", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TomatoTheme.colors.textPrimary)
                        TextField(value = noteDraft, onValueChange = { noteDraft = it }, label = "添加或修改备注", modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = { viewModel.updateSessionNoteAndTag(sessionId, session.tagId, noteDraft) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) { Text("保存备注", color = Color.White) }
                    }
                }
            }
        }
    }

    SuperDialog(
        show = showDeleteDialog,
        title = "删除这条专注记录？",
        summary = "删除后相关统计将自动重新计算。",
        onDismissRequest = { showDeleteDialog = false },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton("取消", { showDeleteDialog = false }, modifier = Modifier.weight(1f))
            Button(
                onClick = {
                    showDeleteDialog = false
                    viewModel.deleteSession(sessionId, onBack)
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(color = TomatoTheme.colors.danger, contentColor = Color.White),
            ) { Text("删除", color = Color.White) }
        }
    }
}

@Composable
fun AppFocusDetailScreen(
    packageName: String,
    appLabel: String,
    viewModel: StatsViewModel,
    onOpenSessionDetail: (Long) -> Unit,
    onBack: () -> Unit,
) {
    LaunchedEffect(packageName) { viewModel.loadAppFocusDetail(packageName) }
    val items by viewModel.appDetail.collectAsState()
    val zone = remember { ZoneId.systemDefault() }
    val fmt = remember { DateTimeFormatter.ofPattern("M月d日 HH:mm") }

    Scaffold(
        containerColor = TomatoTheme.colors.pageBackground,
        topBar = {
            SmallTopAppBar(
                title = appLabel,
                color = TomatoTheme.colors.pageBackground,
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .overScrollVertical(),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = 32.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                val total = items.sumOf { it.durationMs }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("累计在专注中使用", fontSize = 13.sp, color = TomatoTheme.colors.textSecondary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            TimeFormatter.formatDurationHuman(total),
                            style = TomatoText.tabularTimerStyle(26, FontWeight.Bold, TomatoTheme.colors.textPrimary),
                        )
                        Text("共出现在 ${items.size} 次专注中", fontSize = 12.sp, color = TomatoTheme.colors.textSecondary)
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        items.forEach { item ->
                            SuperArrow(
                                title = Instant.ofEpochMilli(item.session.startAt).atZone(zone).format(fmt),
                                summary = "本应用使用 ${TimeFormatter.formatDurationHuman(item.durationMs)}",
                                onClick = { onOpenSessionDetail(item.session.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}
