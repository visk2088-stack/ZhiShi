package com.tomatofocus.hyper.feature.focus

import android.app.Activity
import android.content.Intent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tomatofocus.hyper.core.data.db.SessionMode
import com.tomatofocus.hyper.core.designsystem.component.FocusRingTimer
import com.tomatofocus.hyper.core.designsystem.haptic.HapticsHelper
import com.tomatofocus.hyper.core.designsystem.theme.TomatoText
import com.tomatofocus.hyper.core.designsystem.theme.TomatoTheme
import com.tomatofocus.hyper.core.util.TimeFormatter
import com.tomatofocus.hyper.engine.FocusPhase
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.extra.SuperDialog
import top.yukonga.miuix.kmp.theme.miuixCapsuleShape
import top.yukonga.miuix.kmp.theme.miuixShape
import kotlin.random.Random

@Composable
fun FocusRunningScreen(
    viewModel: FocusViewModel,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = context as? Activity
    val state by viewModel.focusState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val tags by viewModel.tags.collectAsState()
    val activeApps by viewModel.activeProfileApps.collectAsState()
    val scope = rememberCoroutineScope()

    val activeTag = tags.firstOrNull { it.id == state.tagId }
    val accent = when {
        state.isBreakSession -> TomatoTheme.colors.success
        activeTag != null -> Color(activeTag.colorArgb)
        else -> Color(0xFF3482FF)
    }

    // Back gesture returns home without aborting session
    BackHandler {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        runCatching { context.startActivity(home) }
    }

    // Keep screen on option & force light status/nav bar icons on dark immersive focus screen
    DisposableEffect(settings.keepScreenOn, activity) {
        if (settings.keepScreenOn) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        val prevLightStatus = controller?.isAppearanceLightStatusBars
        val prevLightNav = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            prevLightStatus?.let { controller.isAppearanceLightStatusBars = it }
            prevLightNav?.let { controller.isAppearanceLightNavigationBars = it }
        }
    }

    // High-accuracy UI ticker (only runs while this screen is visible)
    var displayMs by remember { mutableLongStateOf(0L) }
    var progress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(state.phase, state.sessionId) {
        while (true) {
            val s = viewModel.focusState.value
            if (s.plannedMs != null) {
                displayMs = s.currentRemainingMs()
                progress = 1f - s.currentProgress()
            } else {
                displayMs = s.currentEffectiveMs()
                progress = ((displayMs % 60_000L) / 60_000f)
            }
            delay(250L)
        }
    }

    var showAbandonDialog by remember { mutableStateOf(false) }
    var showShortStopwatchDialog by remember { mutableStateOf(false) }
    var showEmergencyDialog by remember { mutableStateOf(false) }
    var emergencyCode by remember { mutableStateOf("") }
    var emergencyInput by remember { mutableStateOf("") }
    var holdProgress by remember { mutableFloatStateOf(0f) }

    val bgBrush = if (settings.dynamicBackground) {
        val transition = rememberInfiniteTransition(label = "focusBg")
        val shift by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse),
            label = "shift",
        )
        Brush.verticalGradient(
            listOf(
                accent.copy(alpha = 0.28f + 0.10f * shift),
                Color(0xFF0A0F1A),
                Color(0xFF04060A),
            )
        )
    } else {
        Brush.verticalGradient(listOf(Color(0xFF070B12), Color(0xFF000000)))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04060A))
            .background(bgBrush)
            .systemBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top session meta pill
            Row(
                modifier = Modifier
                    .clip(miuixCapsuleShape())
                    .background(Color(0x1FFFFFFF))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (activeTag != null && !state.isBreakSession) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(miuixCapsuleShape())
                            .background(Color(activeTag.colorArgb)),
                    )
                }
                val label = buildString {
                    when (state.mode) {
                        SessionMode.COUNTDOWN -> append(activeTag?.name ?: "知时专注")
                        SessionMode.STOPWATCH -> append(activeTag?.name?.let { "$it · 正计时" } ?: "正计时学习")
                        SessionMode.BREAK_SHORT -> append("短休")
                        SessionMode.BREAK_LONG -> append("长休")
                    }
                    if (state.strict) append(" · 严格模式")
                    if (state.phase == FocusPhase.PAUSED) append(" · 已暂停")
                }
                Text(text = label, color = Color(0xE6FFFFFF), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }

            Spacer(modifier = Modifier.weight(1f))

            val timeText = if (state.plannedMs != null) {
                TimeFormatter.formatCountdown(displayMs)
            } else {
                TimeFormatter.formatStopwatch(displayMs)
            }
            val subText = when {
                state.phase == FocusPhase.PAUSED -> "暂停中 (${state.pauseCount}/${settings.maxPauseCount})"
                state.mode == SessionMode.COUNTDOWN -> "专注中 · 第 ${state.pomodoroIndex}/${state.pomodoroTargetCount} 个"
                state.mode == SessionMode.STOPWATCH -> "正在记录学习时长"
                else -> "休息一下，放松眼睛"
            }

            val screenH = LocalConfiguration.current.screenHeightDp
            val adaptiveRingSize = when {
                screenH < 760 -> 232.dp
                screenH < 840 -> 260.dp
                else -> 282.dp
            }
            FocusRingTimer(
                progress = progress,
                timeText = timeText,
                subtitle = subText,
                ringSize = adaptiveRingSize,
                strokeWidth = 14.dp,
                digitSizeSp = if (screenH < 760) 56 else 66,
                accentColor = accent,
                accentSecondary = accent.copy(alpha = 0.45f),
                trackColor = Color(0x22FFFFFF),
                digitColor = Color.White,
                subtitleColor = Color(0xAAFFFFFF),
                animateDigits = settings.digitFlipAnimation,
            )

            Spacer(modifier = Modifier.weight(1f))

            // Whitelist Quick Launch Floating Glass Dock
            if (activeApps.isNotEmpty() && !state.isBreakSession) {
                Text(
                    text = "允许的应用",
                    color = Color(0x88FFFFFF),
                    fontSize = 12.sp,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .clip(miuixShape(24.dp))
                        .background(Color(0x1EFFFFFF))
                        .border(0.75.dp, Color(0x2EFFFFFF), miuixShape(24.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items(activeApps.take(10), key = { it }) { pkg ->
                            val icon = remember(pkg) { viewModel.appCatalog.getAppIcon(pkg, 96) }
                            val label = remember(pkg) { viewModel.appCatalog.getAppLabel(pkg) }
                            Column(
                                modifier = Modifier
                                    .width(56.dp)
                                    .clip(miuixShape(12.dp))
                                    .clickable {
                                        context.packageManager.getLaunchIntentForPackage(pkg)?.let { intent ->
                                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            runCatching { context.startActivity(intent) }
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                if (icon != null) {
                                    Image(
                                        bitmap = icon,
                                        contentDescription = label,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(miuixShape(12.dp)),
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(miuixShape(12.dp))
                                            .background(Color(0x28FFFFFF)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(label.take(1), color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(label, color = Color(0xAAFFFFFF), fontSize = 10.sp, maxLines = 1)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }

            // Control buttons (hidden in Strict Mode)
            if (!state.strict) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val canPause = state.mode == SessionMode.STOPWATCH ||
                        state.phase == FocusPhase.PAUSED ||
                        state.pauseCount < settings.maxPauseCount

                    Button(
                        onClick = {
                            if (state.phase == FocusPhase.PAUSED) viewModel.resume() else viewModel.pause()
                        },
                        enabled = canPause,
                        cornerRadius = 28.dp,
                        colors = ButtonDefaults.buttonColors(
                            color = Color(0x26FFFFFF),
                            contentColor = Color.White,
                        ),
                        modifier = Modifier.height(54.dp),
                    ) {
                        Icon(
                            imageVector = if (state.phase == FocusPhase.PAUSED) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = null,
                            tint = Color.White,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (state.phase == FocusPhase.PAUSED) "继续" else "暂停",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    Button(
                        onClick = {
                            if (state.mode == SessionMode.STOPWATCH) {
                                if (state.currentEffectiveMs() < 60_000L) {
                                    showShortStopwatchDialog = true
                                } else {
                                    viewModel.finishStopwatch(saveIfShort = true)
                                }
                            } else {
                                showAbandonDialog = true
                            }
                        },
                        cornerRadius = 28.dp,
                        colors = ButtonDefaults.buttonColors(
                            color = if (state.mode == SessionMode.STOPWATCH) accent else Color(0x33F23C3C),
                            contentColor = Color.White,
                        ),
                        modifier = Modifier.height(54.dp),
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                state.mode == SessionMode.STOPWATCH -> "结束"
                                state.isBreakSession -> "跳过休息"
                                else -> "放弃"
                            },
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            } else {
                val remainingToday = viewModel.remainingEmergencyExitsToday()
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (holdProgress > 0f) {
                        Box(
                            modifier = Modifier
                                .width(140.dp)
                                .height(4.dp)
                                .clip(miuixCapsuleShape())
                                .background(Color(0x33FFFFFF)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(holdProgress)
                                    .height(4.dp)
                                    .clip(miuixCapsuleShape())
                                    .background(Color(0xFFFF5050)),
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Text(
                        text = if (remainingToday > 0) "长按 3 秒紧急退出（今日剩余 $remainingToday 次）" else "今日紧急退出次数已用完",
                        color = Color(0x66FFFFFF),
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clip(miuixCapsuleShape())
                            .pointerInput(remainingToday) {
                                if (remainingToday <= 0) return@pointerInput
                                detectTapGestures(
                                    onPress = {
                                        val job = scope.launch {
                                            val steps = 30
                                            for (i in 1..steps) {
                                                delay(100L)
                                                val p = i / steps.toFloat()
                                                holdProgress = p
                                                if (i % 4 == 0 && settings.vibrationEnabled) {
                                                    HapticsHelper.emergencyHoldTick(context, p)
                                                }
                                            }
                                            emergencyCode = (1000 + Random.nextInt(9000)).toString()
                                            emergencyInput = ""
                                            showEmergencyDialog = true
                                            holdProgress = 0f
                                        }
                                        tryAwaitRelease()
                                        job.cancel()
                                        holdProgress = 0f
                                    }
                                )
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }

    SuperDialog(
        show = showAbandonDialog,
        title = if (state.isBreakSession) "跳过本次休息？" else "确定提前放弃专注？",
        summary = if (state.isBreakSession) "将直接返回首页。" else "超过 1 分钟的专注会记为「未完成」，不足 1 分钟将不保存。",
        onDismissRequest = { showAbandonDialog = false },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(
                text = "继续坚持",
                onClick = { showAbandonDialog = false },
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    showAbandonDialog = false
                    viewModel.abandon()
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(color = TomatoTheme.colors.danger, contentColor = Color.White),
            ) {
                Text("确定放弃", color = Color.White)
            }
        }
    }

    SuperDialog(
        show = showShortStopwatchDialog,
        title = "时间不足 1 分钟",
        summary = "是否仍要保存这次正计时记录？",
        onDismissRequest = { showShortStopwatchDialog = false },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(
                text = "不保存",
                onClick = {
                    showShortStopwatchDialog = false
                    viewModel.finishStopwatch(saveIfShort = false)
                },
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    showShortStopwatchDialog = false
                    viewModel.finishStopwatch(saveIfShort = true)
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text("保存", color = Color.White)
            }
        }
    }

    SuperDialog(
        show = showEmergencyDialog,
        title = "确认紧急退出",
        summary = "请输入上方随机验证码「$emergencyCode」以退出严格模式：",
        onDismissRequest = { showEmergencyDialog = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = emergencyCode,
                style = TomatoText.tabularTimerStyle(28, FontWeight.Bold, TomatoTheme.colors.danger),
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            TextField(
                value = emergencyInput,
                onValueChange = { if (it.length <= 4) emergencyInput = it },
                label = "输入 4 位验证码",
                modifier = Modifier.fillMaxWidth(),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(
                    text = "取消",
                    onClick = { showEmergencyDialog = false },
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        if (emergencyInput == emergencyCode) {
                            showEmergencyDialog = false
                            viewModel.emergencyExit()
                        }
                    },
                    enabled = emergencyInput == emergencyCode,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(color = TomatoTheme.colors.danger, contentColor = Color.White),
                ) {
                    Text("退出", color = Color.White)
                }
            }
        }
    }
}
