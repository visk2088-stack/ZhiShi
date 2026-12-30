package com.tomatofocus.hyper.feature.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tomatofocus.hyper.BuildConfig
import com.tomatofocus.hyper.core.data.prefs.RefreshRateMode
import com.tomatofocus.hyper.core.data.prefs.ThemeMode
import com.tomatofocus.hyper.core.data.prefs.UserPreferencesRepository
import com.tomatofocus.hyper.core.data.prefs.UserSettings
import com.tomatofocus.hyper.core.data.repo.BackupManager
import com.tomatofocus.hyper.core.designsystem.refresh.DisplayRefreshController
import com.tomatofocus.hyper.core.designsystem.theme.TomatoTheme
import com.tomatofocus.hyper.core.hyperos.HyperOsIntents
import com.tomatofocus.hyper.core.hyperos.RomDetector
import com.tomatofocus.hyper.engine.AlarmScheduler
import com.tomatofocus.hyper.stats.StatsAggregator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
fun SettingsScreen(
    prefs: UserPreferencesRepository,
    backupManager: BackupManager,
    statsAggregator: StatsAggregator,
    alarmScheduler: AlarmScheduler,
    bottomContentPadding: PaddingValues,
    onOpenPermissions: () -> Unit,
    onOpenWhitelist: (Long) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by prefs.settings.collectAsState(initial = UserSettings())
    val scrollBehavior = MiuixScrollBehavior()

    var showClearDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var refreshSummary by remember { mutableStateOf(DisplayRefreshController.describeScreen(context)) }
    LaunchedEffect(settings.refreshRateMode) {
        delay(250L)
        refreshSummary = DisplayRefreshController.describeScreen(context)
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = backupManager.exportJsonToUri(uri)
                val msg = res.fold({ "已导出 $it 条专注记录" }, { "导出失败：${it.message}" })
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = backupManager.importJsonFromUri(uri)
                val msg = res.fold({ "已导入并重建统计（$it 条记录）" }, { "导入失败：${it.message}" })
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = backupManager.exportCsvToUri(uri)
                val msg = res.fold({ "已导出 CSV（$it 条记录）" }, { "导出失败：${it.message}" })
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        containerColor = TomatoTheme.colors.pageBackground,
        topBar = {
            TopAppBar(
                title = "我的",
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
                bottom = bottomContentPadding.calculateBottomPadding() + 28.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { SmallTitle("专注设置") }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SuperDropdown(
                        items = listOf("30 分钟", "60 分钟", "90 分钟", "120 分钟", "180 分钟", "240 分钟"),
                        selectedIndex = listOf(30, 60, 90, 120, 180, 240).indexOf(settings.dailyGoalMinutes).coerceAtLeast(1),
                        title = "每日学习目标",
                        onSelectedIndexChange = { idx ->
                            val vals = listOf(30, 60, 90, 120, 180, 240)
                            scope.launch { prefs.updateDailyGoalMinutes(vals[idx]) }
                        },
                    )
                    SuperDropdown(
                        items = listOf("3 分钟", "5 分钟", "10 分钟"),
                        selectedIndex = listOf(3, 5, 10).indexOf(settings.shortBreakMinutes).coerceAtLeast(1),
                        title = "短休时长",
                        onSelectedIndexChange = { idx ->
                            val vals = listOf(3, 5, 10)
                            scope.launch { prefs.updatePomodoroCycle(shortBreakMinutes = vals[idx]) }
                        },
                    )
                    SuperDropdown(
                        items = listOf("10 分钟", "15 分钟", "20 分钟", "30 分钟"),
                        selectedIndex = listOf(10, 15, 20, 30).indexOf(settings.longBreakMinutes).coerceAtLeast(1),
                        title = "长休时长",
                        onSelectedIndexChange = { idx ->
                            val vals = listOf(10, 15, 20, 30)
                            scope.launch { prefs.updatePomodoroCycle(longBreakMinutes = vals[idx]) }
                        },
                    )
                    SuperDropdown(
                        items = listOf("每 2 个番茄", "每 3 个番茄", "每 4 个番茄", "每 6 个番茄"),
                        selectedIndex = listOf(2, 3, 4, 6).indexOf(settings.longBreakInterval).coerceAtLeast(2),
                        title = "长休间隔",
                        onSelectedIndexChange = { idx ->
                            val vals = listOf(2, 3, 4, 6)
                            scope.launch { prefs.updatePomodoroCycle(longBreakInterval = vals[idx]) }
                        },
                    )
                    SuperSwitch(
                        checked = settings.autoStartNextFocus,
                        onCheckedChange = { scope.launch { prefs.updatePomodoroCycle(autoStartNextFocus = it) } },
                        title = "休息结束后自动开始下一轮",
                    )
                    SuperDropdown(
                        items = listOf("最多 1 次", "最多 3 次", "最多 5 次"),
                        selectedIndex = listOf(1, 3, 5).indexOf(settings.maxPauseCount).coerceAtLeast(1),
                        title = "单次专注暂停上限",
                        onSelectedIndexChange = { idx ->
                            val vals = listOf(1, 3, 5)
                            scope.launch { prefs.updatePauseLimits(vals[idx], settings.maxPauseMinutes) }
                        },
                    )
                }
            }

            item { SmallTitle("应用锁") }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SuperArrow(
                        title = "白名单方案管理",
                        summary = "配置专注期间允许使用的应用",
                        onClick = { onOpenWhitelist(settings.activeProfileId) },
                    )
                    SuperSwitch(
                        checked = settings.stopwatchGuardEnabled,
                        onCheckedChange = { scope.launch { prefs.updateStopwatchGuard(it) } },
                        title = "正计时也启用应用锁",
                        summary = "开启后正计时期间同样会拦截非白名单应用",
                    )
                    SuperSwitch(
                        checked = settings.defaultStrictMode,
                        onCheckedChange = { scope.launch { prefs.updateDefaultStrict(it) } },
                        title = "默认开启严格模式",
                        summary = "倒计时不可暂停或放弃，屏蔽系统设置",
                    )
                    SuperDropdown(
                        items = listOf("每日 1 次", "每日 3 次", "每日 5 次"),
                        selectedIndex = listOf(1, 3, 5).indexOf(settings.maxEmergencyExitsPerDay).coerceAtLeast(1),
                        title = "紧急退出次数上限",
                        onSelectedIndexChange = { idx ->
                            val vals = listOf(1, 3, 5)
                            scope.launch { prefs.updateMaxEmergencyExits(vals[idx]) }
                        },
                    )
                }
            }

            item { SmallTitle("提醒") }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SuperSwitch(
                        checked = settings.vibrationEnabled,
                        onCheckedChange = { scope.launch { prefs.updateReminders(vibration = it) } },
                        title = "触感振动提醒",
                        summary = if (BuildConfig.IS_UNIVERSAL_EDITION) "适配 Android 线性马达与多级触感反馈" else "适配小米 14 X 轴线性马达",
                    )
                    SuperSwitch(
                        checked = settings.soundEnabled,
                        onCheckedChange = { scope.launch { prefs.updateReminders(sound = it) } },
                        title = "提示音",
                    )
                    SuperSwitch(
                        checked = settings.oneMinuteWarning,
                        onCheckedChange = { scope.launch { prefs.updateReminders(oneMinuteWarning = it) } },
                        title = "剩余 1 分钟轻振提示",
                    )
                    SuperSwitch(
                        checked = settings.autoDndEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                val nm = context.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                                if (!nm.isNotificationPolicyAccessGranted) {
                                    HyperOsIntents.openDndPolicySettings(context)
                                }
                            }
                            scope.launch { prefs.updateReminders(autoDnd = enabled) }
                        },
                        title = "专注时自动开启勿扰",
                        summary = "结束后自动恢复原有状态",
                    )
                    SuperSwitch(
                        checked = settings.dailySummaryNotify,
                        onCheckedChange = {
                            scope.launch {
                                prefs.updateReminders(dailySummary = it)
                                alarmScheduler.scheduleDailySummary(it)
                            }
                        },
                        title = "每晚 22:00 今日总结通知",
                    )
                }
            }

            item { SmallTitle("外观") }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SuperDropdown(
                        items = listOf("跟随系统", "浅色", "深色（纯黑 OLED）"),
                        selectedIndex = settings.themeMode.ordinal,
                        title = "主题模式",
                        onSelectedIndexChange = { idx ->
                            scope.launch { prefs.updateAppearance(themeMode = ThemeMode.entries[idx]) }
                        },
                    )
                    SuperDropdown(
                        items = RefreshRateMode.entries.map { it.displayName },
                        selectedIndex = settings.refreshRateMode.ordinal,
                        title = "屏幕刷新率适配",
                        summary = refreshSummary,
                        onSelectedIndexChange = { idx ->
                            scope.launch { prefs.updateAppearance(refreshRateMode = RefreshRateMode.entries[idx]) }
                        },
                    )
                    SuperSwitch(
                        checked = settings.dynamicBackground,
                        onCheckedChange = { scope.launch { prefs.updateAppearance(dynamicBg = it) } },
                        title = "专注页动态渐变背景",
                    )
                    SuperSwitch(
                        checked = settings.keepScreenOn,
                        onCheckedChange = { scope.launch { prefs.updateAppearance(keepScreenOn = it) } },
                        title = "专注页保持屏幕常亮",
                    )
                    SuperSwitch(
                        checked = settings.digitFlipAnimation,
                        onCheckedChange = { scope.launch { prefs.updateAppearance(digitFlip = it) } },
                        title = "计时数字翻动动效",
                    )
                }
            }

            item { SmallTitle("权限与后台") }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SuperArrow(
                        title = "权限检查与保活向导",
                        summary = "无障碍、使用情况访问、自启动、省电策略",
                        onClick = onOpenPermissions,
                    )
                }
            }

            item { SmallTitle("数据") }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SuperArrow(
                        title = "导出 JSON 完整备份",
                        onClick = { exportJsonLauncher.launch("tomato_focus_backup.json") },
                    )
                    SuperArrow(
                        title = "导入 JSON 备份",
                        summary = "将覆盖当前本地记录并自动重建统计",
                        onClick = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                    )
                    SuperArrow(
                        title = "导出 CSV 表格",
                        onClick = { exportCsvLauncher.launch("tomato_focus_sessions.csv") },
                    )
                    SuperArrow(
                        title = "重建统计汇总",
                        summary = "从原始会话记录全量重算日/周/月/年统计",
                        onClick = {
                            scope.launch {
                                statsAggregator.rebuildAllStats()
                                Toast.makeText(context, "统计已重建完成", Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                    SuperArrow(
                        title = "清空全部记录",
                        onClick = { showClearDialog = true },
                    )
                }
            }

            item { SmallTitle("关于") }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SuperArrow(
                        title = "知时 v${BuildConfig.VERSION_NAME} · ${BuildConfig.EDITION_NAME}",
                        summary = "知止有定，惜取寸时 · ${RomDetector.deviceDisplaySummary}",
                        onClick = { showAboutDialog = true },
                    )
                }
            }
        }
    }

    SuperDialog(
        show = showClearDialog,
        title = "确定清空全部记录？",
        summary = "会话、应用使用分段与拦截记录将被永久删除（保留科目与白名单方案）。",
        onDismissRequest = { showClearDialog = false },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton("取消", { showClearDialog = false }, modifier = Modifier.weight(1f))
            Button(
                onClick = {
                    showClearDialog = false
                    scope.launch {
                        backupManager.clearAllRecords()
                        Toast.makeText(context, "已清空全部记录", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(color = TomatoTheme.colors.danger, contentColor = Color.White),
            ) { Text("清空", color = Color.White) }
        }
    }

    SuperDialog(
        show = showAboutDialog,
        title = "关于知时 · 知止有定，惜取寸时",
        summary = "1. 本应用完全离线运行，不申请联网权限，不上传任何数据。\n2. 无障碍服务仅读取前台应用包名用于专注守护与记录学习时长，不读取屏幕文字。\n3. 诚实告知：侧载应用无法做到 100% 防作弊（重启进入安全模式或 ADB 卸载均可绕过），严格模式旨在提高分心成本。",
        onDismissRequest = { showAboutDialog = false },
    ) {
        Button(
            onClick = { showAboutDialog = false },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColorsPrimary(),
        ) { Text("知道了", color = Color.White) }
    }
}
