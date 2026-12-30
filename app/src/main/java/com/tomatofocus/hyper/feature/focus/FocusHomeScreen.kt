package com.tomatofocus.hyper.feature.focus

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.tomatofocus.hyper.core.data.db.TagEntity
import com.tomatofocus.hyper.core.designsystem.component.FocusRingTimer
import com.tomatofocus.hyper.core.designsystem.haptic.HapticsHelper
import com.tomatofocus.hyper.core.designsystem.theme.TomatoTagPalette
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
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperBottomSheet
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.miuixCapsuleShape
import top.yukonga.miuix.kmp.theme.miuixShape
import top.yukonga.miuix.kmp.utils.overScrollVertical

import kotlin.math.roundToInt

private val PRESET_MINUTES = listOf(15, 25, 45, 60, 90)
private val SLIDER_KEY_POINTS = listOf(15f, 25f, 45f, 60f, 90f)

@Composable
fun FocusHomeScreen(
    viewModel: FocusViewModel,
    bottomContentPadding: PaddingValues,
    onOpenWhitelistEditor: (Long) -> Unit,
    onOpenPermissions: () -> Unit,
    onTimerGestureActive: (Boolean) -> Unit = {},
) {
    val view = LocalView.current
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val tags by viewModel.tags.collectAsState()
    val profiles by viewModel.profiles.collectAsState()
    val activeApps by viewModel.activeProfileApps.collectAsState()
    val allProfileApps by viewModel.allProfileApps.collectAsState()
    val todayStat by viewModel.todayStat.collectAsState()
    val modeIndex by viewModel.selectedModeIndex.collectAsState()
    val strictToggle by viewModel.strictModeToggle.collectAsState()
    val focusState by viewModel.focusState.collectAsState()
    val showA11yDialog by viewModel.showA11yPermissionDialog.collectAsState()

    var showCustomPicker by remember { mutableStateOf(false) }
    var showTagSheet by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var notifRequested by rememberSaveable { mutableStateOf(false) }
    var batteryPrompted by rememberSaveable { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    // Automatically request notification permission once on Android 13+ when entering Home
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !notifRequested) {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                notifRequested = true
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    var pickedHours by remember(showCustomPicker) { mutableIntStateOf(settings.lastCountdownMinutes / 60) }
    var pickedMins by remember(showCustomPicker) { mutableIntStateOf(settings.lastCountdownMinutes % 60) }
    var newTagName by remember(showTagSheet) { mutableStateOf("") }
    var newColorIndex by remember(showTagSheet) { mutableIntStateOf(0) }

    var sliderMinutes by remember { mutableIntStateOf(settings.lastCountdownMinutes.coerceIn(1, 180)) }
    var isSliding by remember { mutableStateOf(false) }
    LaunchedEffect(settings.lastCountdownMinutes) {
        if (!isSliding) {
            sliderMinutes = settings.lastCountdownMinutes.coerceIn(1, 180)
        }
    }

    val activeTag = tags.firstOrNull { it.id == settings.activeTagId }
    val activeProfile = profiles.firstOrNull { it.id == settings.activeProfileId } ?: profiles.firstOrNull()
    val accentColor = activeTag?.let { Color(it.colorArgb) } ?: MiuixTheme.colorScheme.primary
    val scrollBehavior = MiuixScrollBehavior()

    val todayMs = todayStat?.focusMs ?: 0L
    val goalMs = settings.dailyGoalMinutes * 60_000L
    val goalProgress = if (goalMs > 0) (todayMs.toFloat() / goalMs.toFloat()).coerceIn(0f, 1f) else 0f

    Scaffold(
        containerColor = TomatoTheme.colors.pageBackground,
        topBar = {
            TopAppBar(
                title = "专注",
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
                top = innerPadding.calculateTopPadding() + 4.dp,
                bottom = bottomContentPadding.calculateBottomPadding() + 16.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Segmented capsule switcher: 倒计时 | 正计时
            item {
                TabRow(
                    tabs = listOf("倒计时", "正计时"),
                    selectedTabIndex = modeIndex,
                    onTabSelected = { idx ->
                        HapticsHelper.toggle(view, idx == 0)
                        viewModel.setModeIndex(idx)
                    },
                    modifier = Modifier.width(216.dp),
                    height = 36.dp,
                    cornerRadius = 18.dp,
                    colors = TabRowDefaults.tabRowColors(
                        backgroundColor = TomatoTheme.colors.subtleSurface,
                        selectedBackgroundColor = TomatoTheme.colors.cardSurface,
                        contentColor = TomatoTheme.colors.textSecondary,
                        selectedContentColor = TomatoTheme.colors.textPrimary,
                    ),
                )
            }

            // Hero Timer Ring (with stepless circular dial drag in countdown mode)
            item {
                val timeDisplay = if (modeIndex == 0) {
                    val h = sliderMinutes / 60
                    val m = sliderMinutes % 60
                    if (h > 0) "%d:%02d:00".format(h, m) else "%02d:00".format(m)
                } else {
                    "00:00"
                }
                val subtitle = if (modeIndex == 0) {
                    "第 ${focusState.pomodoroIndex} / ${settings.longBreakInterval} 个番茄 · 拖动调时"
                } else {
                    if (settings.stopwatchGuardEnabled) "正计时 · 已开启应用锁" else "自由正计时学习"
                }
                val screenH = LocalConfiguration.current.screenHeightDp
                val adaptiveRingSize = when {
                    screenH < 780 -> 184.dp
                    screenH < 860 -> 200.dp
                    else -> 212.dp
                }
                FocusRingTimer(
                    progress = if (modeIndex == 0) (sliderMinutes.coerceAtMost(120) / 120f).coerceIn(0.02f, 1f) else 0.18f,
                    timeText = timeDisplay,
                    subtitle = subtitle,
                    ringSize = adaptiveRingSize,
                    strokeWidth = 13.dp,
                    digitSizeSp = if (screenH < 780) 44 else 50,
                    accentColor = accentColor,
                    animateDigits = false,
                    currentMinutes = sliderMinutes.coerceIn(1, 120),
                    maxDialMinutes = 120,
                    onDialMinutesChange = if (modeIndex == 0) {
                        { newMin ->
                            if (newMin != sliderMinutes) {
                                sliderMinutes = newMin
                                HapticsHelper.tickWheel(view)
                            }
                        }
                    } else null,
                    onDialGestureActive = if (modeIndex == 0) {
                        { active ->
                            isSliding = active
                            onTimerGestureActive(active)
                        }
                    } else null,
                    onDialMinutesFinished = if (modeIndex == 0) {
                        { viewModel.selectPresetMinutes(sliderMinutes) }
                    } else null,
                    modifier = Modifier.clickable {
                        if (modeIndex == 0) showCustomPicker = true
                    },
                )
            }

            // Stepless HyperOS Slider + Preset chips (countdown only)
            if (modeIndex == 0) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Slider(
                            value = sliderMinutes.coerceIn(1, 120).toFloat(),
                            onValueChange = { raw ->
                                if (!isSliding) {
                                    isSliding = true
                                    onTimerGestureActive(true)
                                }
                                val m = raw.roundToInt().coerceIn(1, 120)
                                if (m != sliderMinutes) {
                                    sliderMinutes = m
                                    HapticsHelper.tickWheel(view)
                                }
                            },
                            onValueChangeFinished = {
                                isSliding = false
                                onTimerGestureActive(false)
                                viewModel.selectPresetMinutes(sliderMinutes)
                            },
                            valueRange = 1f..120f,
                            steps = 0,
                            showKeyPoints = true,
                            keyPoints = SLIDER_KEY_POINTS,
                            magnetThreshold = 0.015f,
                            colors = SliderDefaults.sliderColors(
                                foregroundColor = accentColor,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 2.dp),
                        ) {
                            items(PRESET_MINUTES) { min ->
                                val selected = sliderMinutes == min
                                PresetChip(
                                    label = "$min",
                                    selected = selected,
                                    accentColor = accentColor,
                                    onClick = {
                                        HapticsHelper.tickWheel(view)
                                        sliderMinutes = min
                                        viewModel.selectPresetMinutes(min)
                                    },
                                )
                            }
                            item {
                                val isCustom = sliderMinutes !in PRESET_MINUTES
                                PresetChip(
                                    label = if (isCustom) "${sliderMinutes}m" else "自定义",
                                    selected = isCustom,
                                    accentColor = accentColor,
                                    onClick = { showCustomPicker = true },
                                )
                            }
                        }
                    }
                }
            }

            // Grouped HyperOS Settings Card
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SuperArrow(
                        title = "科目",
                        endActions = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (activeTag != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(miuixCapsuleShape())
                                            .background(Color(activeTag.colorArgb)),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(
                                    text = activeTag?.name ?: "未分类",
                                    fontSize = 14.sp,
                                    color = TomatoTheme.colors.textSecondary,
                                )
                            }
                        },
                        onClick = { showTagSheet = true },
                    )
                    SuperArrow(
                        title = "允许的应用",
                        endActions = {
                            Text(
                                text = "${activeProfile?.name ?: "默认方案"} · ${activeApps.size}个",
                                fontSize = 14.sp,
                                color = TomatoTheme.colors.textSecondary,
                            )
                        },
                        onClick = { showProfileSheet = true },
                    )
                    if (modeIndex == 0) {
                        SuperSwitch(
                            checked = strictToggle,
                            onCheckedChange = {
                                HapticsHelper.toggle(view, it)
                                viewModel.setStrictToggle(it)
                            },
                            title = "严格模式",
                            summary = "期间不可暂停或提前放弃，屏蔽系统设置",
                            startAction = {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = if (strictToggle) accentColor else TomatoTheme.colors.textSecondary,
                                    modifier = Modifier
                                        .padding(end = 10.dp)
                                        .size(18.dp),
                                )
                            },
                        )
                    }
                }
            }

            // Daily Goal Progress Card
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "今日进度",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = TomatoTheme.colors.textPrimary,
                            )
                            Text(
                                text = "${TimeFormatter.formatDurationCompact(todayMs)} / ${TimeFormatter.formatDurationCompact(goalMs)}",
                                style = TomatoText.tabularNumber(13, FontWeight.Medium, TomatoTheme.colors.textSecondary),
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(miuixCapsuleShape())
                                .background(TomatoTheme.colors.ringTrack),
                        ) {
                            if (goalProgress > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(goalProgress)
                                        .height(8.dp)
                                        .clip(miuixCapsuleShape())
                                        .background(if (goalProgress >= 1f) TomatoTheme.colors.success else accentColor),
                                )
                            }
                        }
                    }
                }
            }

            // Primary Start Button
            item {
                Button(
                    onClick = {
                        HapticsHelper.confirmStart(view)
                        viewModel.selectPresetMinutes(sliderMinutes)
                        viewModel.startFocus(
                            onBatteryHintNeeded = {
                                if (!batteryPrompted) {
                                    batteryPrompted = true
                                    HyperOsIntents.openIgnoreBatteryOptimization(context)
                                }
                            },
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    cornerRadius = 16.dp,
                    colors = ButtonDefaults.buttonColors(
                        color = accentColor,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(
                        text = if (modeIndex == 0) "开始专注" else "开始正计时",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }

    // On-demand Accessibility Guard Dialog
    SuperDialog(
        show = showA11yDialog,
        title = "开启专注守护权限",
        summary = "专注期间锁住其他分心应用需要开启系统「无障碍服务」。（侧载应用若开关置灰，请先点“解除受限设置”在应用信息右上角 ⋮ 开启）",
        onDismissRequest = { viewModel.dismissA11yPermissionDialog() },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    viewModel.setPendingStartAfterA11y(true)
                    viewModel.dismissA11yPermissionDialog()
                    HyperOsIntents.openAccessibilitySettings(context)
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                cornerRadius = 14.dp,
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text("立即去开启", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(
                    text = "解除受限设置",
                    onClick = {
                        HyperOsIntents.openAppDetails(context)
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "仅计时，不锁应用",
                    onClick = {
                        viewModel.startFocusTimerOnly()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    // Custom Duration Wheel BottomSheet
    SuperBottomSheet(
        show = showCustomPicker,
        title = "自定义专注时长",
        onDismissRequest = { showCustomPicker = false },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NumberPicker(
                    value = pickedHours,
                    onValueChange = {
                        pickedHours = it
                        HapticsHelper.tickWheel(view)
                    },
                    range = 0..3,
                    label = { "${it} 时" },
                    modifier = Modifier.width(120.dp),
                )
                Spacer(modifier = Modifier.width(16.dp))
                NumberPicker(
                    value = pickedMins,
                    onValueChange = {
                        pickedMins = it
                        HapticsHelper.tickWheel(view)
                    },
                    range = 0..59,
                    label = { "${it} 分" },
                    modifier = Modifier.width(120.dp),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            val total = (pickedHours * 60 + pickedMins).coerceIn(1, 180)
            Button(
                onClick = {
                    viewModel.selectPresetMinutes(total)
                    showCustomPicker = false
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                cornerRadius = 14.dp,
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(
                    text = "设为 $total 分钟",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }

    // Subject Tag BottomSheet (Select + Create + Delete)
    SuperBottomSheet(
        show = showTagSheet,
        title = "选择科目",
        onDismissRequest = { showTagSheet = false },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(miuixShape(12.dp))
                    .clickable {
                        viewModel.selectTag(null)
                        showTagSheet = false
                    }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("不设置科目", fontSize = 15.sp, modifier = Modifier.weight(1f), color = TomatoTheme.colors.textPrimary)
                if (settings.activeTagId == null) {
                    Icon(Icons.Rounded.Check, null, tint = MiuixTheme.colorScheme.primary)
                }
            }
            tags.forEach { tag ->
                TagPickRow(
                    tag = tag,
                    selected = tag.id == settings.activeTagId,
                    onSelect = {
                        viewModel.selectTag(tag.id)
                        showTagSheet = false
                    },
                    onDelete = { viewModel.deleteTag(tag) },
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text("新增科目", fontSize = 13.sp, color = TomatoTheme.colors.textSecondary)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextField(
                    value = newTagName,
                    onValueChange = { if (it.length <= 10) newTagName = it },
                    label = "科目名称",
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        if (newTagName.isNotBlank()) {
                            val argb = TomatoTagPalette[newColorIndex % TomatoTagPalette.size].toArgbInt()
                            viewModel.addTag(newTagName, argb)
                            newTagName = ""
                        }
                    },
                    cornerRadius = 12.dp,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "添加", tint = Color.White)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TomatoTagPalette.forEachIndexed { idx, color ->
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(miuixCapsuleShape())
                            .background(color)
                            .then(
                                if (newColorIndex == idx) {
                                    Modifier.border(2.5.dp, TomatoTheme.colors.textPrimary, miuixCapsuleShape())
                                } else Modifier
                            )
                            .clickable { newColorIndex = idx },
                    )
                }
            }
        }
    }

    // Whitelist Profile Picker BottomSheet
    SuperBottomSheet(
        show = showProfileSheet,
        title = "白名单方案",
        onDismissRequest = { showProfileSheet = false },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            profiles.forEach { profile ->
                val count = allProfileApps.count { it.profileId == profile.id }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(miuixShape(12.dp))
                        .background(
                            if (profile.id == settings.activeProfileId) TomatoTheme.colors.subtleSurface
                            else Color.Transparent
                        )
                        .clickable {
                            viewModel.selectProfile(profile.id)
                            showProfileSheet = false
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(profile.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = TomatoTheme.colors.textPrimary)
                        Text("已允许 $count 个应用", fontSize = 12.sp, color = TomatoTheme.colors.textSecondary)
                    }
                    TextButton(
                        text = "编辑",
                        onClick = {
                            showProfileSheet = false
                            onOpenWhitelistEditor(profile.id)
                        },
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = {
                    showProfileSheet = false
                    onOpenWhitelistEditor(activeProfile?.id ?: 1L)
                },
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 14.dp,
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text("管理允许的应用", color = Color.White, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun PresetChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        if (selected) accentColor else TomatoTheme.colors.cardSurface,
        label = "chipBg",
    )
    val fg by animateColorAsState(
        if (selected) Color.White else TomatoTheme.colors.textPrimary,
        label = "chipFg",
    )
    Box(
        modifier = Modifier
            .clip(miuixCapsuleShape())
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = TomatoText.tabularNumber(14, FontWeight.Medium, fg),
        )
    }
}

@Composable
private fun TagPickRow(
    tag: TagEntity,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(miuixShape(12.dp))
            .background(if (selected) TomatoTheme.colors.subtleSurface else Color.Transparent)
            .clickable(onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(miuixCapsuleShape())
                .background(Color(tag.colorArgb)),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(tag.name, fontSize = 15.sp, modifier = Modifier.weight(1f), color = TomatoTheme.colors.textPrimary)
        if (selected) {
            Icon(Icons.Rounded.Check, null, tint = MiuixTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
            Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = "删除科目",
                tint = TomatoTheme.colors.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

fun Color.toArgbInt(): Int {
    val a = (alpha * 255f).toInt()
    val r = (red * 255f).toInt()
    val g = (green * 255f).toInt()
    val b = (blue * 255f).toInt()
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}
