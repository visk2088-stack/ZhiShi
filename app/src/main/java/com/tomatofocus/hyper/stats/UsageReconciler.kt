package com.tomatofocus.hyper.stats

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tomatofocus.hyper.core.data.db.AppUsageSegmentEntity
import com.tomatofocus.hyper.core.data.db.SessionDao
import com.tomatofocus.hyper.core.data.db.UsageDao
import com.tomatofocus.hyper.core.data.db.UsageSource
import com.tomatofocus.hyper.core.util.AppCatalogRepository
import com.tomatofocus.hyper.core.util.MidnightSplitter
import com.tomatofocus.hyper.core.util.TimeInterval
import com.tomatofocus.hyper.guard.WhitelistResolver
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

data class RawUsageEvent(
    val packageName: String,
    val eventType: Int,
    val timestampMs: Long,
)

@Singleton
class UsageReconciler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionDao: SessionDao,
    private val usageDao: UsageDao,
    private val appCatalog: AppCatalogRepository,
    private val statsAggregator: StatsAggregator,
    private val whitelistResolver: WhitelistResolver,
) {
    suspend fun scheduleDelayedReconcile(sessionId: Long) {
        // Primary fast reconciliation after 5s
        delay(5_000L)
        reconcile(sessionId)
        // Fallback retry via WorkManager after 60s in case UsageStats events arrived late
        runCatching {
            val req = OneTimeWorkRequestBuilder<ReconcileWorker>()
                .setInitialDelay(60, TimeUnit.SECONDS)
                .setInputData(Data.Builder().putLong(ReconcileWorker.KEY_SESSION_ID, sessionId).build())
                .build()
            WorkManager.getInstance(context).enqueue(req)
        }
    }

    suspend fun reconcile(sessionId: Long): Boolean {
        if (!hasUsageAccess()) return false
        val session = sessionDao.getById(sessionId) ?: return false
        val endAt = session.endAt ?: return false
        if (endAt <= session.startAt) return false

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val eventsObj = usm.queryEvents((session.startAt - 5_000L).coerceAtLeast(0L), endAt + 5_000L) ?: return false
        val rawEvents = mutableListOf<RawUsageEvent>()
        val ev = UsageEvents.Event()
        while (eventsObj.hasNextEvent()) {
            eventsObj.getNextEvent(ev)
            rawEvents += RawUsageEvent(
                packageName = ev.packageName.orEmpty(),
                eventType = ev.eventType,
                timestampMs = ev.timeStamp,
            )
        }

        val pauses = sessionDao.getPauses(sessionId).mapNotNull { p ->
            val r = p.resumeAt ?: endAt
            if (r > p.pauseAt) TimeInterval(p.pauseAt, r) else null
        }

        val usmIntervalsByPkg = buildIntervalsFromEvents(
            events = rawEvents,
            sessionStart = session.startAt,
            sessionEnd = endAt,
            pauses = pauses,
            excludePackage = context.packageName,
        )
        val a11ySegments = usageDao.getSegmentsForSession(sessionId)
        val a11yTotals = a11ySegments.groupBy { it.packageName }.mapValues { (_, list) -> list.sumOf { it.durationMs } }
        val allowedSet = a11ySegments.filter { it.allowed }.map { it.packageName }.toSet()

        var changed = false
        for ((pkg, intervals) in usmIntervalsByPkg) {
            if (pkg.isBlank() ||
                pkg == "__SCREEN_OFF__" ||
                pkg == context.packageName ||
                whitelistResolver.isHomeLauncherPackage(pkg) ||
                whitelistResolver.isTransientPackage(pkg)
            ) continue
            val usmTotal = intervals.sumOf { it.endAt - it.startAt }
            val a11yTotal = a11yTotals[pkg] ?: 0L
            val diff = abs(usmTotal - a11yTotal)
            if (diff > 10_000L && diff > a11yTotal * 0.10) {
                usageDao.deleteSegmentsForSessionPackage(sessionId, pkg)
                val label = appCatalog.getAppLabel(pkg)
                val replacements = intervals.filter { it.endAt - it.startAt >= 1_000L }.map { iv ->
                    AppUsageSegmentEntity(
                        sessionId = sessionId,
                        packageName = pkg,
                        labelSnapshot = label,
                        startAt = iv.startAt,
                        endAt = iv.endAt,
                        durationMs = iv.endAt - iv.startAt,
                        source = UsageSource.USAGE_STATS,
                        allowed = pkg in allowedSet,
                    )
                }
                if (replacements.isNotEmpty()) {
                    usageDao.insertSegments(replacements)
                }
                changed = true
            }
        }
        if (changed) {
            statsAggregator.rebuildAllStats()
        }
        return changed
    }

    /**
     * Pure interval-pairing logic extracted for unit testing.
     */
    fun buildIntervalsFromEvents(
        events: List<RawUsageEvent>,
        sessionStart: Long,
        sessionEnd: Long,
        pauses: List<TimeInterval>,
        excludePackage: String = "com.tomatofocus.hyper",
    ): Map<String, List<TimeInterval>> {
        val openStarts = mutableMapOf<String, Long>()
        val rawIntervals = mutableMapOf<String, MutableList<TimeInterval>>()

        for (ev in events.sortedBy { it.timestampMs }) {
            if (ev.packageName == excludePackage) continue
            when (ev.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    openStarts[ev.packageName] = ev.timestampMs
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED,
                -> {
                    val start = openStarts.remove(ev.packageName) ?: continue
                    if (ev.timestampMs > start) {
                        rawIntervals.getOrPut(ev.packageName) { mutableListOf() } += TimeInterval(start, ev.timestampMs)
                    }
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                UsageEvents.Event.KEYGUARD_SHOWN,
                -> {
                    // Close all currently open app intervals
                    for ((pkg, start) in openStarts) {
                        if (ev.timestampMs > start) {
                            rawIntervals.getOrPut(pkg) { mutableListOf() } += TimeInterval(start, ev.timestampMs)
                        }
                    }
                    openStarts.clear()
                }
            }
        }

        // Close any still-open intervals at sessionEnd
        for ((pkg, start) in openStarts) {
            if (sessionEnd > start) {
                rawIntervals.getOrPut(pkg) { mutableListOf() } += TimeInterval(start, sessionEnd)
            }
        }

        val result = mutableMapOf<String, List<TimeInterval>>()
        for ((pkg, list) in rawIntervals) {
            val clipped = list.flatMap { iv ->
                val s = maxOf(iv.startAt, sessionStart)
                val e = minOf(iv.endAt, sessionEnd)
                if (e > s) MidnightSplitter.subtractIntervals(TimeInterval(s, e), pauses) else emptyList()
            }
            if (clipped.isNotEmpty()) {
                result[pkg] = clipped
            }
        }
        return result
    }

    private fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }
}

@HiltWorker
class ReconcileWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val usageReconciler: UsageReconciler,
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val sessionId = inputData.getLong(KEY_SESSION_ID, -1L)
        if (sessionId <= 0L) return Result.success()
        runCatching { usageReconciler.reconcile(sessionId) }
        return Result.success()
    }

    companion object {
        const val KEY_SESSION_ID = "session_id"
    }
}
