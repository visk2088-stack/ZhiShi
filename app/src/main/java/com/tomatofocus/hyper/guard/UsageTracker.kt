package com.tomatofocus.hyper.guard

import android.content.Context
import com.tomatofocus.hyper.core.data.db.AppUsageSegmentEntity
import com.tomatofocus.hyper.core.data.db.UsageDao
import com.tomatofocus.hyper.core.data.db.UsageSource
import com.tomatofocus.hyper.core.data.di.ApplicationScope
import com.tomatofocus.hyper.core.util.AppCatalogRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UsageTracker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val usageDao: UsageDao,
    private val appCatalog: AppCatalogRepository,
    private val whitelistResolver: WhitelistResolver,
    @ApplicationScope private val appScope: CoroutineScope,
) {
    private val selfPackage: String = context.packageName
    private val lock = Any()
    private var activeSessionId: Long? = null
    private var isPaused: Boolean = false
    private var currentPkg: String? = null
    private var currentStartWallMs: Long = 0L
    private var allowedSet: Set<String> = emptySet()

    private fun shouldIgnore(pkg: String): Boolean {
        return pkg == selfPackage || whitelistResolver.isTransientPackage(pkg)
    }

    fun startSession(sessionId: Long, initialAllowed: Set<String>, initialPkg: String? = null, nowWallMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            activeSessionId = sessionId
            isPaused = false
            allowedSet = initialAllowed
            currentPkg = initialPkg?.takeUnless { shouldIgnore(it) }
            currentStartWallMs = nowWallMs
        }
    }

    fun updateAllowedSet(allowed: Set<String>) {
        synchronized(lock) {
            allowedSet = allowed
        }
    }

    fun onForegroundChanged(newPkg: String, nowWallMs: Long = System.currentTimeMillis()) {
        val toPersist: AppUsageSegmentEntity?
        synchronized(lock) {
            val sessionId = activeSessionId ?: return
            if (isPaused) return
            if (whitelistResolver.isTransientPackage(newPkg)) return
            if (newPkg == selfPackage) {
                toPersist = closeCurrentLocked(sessionId, nowWallMs)
                currentPkg = null
                currentStartWallMs = nowWallMs
            } else {
                if (newPkg == currentPkg) return
                toPersist = closeCurrentLocked(sessionId, nowWallMs)
                currentPkg = newPkg
                currentStartWallMs = nowWallMs
            }
        }
        persistAsync(toPersist)
    }

    fun onScreenOff(nowWallMs: Long = System.currentTimeMillis()) {
        val toPersist: AppUsageSegmentEntity?
        synchronized(lock) {
            val sessionId = activeSessionId ?: return
            if (isPaused) return
            if (currentPkg == AppUsageSegmentEntity.SCREEN_OFF_PACKAGE) return
            toPersist = closeCurrentLocked(sessionId, nowWallMs)
            currentPkg = AppUsageSegmentEntity.SCREEN_OFF_PACKAGE
            currentStartWallMs = nowWallMs
        }
        persistAsync(toPersist)
    }

    fun onScreenOn(foregroundPkg: String? = null, nowWallMs: Long = System.currentTimeMillis()) {
        val toPersist: AppUsageSegmentEntity?
        synchronized(lock) {
            val sessionId = activeSessionId ?: return
            if (isPaused) return
            toPersist = closeCurrentLocked(sessionId, nowWallMs)
            currentPkg = foregroundPkg?.takeUnless { shouldIgnore(it) }
            currentStartWallMs = nowWallMs
        }
        persistAsync(toPersist)
    }

    fun onPause(nowWallMs: Long = System.currentTimeMillis()) {
        val toPersist: AppUsageSegmentEntity?
        synchronized(lock) {
            val sessionId = activeSessionId ?: return
            toPersist = closeCurrentLocked(sessionId, nowWallMs)
            isPaused = true
            currentPkg = null
        }
        persistAsync(toPersist)
    }

    fun onResume(foregroundPkg: String? = null, nowWallMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            if (activeSessionId == null) return
            isPaused = false
            currentPkg = foregroundPkg?.takeUnless { shouldIgnore(it) }
            currentStartWallMs = nowWallMs
        }
    }

    fun endSession(nowWallMs: Long = System.currentTimeMillis()) {
        val toPersist: AppUsageSegmentEntity?
        synchronized(lock) {
            val sessionId = activeSessionId ?: return
            toPersist = closeCurrentLocked(sessionId, nowWallMs)
            activeSessionId = null
            currentPkg = null
            isPaused = false
        }
        persistAsync(toPersist)
    }

    private fun closeCurrentLocked(sessionId: Long, nowWallMs: Long): AppUsageSegmentEntity? {
        val pkg = currentPkg ?: return null
        if (pkg == selfPackage) return null
        val start = currentStartWallMs
        val duration = nowWallMs - start
        if (duration < 1_000L) return null
        val label = if (pkg == AppUsageSegmentEntity.SCREEN_OFF_PACKAGE) {
            AppUsageSegmentEntity.SCREEN_OFF_LABEL
        } else {
            appCatalog.getAppLabel(pkg)
        }
        return AppUsageSegmentEntity(
            sessionId = sessionId,
            packageName = pkg,
            labelSnapshot = label,
            startAt = start,
            endAt = nowWallMs,
            durationMs = duration,
            source = UsageSource.A11Y,
            allowed = pkg == AppUsageSegmentEntity.SCREEN_OFF_PACKAGE || pkg in allowedSet || whitelistResolver.isAlwaysAllowed(pkg),
        )
    }

    private fun persistAsync(segment: AppUsageSegmentEntity?) {
        segment ?: return
        appScope.launch(Dispatchers.IO) {
            usageDao.insertSegment(segment)
        }
    }
}
