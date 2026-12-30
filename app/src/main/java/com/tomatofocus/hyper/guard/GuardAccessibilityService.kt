package com.tomatofocus.hyper.guard

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.tomatofocus.hyper.app.MainActivity
import com.tomatofocus.hyper.core.data.db.BlockEventEntity
import com.tomatofocus.hyper.core.data.db.UsageDao
import com.tomatofocus.hyper.core.data.prefs.RefreshRateMode
import com.tomatofocus.hyper.core.data.prefs.UserPreferencesRepository
import com.tomatofocus.hyper.core.designsystem.haptic.HapticsHelper
import com.tomatofocus.hyper.core.util.AppCatalogRepository
import com.tomatofocus.hyper.engine.FocusEngine
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * AccessibilityService providing:
 * 1) <300ms app-lock interception across fullscreen, freeform small windows, split-screen, and PiP.
 * 2) Real-time foreground app usage tracking (package names ONLY — never reads UI text nodes).
 */
@AndroidEntryPoint
class GuardAccessibilityService : AccessibilityService() {

    @Inject lateinit var focusEngine: FocusEngine
    @Inject lateinit var whitelistResolver: WhitelistResolver
    @Inject lateinit var usageTracker: UsageTracker
    @Inject lateinit var usageDao: UsageDao
    @Inject lateinit var appCatalog: AppCatalogRepository
    @Inject lateinit var prefs: UserPreferencesRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var overlayController: OverlayController

    private var lastBlockedPkg: String? = null
    private var lastBlockedAtMs: Long = 0L
    private var cachedWhitelist: Set<String> = emptySet()
    private var cachedProfileId: Long? = null
    private val recentActivityClassByPkg = ConcurrentHashMap<String, String>()
    private var pendingSystemBlockJob: Job? = null
    @Volatile private var cachedRefreshRateMode: RefreshRateMode = RefreshRateMode.AUTO

    private data class VisibleAppWindow(
        val packageName: String,
        val isFocusedOrActive: Boolean,
        val widthPx: Int,
        val heightPx: Int,
    )

    private fun isUiWidgetClass(cls: String): Boolean {
        return cls.startsWith("android.widget.") ||
            cls.startsWith("android.view.") ||
            cls.startsWith("androidx.") ||
            cls.startsWith("miuix.")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        _isOnline.value = true
        overlayController = OverlayController(
            serviceContext = this,
            appCatalog = appCatalog,
            focusEngine = focusEngine,
            onReturnToFocus = ::returnToFocusScreen,
            onLaunchAllowedApp = ::launchAllowedApp,
        )
        serviceScope.launch {
            prefs.settings.collect { s ->
                cachedRefreshRateMode = s.refreshRateMode
            }
        }
        serviceScope.launch {
            focusEngine.state.collect { state ->
                if (state.isActive && state.profileId != cachedProfileId) {
                    cachedProfileId = state.profileId
                    cachedWhitelist = whitelistResolver.loadProfileApps(state.profileId)
                    usageTracker.updateAllowedSet(cachedWhitelist)
                }
                if (!state.isGuardActive && overlayController.isShowing) {
                    overlayController.dismiss()
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            return
        }

        val state = focusEngine.state.value
        if (!state.isActive) {
            if (::overlayController.isInitialized && overlayController.isShowing) {
                overlayController.dismiss()
            }
            return
        }

        val eventPkg = event.packageName?.toString().orEmpty()
        val eventCls = event.className?.toString()
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            eventPkg.isNotBlank() &&
            !eventCls.isNullOrBlank() &&
            !isUiWidgetClass(eventCls)
        ) {
            recentActivityClassByPkg[eventPkg] = eventCls
        }

        // Never inspect screen when locked or during an active call
        val keyguard = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        if (keyguard.isKeyguardLocked) {
            pendingSystemBlockJob?.cancel()
            pendingSystemBlockJob = null
            if (::overlayController.isInitialized && overlayController.isShowing) {
                overlayController.dismiss()
            }
            return
        }

        // Ignore our own overlay window events while showing
        if (::overlayController.isInitialized && overlayController.isShowing && eventPkg == packageName) {
            return
        }

        val inCall = runCatching {
            (getSystemService(TELECOM_SERVICE) as TelecomManager).isInCall
        }.getOrDefault(false)

        // Collect meaningful visible application windows (catches fullscreen, split-screen, freeform, PiP)
        val visibleAppWindows = collectVisibleAppWindows()
        val visibleAppPackages = visibleAppWindows.map { it.packageName }
        val focusedPkg = resolveFocusedAppPackage() ?: eventPkg.takeIf { it.isNotBlank() }

        // Track usage for the primary focused window (package name only; never reads node content)
        if (!focusedPkg.isNullOrBlank() && state.isFocusSession) {
            usageTracker.onForegroundChanged(focusedPkg)
        }

        if (!state.isGuardActive || inCall) {
            pendingSystemBlockJob?.cancel()
            pendingSystemBlockJob = null
            if (::overlayController.isInitialized && overlayController.isShowing) {
                overlayController.dismiss()
            }
            return
        }

        // Refresh whitelist synchronously if profile changed
        if (state.profileId != cachedProfileId) {
            serviceScope.launch {
                cachedProfileId = state.profileId
                cachedWhitelist = whitelistResolver.loadProfileApps(state.profileId)
                usageTracker.updateAllowedSet(cachedWhitelist)
            }
        }

        // Check every meaningful visible application window for disallowed packages
        val candidatePackages = if (visibleAppPackages.isNotEmpty()) {
            visibleAppPackages
        } else if (eventPkg.isNotBlank()) {
            listOf(eventPkg)
        } else {
            emptyList()
        }

        val disallowedPkg = candidatePackages.firstOrNull { pkg ->
            val clsForPkg = if (pkg == eventPkg && !eventCls.isNullOrBlank()) eventCls else recentActivityClassByPkg[pkg]
            !whitelistResolver.isAllowed(
                packageName = pkg,
                className = clsForPkg,
                userWhitelist = cachedWhitelist,
                strict = state.strict,
            )
        }

        if (disallowedPkg != null) {
            if (whitelistResolver.isSystemManagementPackage(disallowedPkg)) {
                // Debounce Strict Mode system management blocks to ignore 1-frame HyperOS security flashes
                if (pendingSystemBlockJob?.isActive != true) {
                    val expectedSessionId = state.sessionId
                    pendingSystemBlockJob = serviceScope.launch {
                        delay(260L)
                        val latestState = focusEngine.state.value
                        if (!latestState.isGuardActive || latestState.sessionId != expectedSessionId) return@launch
                        val latestFocused = resolveFocusedAppPackage()
                        val latestCls = latestFocused?.let { recentActivityClassByPkg[it] }
                        if (latestFocused == disallowedPkg &&
                            !whitelistResolver.isAllowed(latestFocused, latestCls, cachedWhitelist, latestState.strict)
                        ) {
                            recordAndShowBlock(disallowedPkg, expectedSessionId)
                        }
                    }
                }
            } else {
                pendingSystemBlockJob?.cancel()
                pendingSystemBlockJob = null
                recordAndShowBlock(disallowedPkg, state.sessionId)
            }
        } else {
            pendingSystemBlockJob?.cancel()
            pendingSystemBlockJob = null
            // Dismiss if focused package is explicitly allowed & either non-transient or explicitly safe
            if (::overlayController.isInitialized && overlayController.isShowing &&
                !focusedPkg.isNullOrBlank() &&
                (!whitelistResolver.isTransientPackage(focusedPkg) ||
                    focusedPkg in cachedWhitelist ||
                    focusedPkg == packageName ||
                    whitelistResolver.isHomeLauncherPackage(focusedPkg))
            ) {
                overlayController.dismiss()
            }
        }
    }

    private fun recordAndShowBlock(disallowedPkg: String, sessionId: Long?) {
        val nowRealtime = SystemClock.elapsedRealtime()
        val shouldRecord = disallowedPkg != lastBlockedPkg || (nowRealtime - lastBlockedAtMs) > 500L
        if (shouldRecord) {
            lastBlockedPkg = disallowedPkg
            lastBlockedAtMs = nowRealtime
            if (sessionId != null) {
                val label = appCatalog.getAppLabel(disallowedPkg)
                serviceScope.launch {
                    usageDao.insertBlockEvent(
                        BlockEventEntity(
                            sessionId = sessionId,
                            packageName = disallowedPkg,
                            labelSnapshot = label,
                            at = System.currentTimeMillis(),
                        )
                    )
                }
            }
            serviceScope.launch {
                if (prefs.currentSettings().vibrationEnabled) {
                    HapticsHelper.rejectBlock(this@GuardAccessibilityService)
                }
            }
        }
        if (::overlayController.isInitialized) {
            overlayController.show(disallowedPkg, cachedWhitelist.toList(), cachedRefreshRateMode)
        }
    }

    private fun collectVisibleAppWindows(): List<VisibleAppWindow> {
        val result = mutableListOf<VisibleAppWindow>()
        val windowList = runCatching { windows }.getOrNull() ?: return result
        val rect = Rect()
        for (w in windowList) {
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            w.getBoundsInScreen(rect)
            val widthPx = rect.width()
            val heightPx = rect.height()
            // Ignore tiny edge handles / floating quick-note tabs / 1x1 security probes
            if (widthPx < 180 || heightPx < 180) continue
            val root = runCatching { w.root }.getOrNull() ?: continue
            val pkg = root.packageName?.toString()
            @Suppress("DEPRECATION")
            root.recycle()
            if (pkg.isNullOrBlank()) continue
            val isFocusedOrActive = w.isFocused || w.isActive
            // Ignore unfocused transient overlays or background system management windows
            if ((whitelistResolver.isTransientPackage(pkg) || whitelistResolver.isSystemManagementPackage(pkg)) &&
                !isFocusedOrActive
            ) {
                continue
            }
            if (result.none { it.packageName == pkg }) {
                result += VisibleAppWindow(pkg, isFocusedOrActive, widthPx, heightPx)
            }
        }
        return result
    }

    private fun resolveFocusedAppPackage(): String? {
        val windowList = runCatching { windows }.getOrNull() ?: return null
        val focused = windowList.firstOrNull {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && (it.isFocused || it.isActive)
        } ?: windowList.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val root = runCatching { focused?.root }.getOrNull() ?: return null
        val pkg = root.packageName?.toString()
        @Suppress("DEPRECATION")
        root.recycle()
        return pkg
    }

    private fun returnToFocusScreen() {
        performGlobalAction(GLOBAL_ACTION_HOME)
        mainHandler.postDelayed({
            runCatching {
                val intent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                startActivity(intent)
            }
            if (::overlayController.isInitialized) {
                overlayController.dismiss()
            }
        }, 150L)
    }

    private fun launchAllowedApp(pkg: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { startActivity(launchIntent) }
        }
        mainHandler.postDelayed({
            if (::overlayController.isInitialized) {
                overlayController.dismiss()
            }
        }, 120L)
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onUnbind(intent: Intent?): Boolean {
        _isOnline.value = false
        pendingSystemBlockJob?.cancel()
        pendingSystemBlockJob = null
        if (::overlayController.isInitialized) overlayController.dismiss()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        _isOnline.value = false
        pendingSystemBlockJob?.cancel()
        pendingSystemBlockJob = null
        if (::overlayController.isInitialized) overlayController.dismiss()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private val _isOnline = MutableStateFlow(false)
        val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()
    }
}
