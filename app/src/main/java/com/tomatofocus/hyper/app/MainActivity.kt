package com.tomatofocus.hyper.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tomatofocus.hyper.core.data.prefs.UserPreferencesRepository
import com.tomatofocus.hyper.core.data.prefs.UserSettings
import com.tomatofocus.hyper.core.data.repo.BackupManager
import com.tomatofocus.hyper.core.designsystem.haptic.HapticsHelper
import com.tomatofocus.hyper.core.designsystem.refresh.DisplayRefreshController
import com.tomatofocus.hyper.core.designsystem.theme.TomatoFocusTheme
import com.tomatofocus.hyper.core.designsystem.theme.TomatoTheme
import com.tomatofocus.hyper.engine.AlarmScheduler
import com.tomatofocus.hyper.engine.FocusPhase
import com.tomatofocus.hyper.feature.focus.FocusHomeScreen
import com.tomatofocus.hyper.feature.focus.FocusRunningScreen
import com.tomatofocus.hyper.feature.focus.FocusSummaryScreen
import com.tomatofocus.hyper.feature.focus.FocusViewModel
import com.tomatofocus.hyper.feature.onboarding.PermissionCenterScreen
import com.tomatofocus.hyper.feature.settings.SettingsScreen
import com.tomatofocus.hyper.feature.stats.AppFocusDetailScreen
import com.tomatofocus.hyper.feature.stats.SessionDetailScreen
import com.tomatofocus.hyper.feature.stats.StatsScreen
import com.tomatofocus.hyper.feature.stats.StatsViewModel
import com.tomatofocus.hyper.feature.whitelist.WhitelistEditorScreen
import com.tomatofocus.hyper.feature.whitelist.WhitelistViewModel
import com.tomatofocus.hyper.stats.StatsAggregator
import dagger.hilt.android.AndroidEntryPoint
import dev.chrisbanes.haze.HazeDefaults
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.miuixCapsuleShape
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var prefs: UserPreferencesRepository
    @Inject lateinit var backupManager: BackupManager
    @Inject lateinit var statsAggregator: StatsAggregator
    @Inject lateinit var alarmScheduler: AlarmScheduler

    private var pendingShortcutAction by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingShortcutAction = intent?.action

        setContent {
            val settings by prefs.settings.collectAsState(initial = UserSettings())
            LaunchedEffect(settings.refreshRateMode) {
                DisplayRefreshController.applyToActivity(this@MainActivity, settings.refreshRateMode)
            }
            TomatoFocusTheme(themeMode = settings.themeMode) {
                TomatoRootApp(
                    prefs = prefs,
                    backupManager = backupManager,
                    statsAggregator = statsAggregator,
                    alarmScheduler = alarmScheduler,
                    shortcutAction = pendingShortcutAction,
                    onShortcutConsumed = { pendingShortcutAction = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingShortcutAction = intent.action
    }
}

private object Routes {
    const val MAIN = "main"
    const val WHITELIST = "whitelist/{profileId}"
    const val PERMISSIONS = "permissions/{onboarding}"
    const val SESSION_DETAIL = "session/{sessionId}"
    const val APP_DETAIL = "app/{pkg}/{label}"

    fun whitelist(profileId: Long) = "whitelist/$profileId"
    fun permissions(onboarding: Boolean) = "permissions/$onboarding"
    fun sessionDetail(sessionId: Long) = "session/$sessionId"
    fun appDetail(pkg: String, label: String): String {
        val encPkg = URLEncoder.encode(pkg, "UTF-8")
        val encLabel = URLEncoder.encode(label, "UTF-8")
        return "app/$encPkg/$encLabel"
    }
}

@Composable
private fun TomatoRootApp(
    prefs: UserPreferencesRepository,
    backupManager: BackupManager,
    statsAggregator: StatsAggregator,
    alarmScheduler: AlarmScheduler,
    shortcutAction: String?,
    onShortcutConsumed: () -> Unit,
) {
    val focusVm: FocusViewModel = hiltViewModel()
    val focusState by focusVm.focusState.collectAsState()
    val navController = rememberNavController()
    val lifecycleOwner = LocalLifecycleOwner.current

    var selectedTab by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                focusVm.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(shortcutAction) {
        when (shortcutAction) {
            "com.tomatofocus.hyper.ACTION_START_25" -> {
                focusVm.startQuick25()
                onShortcutConsumed()
            }
            "com.tomatofocus.hyper.ACTION_START_STOPWATCH" -> {
                focusVm.startQuickStopwatch()
                onShortcutConsumed()
            }
            "com.tomatofocus.hyper.ACTION_OPEN_STATS" -> {
                selectedTab = 1
                onShortcutConsumed()
            }
        }
    }

    // Active focus or summary screen takes over full screen smoothly
    val overlayPhase = when (focusState.phase) {
        FocusPhase.RUNNING, FocusPhase.PAUSED -> FocusPhase.RUNNING
        FocusPhase.SUMMARY -> FocusPhase.SUMMARY
        FocusPhase.IDLE -> FocusPhase.IDLE
    }

    // Outermost root Scaffold guarantees LocalRootDialogStates & MiuixPopupHost are always mounted
    // for SuperDialog / SuperBottomSheet / SuperDropdown on EVERY screen (including FocusRunningScreen).
    Scaffold(
        containerColor = TomatoTheme.colors.pageBackground,
    ) {
        Crossfade(
            targetState = overlayPhase,
            animationSpec = tween(220),
            label = "rootPhase",
        ) { phase ->
            when (phase) {
                FocusPhase.RUNNING -> FocusRunningScreen(viewModel = focusVm)
                FocusPhase.SUMMARY -> FocusSummaryScreen(viewModel = focusVm)
                else -> {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.MAIN,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        composable(Routes.MAIN) {
                            MainTabsScaffold(
                                selectedTab = selectedTab,
                                onSelectTab = { selectedTab = it },
                                focusVm = focusVm,
                                prefs = prefs,
                                backupManager = backupManager,
                                statsAggregator = statsAggregator,
                                alarmScheduler = alarmScheduler,
                                onOpenWhitelist = { pid -> navController.navigate(Routes.whitelist(pid)) },
                                onOpenPermissions = { navController.navigate(Routes.permissions(false)) },
                                onOpenSessionDetail = { sid -> navController.navigate(Routes.sessionDetail(sid)) },
                                onOpenAppDetail = { pkg, label -> navController.navigate(Routes.appDetail(pkg, label)) },
                            )
                        }
                        composable(
                            route = Routes.WHITELIST,
                            arguments = listOf(navArgument("profileId") { type = NavType.LongType }),
                        ) { backStack ->
                            val pid = backStack.arguments?.getLong("profileId") ?: 1L
                            val wlVm: WhitelistViewModel = hiltViewModel()
                            WhitelistEditorScreen(
                                profileId = pid,
                                viewModel = wlVm,
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable(
                            route = Routes.PERMISSIONS,
                            arguments = listOf(navArgument("onboarding") { type = NavType.BoolType }),
                        ) { backStack ->
                            val isOnboarding = backStack.arguments?.getBoolean("onboarding") ?: false
                            PermissionCenterScreen(
                                prefs = prefs,
                                isOnboarding = isOnboarding,
                                onDoneOrBack = { navController.popBackStack() },
                            )
                        }
                        composable(
                            route = Routes.SESSION_DETAIL,
                            arguments = listOf(navArgument("sessionId") { type = NavType.LongType }),
                        ) { backStack ->
                            val sid = backStack.arguments?.getLong("sessionId") ?: return@composable
                            val statsVm: StatsViewModel = hiltViewModel()
                            SessionDetailScreen(
                                sessionId = sid,
                                viewModel = statsVm,
                                onBack = { navController.popBackStack() },
                            )
                        }
                        composable(
                            route = Routes.APP_DETAIL,
                            arguments = listOf(
                                navArgument("pkg") { type = NavType.StringType },
                                navArgument("label") { type = NavType.StringType },
                            ),
                        ) { backStack ->
                            val pkg = URLDecoder.decode(backStack.arguments?.getString("pkg").orEmpty(), "UTF-8")
                            val label = URLDecoder.decode(backStack.arguments?.getString("label").orEmpty(), "UTF-8")
                            val statsVm: StatsViewModel = hiltViewModel()
                            AppFocusDetailScreen(
                                packageName = pkg,
                                appLabel = label,
                                viewModel = statsVm,
                                onOpenSessionDetail = { sid -> navController.navigate(Routes.sessionDetail(sid)) },
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MainTabsScaffold(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    focusVm: FocusViewModel,
    prefs: UserPreferencesRepository,
    backupManager: BackupManager,
    statsAggregator: StatsAggregator,
    alarmScheduler: AlarmScheduler,
    onOpenWhitelist: (Long) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenSessionDetail: (Long) -> Unit,
    onOpenAppDetail: (String, String) -> Unit,
) {
    val hazeState = rememberHazeState()
    val statsVm: StatsViewModel = hiltViewModel()
    val pagerState = rememberPagerState(initialPage = selectedTab.coerceIn(0, 2), pageCount = { 3 })
    val scope = rememberCoroutineScope()
    var isTimerGestureActive by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState.settledPage) {
        if (selectedTab != pagerState.settledPage) {
            onSelectTab(pagerState.settledPage)
        }
    }
    LaunchedEffect(selectedTab) {
        if (pagerState.currentPage != selectedTab && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(
                page = selectedTab.coerceIn(0, 2),
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
            )
        }
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomPadding = PaddingValues(bottom = 92.dp + navBarBottom)

    Box(modifier = Modifier.fillMaxSize().background(TomatoTheme.colors.pageBackground)) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            userScrollEnabled = !isTimerGestureActive,
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(hazeState),
        ) { page ->
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Box(modifier = Modifier.fillMaxSize().widthIn(max = 560.dp)) {
                    when (page) {
                        0 -> FocusHomeScreen(
                            viewModel = focusVm,
                            bottomContentPadding = bottomPadding,
                            onOpenWhitelistEditor = onOpenWhitelist,
                            onOpenPermissions = onOpenPermissions,
                            onTimerGestureActive = { isTimerGestureActive = it },
                        )
                        1 -> StatsScreen(
                            viewModel = statsVm,
                            bottomContentPadding = bottomPadding,
                            onOpenSessionDetail = onOpenSessionDetail,
                            onOpenAppDetail = onOpenAppDetail,
                        )
                        else -> SettingsScreen(
                            prefs = prefs,
                            backupManager = backupManager,
                            statsAggregator = statsAggregator,
                            alarmScheduler = alarmScheduler,
                            bottomContentPadding = bottomPadding,
                            onOpenPermissions = onOpenPermissions,
                            onOpenWhitelist = onOpenWhitelist,
                        )
                    }
                }
            }
        }

        HyperFloatingDock(
            pagerState = pagerState,
            hazeState = hazeState,
            onTabSelected = { target ->
                scope.launch {
                    pagerState.animateScrollToPage(
                        page = target,
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 440f),
                    )
                }
            },
            onScrubFraction = { fraction ->
                val targetPage = fraction.roundToInt().coerceIn(0, 2)
                val offset = (fraction - targetPage).coerceIn(-0.5f, 0.5f)
                scope.launch {
                    pagerState.scrollToPage(targetPage, offset)
                }
            },
            onScrubFinished = { target ->
                scope.launch {
                    pagerState.animateScrollToPage(
                        page = target,
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 440f),
                    )
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        )
    }
}

private data class DockItemSpec(
    val label: String,
    val icon: ImageVector,
)

private val DockItems = listOf(
    DockItemSpec("专注", Icons.Rounded.Timer),
    DockItemSpec("统计", Icons.Rounded.BarChart),
    DockItemSpec("我的", Icons.Rounded.Person),
)

@Composable
private fun HyperFloatingDock(
    pagerState: androidx.compose.foundation.pager.PagerState,
    hazeState: HazeState,
    onTabSelected: (Int) -> Unit,
    onScrubFraction: (Float) -> Unit,
    onScrubFinished: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val isDark = TomatoTheme.colors.isDark
    val primary = MiuixTheme.colorScheme.primary
    val inactiveColor = TomatoTheme.colors.textSecondary

    val dockWidth = minOf(276.dp, (LocalConfiguration.current.screenWidthDp - 32).coerceAtLeast(220).dp)
    val dockHeight = 60.dp
    val innerPadding = 6.dp
    val slotWidth = (dockWidth - innerPadding * 2) / 3
    val slotWidthPx = with(density) { slotWidth.toPx() }

    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    var lastTickTab by remember { mutableIntStateOf(pagerState.currentPage) }

    val pagerPosition = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 2f)
    val displayPosition = scrubFraction ?: pagerPosition
    val pillScale by animateFloatAsState(
        targetValue = if (scrubFraction != null) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "dockPillScale",
    )

    val glassStyle = HazeDefaults.style(
        backgroundColor = TomatoTheme.colors.pageBackground,
        tint = HazeDefaults.tint(TomatoTheme.colors.glassTint),
        blurRadius = 26.dp,
    )
    val borderColor = if (isDark) Color(0x26FFFFFF) else Color(0x14000000)
    val pillBg = primary.copy(alpha = if (isDark) 0.24f else 0.14f)
    val pillBorder = primary.copy(alpha = if (isDark) 0.30f else 0.16f)

    Box(
        modifier = modifier
            .width(dockWidth)
            .height(dockHeight)
            .shadow(
                elevation = 10.dp,
                shape = miuixCapsuleShape(),
                ambientColor = Color.Black.copy(alpha = if (isDark) 0.45f else 0.14f),
                spotColor = Color.Black.copy(alpha = if (isDark) 0.50f else 0.18f),
            )
            .clip(miuixCapsuleShape())
            .hazeEffect(state = hazeState, style = glassStyle)
            .border(0.75.dp, borderColor, miuixCapsuleShape())
            .padding(innerPadding),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(slotWidthPx) {
                    detectTapGestures { offset ->
                        val target = (offset.x / slotWidthPx).toInt().coerceIn(0, 2)
                        HapticsHelper.toggle(view, target != pagerState.currentPage)
                        onTabSelected(target)
                    }
                }
                .pointerInput(slotWidthPx) {
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            val frac = ((startOffset.x - slotWidthPx / 2f) / slotWidthPx).coerceIn(0f, 2f)
                            scrubFraction = frac
                            lastTickTab = frac.roundToInt().coerceIn(0, 2)
                            onScrubFraction(frac)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val frac = ((change.position.x - slotWidthPx / 2f) / slotWidthPx).coerceIn(0f, 2f)
                            scrubFraction = frac
                            val hoveredTab = frac.roundToInt().coerceIn(0, 2)
                            if (hoveredTab != lastTickTab) {
                                lastTickTab = hoveredTab
                                HapticsHelper.tickWheel(view)
                            }
                            onScrubFraction(frac)
                        },
                        onDragEnd = {
                            val finalTarget = (scrubFraction ?: pagerPosition).roundToInt().coerceIn(0, 2)
                            scrubFraction = null
                            onScrubFinished(finalTarget)
                        },
                        onDragCancel = {
                            val finalTarget = (scrubFraction ?: pagerPosition).roundToInt().coerceIn(0, 2)
                            scrubFraction = null
                            onScrubFinished(finalTarget)
                        },
                    )
                },
        ) {
            // Sliding liquid highlight capsule
            Box(
                modifier = Modifier
                    .offset { IntOffset((displayPosition * slotWidthPx).roundToInt(), 0) }
                    .graphicsLayer {
                        scaleX = pillScale
                        scaleY = pillScale
                    }
                    .width(slotWidth)
                    .height(dockHeight - innerPadding * 2)
                    .clip(miuixCapsuleShape())
                    .background(pillBg)
                    .border(0.5.dp, pillBorder, miuixCapsuleShape()),
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DockItems.forEachIndexed { idx, item ->
                    val weight = (1f - abs(displayPosition - idx)).coerceIn(0f, 1f)
                    val tint = lerp(inactiveColor, primary, weight)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(dockHeight - innerPadding * 2),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier.size(21.dp),
                        )
                        Text(
                            text = item.label,
                            color = tint,
                            fontSize = 10.sp,
                            fontWeight = if (weight > 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}
