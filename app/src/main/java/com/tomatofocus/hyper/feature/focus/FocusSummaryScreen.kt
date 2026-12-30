package com.tomatofocus.hyper.feature.focus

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NightlightRound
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tomatofocus.hyper.core.data.db.AppUsageSegmentEntity
import com.tomatofocus.hyper.core.data.db.SessionStatus
import com.tomatofocus.hyper.core.designsystem.theme.TomatoText
import com.tomatofocus.hyper.core.designsystem.theme.TomatoTheme
import com.tomatofocus.hyper.core.util.TimeFormatter
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.miuixCapsuleShape
import top.yukonga.miuix.kmp.theme.miuixShape
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
fun FocusSummaryScreen(
    viewModel: FocusViewModel,
) {
    val state by viewModel.focusState.collectAsState()
    val tags by viewModel.tags.collectAsState()
    val usedApps by viewModel.summaryApps.collectAsState()
    val blocks by viewModel.summaryBlocks.collectAsState()

    var selectedMood by remember { mutableStateOf<Int?>(3) }
    var selectedTagId by remember(state.tagId) { mutableStateOf(state.tagId) }
    var noteText by remember { mutableStateOf("") }

    val statusTitle = when (state.lastStatus) {
        SessionStatus.COMPLETED -> "专注完成"
        SessionStatus.ABORTED_EMERGENCY -> "已紧急退出"
        SessionStatus.ABORTED -> "提前结束"
        else -> "专注总结"
    }
    val statusColor = when (state.lastStatus) {
        SessionStatus.COMPLETED -> TomatoTheme.colors.success
        SessionStatus.ABORTED_EMERGENCY -> TomatoTheme.colors.danger
        else -> TomatoTheme.colors.warning
    }

    Scaffold(
        containerColor = TomatoTheme.colors.pageBackground,
        topBar = {
            TopAppBar(
                title = statusTitle,
                color = TomatoTheme.colors.pageBackground,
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp, horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = TimeFormatter.formatDurationHuman(state.lastEffectiveMs),
                            style = TomatoText.tabularTimerStyle(36, FontWeight.Bold, statusColor),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "拦截分心 ${blocks.size} 次 · 暂停 ${state.pauseCount} 次",
                            fontSize = 13.sp,
                            color = TomatoTheme.colors.textSecondary,
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            listOf(1 to "吃力", 2 to "一般", 3 to "专注").forEach { (mood, label) ->
                                val emoji = when (mood) { 1 -> "😫"; 2 -> "😐"; else -> "😄" }
                                val active = selectedMood == mood
                                Column(
                                    modifier = Modifier
                                        .clip(miuixShape(14.dp))
                                        .background(if (active) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                                        .clickable { selectedMood = mood }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(emoji, fontSize = 26.sp)
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        label,
                                        fontSize = 12.sp,
                                        color = if (active) MiuixTheme.colorScheme.primary else TomatoTheme.colors.textSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (tags.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("科目", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TomatoTheme.colors.textPrimary)
                            Spacer(modifier = Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(tags, key = { it.id }) { tag ->
                                    val selected = selectedTagId == tag.id
                                    val c = Color(tag.colorArgb)
                                    Box(
                                        modifier = Modifier
                                            .clip(miuixCapsuleShape())
                                            .background(if (selected) c else TomatoTheme.colors.subtleSurface)
                                            .clickable { selectedTagId = if (selected) null else tag.id }
                                            .padding(horizontal = 14.dp, vertical = 7.dp),
                                    ) {
                                        Text(
                                            tag.name,
                                            fontSize = 13.sp,
                                            color = if (selected) Color.White else TomatoTheme.colors.textPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (usedApps.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("期间使用的应用", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TomatoTheme.colors.textPrimary)
                            val maxDur = usedApps.maxOf { it.durationMs }.coerceAtLeast(1L)
                            usedApps.take(5).forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (row.packageName == AppUsageSegmentEntity.SCREEN_OFF_PACKAGE) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(miuixShape(8.dp))
                                                .background(TomatoTheme.colors.subtleSurface),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(Icons.Rounded.NightlightRound, null, tint = TomatoTheme.colors.textSecondary, modifier = Modifier.size(16.dp))
                                        }
                                    } else {
                                        val icon = remember(row.packageName) { viewModel.appCatalog.getAppIcon(row.packageName, 72) }
                                        if (icon != null) {
                                            Image(icon, null, modifier = Modifier.size(28.dp).clip(miuixShape(8.dp)))
                                        } else {
                                            Box(modifier = Modifier.size(28.dp).clip(miuixShape(8.dp)).background(TomatoTheme.colors.subtleSurface))
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(row.label, fontSize = 14.sp, color = TomatoTheme.colors.textPrimary)
                                            Text(
                                                TimeFormatter.formatDurationCompact(row.durationMs),
                                                style = TomatoText.tabularNumber(13, FontWeight.Medium, TomatoTheme.colors.textSecondary),
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(5.dp)
                                                .clip(miuixCapsuleShape())
                                                .background(TomatoTheme.colors.ringTrack),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth((row.durationMs.toFloat() / maxDur).coerceIn(0.05f, 1f))
                                                    .height(5.dp)
                                                    .clip(miuixCapsuleShape())
                                                    .background(MiuixTheme.colorScheme.primary),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        TextField(
                            value = noteText,
                            onValueChange = { noteText = it },
                            label = "写一句备注（可选）",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (state.suggestedBreakMode != null) {
                        Button(
                            onClick = { viewModel.startBreakFromSummary(selectedMood, selectedTagId, noteText) },
                            modifier = Modifier.fillMaxWidth().height(54.dp),
                            cornerRadius = 16.dp,
                            colors = ButtonDefaults.buttonColors(
                                color = TomatoTheme.colors.success,
                                contentColor = Color.White,
                            ),
                        ) {
                            Text(
                                "开始休息 ${state.suggestedBreakMinutes} 分钟",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    TextButton(
                        text = "完成",
                        onClick = { viewModel.completeSummary(selectedMood, selectedTagId, noteText) },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        cornerRadius = 16.dp,
                    )
                }
            }
        }
    }
}
