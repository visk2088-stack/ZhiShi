package com.tomatofocus.hyper.feature.onboarding

import android.Manifest
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tomatofocus.hyper.core.data.prefs.UserPreferencesRepository
import com.tomatofocus.hyper.core.data.prefs.UserSettings
import com.tomatofocus.hyper.core.designsystem.theme.TomatoTheme
import com.tomatofocus.hyper.core.hyperos.HyperOsIntents
import com.tomatofocus.hyper.core.hyperos.PermissionChecker
import com.tomatofocus.hyper.core.hyperos.RomDetector
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.miuixCapsuleShape
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
fun PermissionCenterScreen(
    prefs: UserPreferencesRepository,
    isOnboarding: Boolean,
    onDoneOrBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val settings by prefs.settings.collectAsState(initial = UserSettings())
    var status by remember { mutableStateOf(PermissionChecker.check(context, settings)) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        status = PermissionChecker.check(context, settings)
    }

    DisposableEffect(lifecycleOwner, settings) {
        status = PermissionChecker.check(context, settings)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = PermissionChecker.check(context, settings)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        containerColor = TomatoTheme.colors.pageBackground,
        topBar = {
            SmallTopAppBar(
                title = if (isOnboarding) "欢迎使用知时" else "权限与后台保活",
                color = TomatoTheme.colors.pageBackground,
                navigationIcon = {
                    if (!isOnboarding) {
                        IconButton(onClick = onDoneOrBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .overScrollVertical(),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 6.dp,
                bottom = 36.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "隐私承诺：完全离线 · 零内容读取",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TomatoTheme.colors.textPrimary,
                        )
                        Text(
                            text = "本应用无联网权限。无障碍服务仅读取前台应用包名用于拦截分心与记录时长，绝不读取任何屏幕文字或个人内容。",
                            fontSize = 13.sp,
                            color = TomatoTheme.colors.textSecondary,
                        )
                    }
                }
            }

            item { SmallTitle("必需权限（倒计时应用锁需要）") }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        PermissionRow(
                            title = "通知权限",
                            summary = "显示常驻计时通知与专注结束提醒",
                            granted = status.notificationsGranted,
                            actionLabel = "去开启",
                            onAction = {
                                if (android.os.Build.VERSION.SDK_INT >= 33) {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    HyperOsIntents.openNotificationSettings(context)
                                }
                            },
                        )
                        PermissionRow(
                            title = "使用情况访问",
                            summary = "校准专注期间各应用真实使用时长",
                            granted = status.usageStatsGranted,
                            actionLabel = "去授权",
                            onAction = { HyperOsIntents.openUsageAccessSettings(context) },
                        )
                        PermissionRow(
                            title = "允许受限设置（侧载必需）",
                            summary = "应用详情 → 右上角 ⋮ → 允许受限设置，完成后才可开启无障碍",
                            granted = settings.restrictedSettingsConfirmed || status.accessibilityEnabled,
                            actionLabel = "打开详情",
                            onAction = { HyperOsIntents.openAppDetails(context) },
                        )
                        PermissionRow(
                            title = "无障碍服务（应用锁核心）",
                            summary = if (status.accessibilityEnabled && !status.accessibilityOnline) {
                                "已勾选但服务未连接，请关闭后重新开启"
                            } else {
                                "找到「知时 · 专注守护」并开启"
                            },
                            granted = status.accessibilityEnabled,
                            actionLabel = "去开启",
                            onAction = { HyperOsIntents.openAccessibilitySettings(context) },
                        )
                        PermissionRow(
                            title = "精确闹钟",
                            summary = "保证息屏状态下倒计时准点振动提醒",
                            granted = status.exactAlarmGranted,
                            actionLabel = "去授权",
                            onAction = { HyperOsIntents.openExactAlarmSettings(context) },
                        )
                    }
                }
            }

            item { SmallTitle("推荐设置（${RomDetector.oemDisplayName} 后台保活）") }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        PermissionRow(
                            title = "忽略电池优化",
                            summary = "减少系统休眠对后台计时的影响",
                            granted = status.ignoringBatteryOpt,
                            actionLabel = "去允许",
                            onAction = { HyperOsIntents.openIgnoreBatteryOptimization(context) },
                        )
                        if (RomDetector.supportsAutoStartSetting) {
                            PermissionRow(
                                title = "自启动权限",
                                summary = "允许重启后自动恢复正在进行的计时",
                                granted = settings.autoStartConfirmed,
                                actionLabel = "去开启",
                                onAction = { HyperOsIntents.openAutoStartSettings(context) },
                            )
                            SuperSwitch(
                                checked = settings.autoStartConfirmed,
                                onCheckedChange = { scope.launch { prefs.setAutoStartConfirmed(it) } },
                                title = "我已开启自启动",
                            )
                        }
                        PermissionRow(
                            title = "省电策略 → 无限制",
                            summary = RomDetector.batteryGuideSummary,
                            granted = settings.batteryUnrestrictedConfirmed,
                            actionLabel = "去设置",
                            onAction = { HyperOsIntents.openHyperBatterySettings(context) },
                        )
                        SuperSwitch(
                            checked = settings.batteryUnrestrictedConfirmed,
                            onCheckedChange = { scope.launch { prefs.setBatteryUnrestrictedConfirmed(it) } },
                            title = "我已设为无限制",
                        )
                        if (RomDetector.supportsBgPopupSetting) {
                            PermissionRow(
                                title = "后台弹出界面 / 锁屏显示",
                                summary = "拦截非白名单应用后拉起专注页面",
                                granted = status.bgPopupGranted == true && status.lockscreenDisplayGranted == true,
                                actionLabel = "去开启",
                                onAction = { HyperOsIntents.openPermissionsEditor(context) },
                            )
                        }
                        PermissionRow(
                            title = "勿扰策略访问（可选）",
                            summary = "专注期间自动开启勿扰，结束恢复",
                            granted = status.dndPolicyGranted,
                            actionLabel = "去授权",
                            onAction = { HyperOsIntents.openDndPolicySettings(context) },
                        )
                        SuperSwitch(
                            checked = settings.recentsLockedConfirmed,
                            onCheckedChange = { scope.launch { prefs.setRecentsLockedConfirmed(it) } },
                            title = "已在最近任务中下拉加锁",
                            summary = "防止一键清理时划掉本应用",
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = {
                        scope.launch {
                            if (isOnboarding) prefs.setOnboardingDone(true)
                            onDoneOrBack()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    cornerRadius = 16.dp,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        text = if (status.allRequiredGranted) "完成并进入专注" else "先进入应用（稍后设置）",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    summary: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (granted) TomatoTheme.colors.success else TomatoTheme.colors.warning,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = TomatoTheme.colors.textPrimary)
            Text(summary, fontSize = 12.sp, color = TomatoTheme.colors.textSecondary)
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (granted) {
            Box(
                modifier = Modifier
                    .clip(miuixCapsuleShape())
                    .background(TomatoTheme.colors.success.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text("已开启", fontSize = 12.sp, color = TomatoTheme.colors.success, fontWeight = FontWeight.Medium)
            }
        } else {
            TextButton(
                text = actionLabel,
                onClick = onAction,
                minWidth = 68.dp,
                minHeight = 34.dp,
                cornerRadius = 17.dp,
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}
