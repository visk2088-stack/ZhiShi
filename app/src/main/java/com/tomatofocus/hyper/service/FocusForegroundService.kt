package com.tomatofocus.hyper.service

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Process
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.tomatofocus.hyper.core.data.db.TagDao
import com.tomatofocus.hyper.core.data.prefs.UserPreferencesRepository
import com.tomatofocus.hyper.core.designsystem.haptic.HapticsHelper
import com.tomatofocus.hyper.core.hyperos.FocusNotificationCompat
import com.tomatofocus.hyper.engine.FocusEngine
import com.tomatofocus.hyper.engine.FocusEngineEvent
import com.tomatofocus.hyper.engine.FocusPhase
import com.tomatofocus.hyper.guard.GuardAccessibilityService
import com.tomatofocus.hyper.guard.UsageTracker
import com.tomatofocus.hyper.guard.WhitelistResolver
import com.tomatofocus.hyper.widget.WidgetUpdater
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class FocusForegroundService : LifecycleService() {

    @Inject lateinit var focusEngine: FocusEngine
    @Inject lateinit var tagDao: TagDao
    @Inject lateinit var prefs: UserPreferencesRepository
    @Inject lateinit var whitelistResolver: WhitelistResolver
    @Inject lateinit var usageTracker: UsageTracker

    private var watchdogJob: Job? = null
    private var screenReceiverRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> usageTracker.onScreenOff()
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> usageTracker.onScreenOn()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        FocusNotificationCompat.ensureChannels(this)
        registerScreenReceiver()
        observeStateAndEvents()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_PAUSE -> lifecycleScope.launch { focusEngine.pause() }
            ACTION_RESUME -> lifecycleScope.launch { focusEngine.resume() }
            ACTION_STOP -> lifecycleScope.launch {
                if (focusEngine.state.value.mode == com.tomatofocus.hyper.core.data.db.SessionMode.STOPWATCH) {
                    focusEngine.finishStopwatch(saveIfShort = false)
                } else {
                    focusEngine.abandon()
                }
            }
            ACTION_STOP_SERVICE -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        val state = focusEngine.state.value
        val notification = FocusNotificationCompat.buildOngoing(this, state, null)
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    FocusNotificationCompat.ID_ONGOING,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(FocusNotificationCompat.ID_ONGOING, notification)
            }
        }
        lifecycleScope.launch { updateNotification() }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Do NOT stop the timer when swiped away from recents!
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        watchdogJob?.cancel()
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            screenReceiverRegistered = false
        }
        super.onDestroy()
    }

    private fun registerScreenReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        screenReceiverRegistered = true
    }

    private fun observeStateAndEvents() {
        lifecycleScope.launch {
            focusEngine.state.collect { state ->
                if (state.isActive) {
                    updateNotification()
                    if (state.isGuardActive) {
                        startWatchdog()
                    } else {
                        watchdogJob?.cancel()
                    }
                } else {
                    watchdogJob?.cancel()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }

        lifecycleScope.launch {
            focusEngine.events.collect { ev ->
                val settings = prefs.currentSettings()
                when (ev) {
                    is FocusEngineEvent.SessionCompleted -> {
                        if (settings.vibrationEnabled) HapticsHelper.completeFocus(this@FocusForegroundService)
                        FocusNotificationCompat.postCompletionAlert(
                            this@FocusForegroundService,
                            ev.mode,
                            ev.effectiveMs,
                            settings.soundEnabled,
                        )
                        WidgetUpdater.requestUpdate(this@FocusForegroundService)
                    }
                    FocusEngineEvent.OneMinuteWarning -> {
                        if (settings.vibrationEnabled) HapticsHelper.oneMinuteTick(this@FocusForegroundService)
                    }
                    FocusEngineEvent.ThreeHourReminder -> {
                        FocusNotificationCompat.postThreeHourReminder(this@FocusForegroundService)
                    }
                    is FocusEngineEvent.GuardDegraded -> {
                        FocusNotificationCompat.postGuardDegradedWarning(this@FocusForegroundService)
                    }
                    FocusEngineEvent.WidgetRefreshRequested -> {
                        WidgetUpdater.requestUpdate(this@FocusForegroundService)
                    }
                    else -> Unit
                }
            }
        }
    }

    private suspend fun updateNotification() {
        val state = focusEngine.state.value
        if (!state.isActive) return
        val tagName = state.tagId?.let { tagDao.getById(it)?.name }
        val notification = FocusNotificationCompat.buildOngoing(this, state, tagName)
        val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
        nm.notify(FocusNotificationCompat.ID_ONGOING, notification)
    }

    /**
     * 1-second watchdog using UsageStatsManager to detect if AccessibilityService went offline
     * while the user switched into a disallowed app.
     */
    private fun startWatchdog() {
        if (watchdogJob?.isActive == true) return
        watchdogJob = lifecycleScope.launch {
            while (isActive) {
                delay(1_200L)
                val state = focusEngine.state.value
                if (!state.isGuardActive) break
                if (GuardAccessibilityService.isOnline.value) continue
                // Accessibility service is offline during guarded focus!
                val appOps = getSystemService(APP_OPS_SERVICE) as AppOpsManager
                val allowed = appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    packageName,
                ) == AppOpsManager.MODE_ALLOWED
                if (!allowed) {
                    focusEngine.markGuardDegraded()
                    continue
                }
                val usm = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
                val now = System.currentTimeMillis()
                val events = usm.queryEvents(now - 2_500L, now)
                val ev = UsageEvents.Event()
                var lastResumedPkg: String? = null
                var lastResumedClass: String? = null
                while (events != null && events.hasNextEvent()) {
                    events.getNextEvent(ev)
                    if (ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                        lastResumedPkg = ev.packageName
                        lastResumedClass = ev.className
                    }
                }
                if (lastResumedPkg != null && !state.guardDegraded) {
                    val userAllowed = whitelistResolver.loadProfileApps(state.profileId)
                    if (!whitelistResolver.isAllowed(lastResumedPkg, lastResumedClass, userAllowed, state.strict)) {
                        focusEngine.markGuardDegraded()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_START = "com.tomatofocus.hyper.service.START"
        const val ACTION_PAUSE = "com.tomatofocus.hyper.service.PAUSE"
        const val ACTION_RESUME = "com.tomatofocus.hyper.service.RESUME"
        const val ACTION_STOP = "com.tomatofocus.hyper.service.STOP"
        const val ACTION_STOP_SERVICE = "com.tomatofocus.hyper.service.STOP_SERVICE"

        fun start(context: Context) {
            val intent = Intent(context, FocusForegroundService::class.java).apply {
                action = ACTION_START
            }
            runCatching { context.startForegroundService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FocusForegroundService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            runCatching { context.startService(intent) }
        }
    }
}
