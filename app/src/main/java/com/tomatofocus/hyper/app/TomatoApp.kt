package com.tomatofocus.hyper.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.tomatofocus.hyper.core.data.db.UsageDao
import com.tomatofocus.hyper.core.data.di.ApplicationScope
import com.tomatofocus.hyper.core.hyperos.FocusNotificationCompat
import com.tomatofocus.hyper.engine.FocusEngine
import com.tomatofocus.hyper.guard.UsageTracker
import com.tomatofocus.hyper.guard.WhitelistResolver
import com.tomatofocus.hyper.service.FocusForegroundService
import com.tomatofocus.hyper.stats.StatsAggregator
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class TomatoApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var focusEngine: FocusEngine
    @Inject lateinit var usageTracker: UsageTracker
    @Inject lateinit var whitelistResolver: WhitelistResolver
    @Inject lateinit var usageDao: UsageDao
    @Inject lateinit var statsAggregator: StatsAggregator
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        FocusNotificationCompat.ensureChannels(this)

        focusEngine.onUsageBoundary = { boundary ->
            when (boundary) {
                is FocusEngine.UsageBoundary.Start -> {
                    appScope.launch {
                        val allowed = whitelistResolver.loadProfileApps(boundary.profileId)
                        usageTracker.startSession(boundary.sessionId, allowed, initialPkg = null)
                    }
                }
                FocusEngine.UsageBoundary.Pause -> usageTracker.onPause()
                FocusEngine.UsageBoundary.Resume -> usageTracker.onResume(foregroundPkg = null)
                is FocusEngine.UsageBoundary.End -> usageTracker.endSession(boundary.endWallMs)
            }
        }

        appScope.launch(Dispatchers.IO) {
            val cleanupPkgs = (listOf(packageName) + whitelistResolver.securityFalsePositiveCleanupPackages).distinct()
            usageDao.deleteSegmentsByPackages(cleanupPkgs)
            val migPrefs = getSharedPreferences("tomato_migrations", MODE_PRIVATE)
            if (!migPrefs.getBoolean("cleaned_security_fp_v4", false)) {
                usageDao.deleteBlockEventsByPackages(whitelistResolver.securityFalsePositiveCleanupPackages.toList())
                migPrefs.edit().putBoolean("cleaned_security_fp_v4", true).apply()
            }
            statsAggregator.rebuildAllStats()
        }

        appScope.launch {
            focusEngine.events.collect { ev ->
                if (ev is com.tomatofocus.hyper.engine.FocusEngineEvent.ServiceCommand) {
                    if (ev.start) FocusForegroundService.start(this@TomatoApp)
                    else FocusForegroundService.stop(this@TomatoApp)
                }
            }
        }

        appScope.launch {
            focusEngine.recoverIfNeeded()
        }
    }
}
