package com.tomatofocus.hyper.guard

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.ComposeView
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.tomatofocus.hyper.core.data.prefs.RefreshRateMode
import com.tomatofocus.hyper.core.designsystem.refresh.DisplayRefreshController
import com.tomatofocus.hyper.core.designsystem.theme.TomatoFocusTheme
import com.tomatofocus.hyper.core.designsystem.theme.TomatoText
import com.tomatofocus.hyper.core.util.AppCatalogRepository
import com.tomatofocus.hyper.core.util.TimeFormatter
import com.tomatofocus.hyper.engine.FocusEngine
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.miuixShape

data class AllowedDockItem(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?,
)

class OverlayController(
    private val serviceContext: Context,
    private val appCatalog: AppCatalogRepository,
    private val focusEngine: FocusEngine,
    private val onReturnToFocus: () -> Unit,
    private val onLaunchAllowedApp: (String) -> Unit,
) {
    private val windowManager = serviceContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var overlayView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    @Volatile var isShowing: Boolean = false
        private set

    fun show(
        blockedPkg: String,
        allowedPackages: List<String>,
        refreshRateMode: RefreshRateMode = RefreshRateMode.AUTO,
    ) {
        mainHandler.post {
            val blockedLabel = appCatalog.getAppLabel(blockedPkg)
            val blockedIcon = appCatalog.getAppIcon(blockedPkg)
            val dockItems = allowedPackages.take(8).map { pkg ->
                AllowedDockItem(
                    packageName = pkg,
                    label = appCatalog.getAppLabel(pkg),
                    icon = appCatalog.getAppIcon(pkg, 96),
                )
            }
            if (isShowing) {
                overlayView?.let { v ->
                    if (Build.VERSION.SDK_INT >= 35) {
                        runCatching {
                            v.setRequestedFrameRate(
                                if (refreshRateMode == RefreshRateMode.AUTO) android.view.View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
                                else refreshRateMode.targetHz
                            )
                        }
                    }
                    v.setContent {
                        BlockOverlayContent(
                            blockedLabel = blockedLabel,
                            blockedIcon = blockedIcon,
                            dockItems = dockItems,
                            focusEngine = focusEngine,
                            onReturnClick = onReturnToFocus,
                            onLaunchAllowed = onLaunchAllowedApp,
                        )
                    }
                }
                return@post
            }

            val owner = OverlayLifecycleOwner().apply { onCreate() }
            val composeView = ComposeView(serviceContext).apply {
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                if (Build.VERSION.SDK_INT >= 35) {
                    runCatching {
                        setRequestedFrameRate(
                            if (refreshRateMode == RefreshRateMode.AUTO) android.view.View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
                            else refreshRateMode.targetHz
                        )
                    }
                }
                setContent {
                    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                        BlockOverlayContent(
                            blockedLabel = blockedLabel,
                            blockedIcon = blockedIcon,
                            dockItems = dockItems,
                            focusEngine = focusEngine,
                            onReturnClick = onReturnToFocus,
                            onLaunchAllowed = onLaunchAllowedApp,
                        )
                    }
                }
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.CENTER
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                DisplayRefreshController.applyToWindowParams(this, refreshRateMode)
            }

            runCatching {
                windowManager.addView(composeView, params)
                overlayView = composeView
                lifecycleOwner = owner
                isShowing = true
            }.onFailure {
                owner.onDestroy()
            }
        }
    }

    fun dismiss() {
        mainHandler.post {
            val view = overlayView ?: return@post
            runCatching { windowManager.removeViewImmediate(view) }
            lifecycleOwner?.onDestroy()
            overlayView = null
            lifecycleOwner = null
            isShowing = false
        }
    }
}

@Composable
private fun BlockOverlayContent(
    blockedLabel: String,
    blockedIcon: ImageBitmap?,
    dockItems: List<AllowedDockItem>,
    focusEngine: FocusEngine,
    onReturnClick: () -> Unit,
    onLaunchAllowed: (String) -> Unit,
) {
    var timeText by remember { mutableLongStateOf(0L) }
    var isCountdown by remember { mutableLongStateOf(1L) }

    LaunchedEffect(Unit) {
        while (true) {
            val s = focusEngine.state.value
            if (s.plannedMs != null) {
                isCountdown = 1L
                timeText = s.currentRemainingMs()
            } else {
                isCountdown = 0L
                timeText = s.currentEffectiveMs()
            }
            delay(1_000L)
        }
    }

    val formattedTime = if (isCountdown == 1L) {
        "还剩 ${TimeFormatter.formatCountdown(timeText)} · 坚持住"
    } else {
        "已专注 ${TimeFormatter.formatStopwatch(timeText)} · 保持节奏"
    }

    TomatoFocusTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xEB0E1624),
                            Color(0xF5121C2E),
                            Color(0xFA090D14),
                        )
                    )
                )
                .systemBarsPadding()
                .padding(horizontal = 24.dp, vertical = 32.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Spacer(modifier = Modifier.weight(1f))

                if (blockedIcon != null) {
                    Image(
                        bitmap = blockedIcon,
                        contentDescription = blockedLabel,
                        modifier = Modifier
                            .size(76.dp)
                            .clip(miuixShape(20.dp)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(miuixShape(20.dp))
                            .background(Color(0x33FFFFFF)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = blockedLabel.take(1),
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))
                Text(
                    text = "“$blockedLabel”不在本次专注允许的应用中",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = formattedTime,
                    style = TomatoText.tabularNumber(15, FontWeight.Medium, Color(0xB8FFFFFF)),
                )

                if (dockItems.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(36.dp))
                    Text(
                        text = "切换至允许的应用",
                        color = Color(0x88FFFFFF),
                        fontSize = 13.sp,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items(dockItems, key = { it.packageName }) { item ->
                            Column(
                                modifier = Modifier
                                    .width(64.dp)
                                    .clip(miuixShape(14.dp))
                                    .clickable { onLaunchAllowed(item.packageName) }
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                if (item.icon != null) {
                                    Image(
                                        bitmap = item.icon,
                                        contentDescription = item.label,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(miuixShape(12.dp)),
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(miuixShape(12.dp))
                                            .background(Color(0x33FFFFFF)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = item.label.take(1),
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = item.label,
                                    color = Color(0xCCFFFFFF),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                Button(
                    onClick = onReturnClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        text = "返回专注",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
