package com.tomatofocus.hyper.stats

import com.tomatofocus.hyper.core.data.db.AppUsageSegmentEntity
import com.tomatofocus.hyper.core.data.db.DailyAppStatEntity
import com.tomatofocus.hyper.core.data.db.DailyStatEntity
import com.tomatofocus.hyper.core.data.db.DailyTagStatEntity
import com.tomatofocus.hyper.core.data.db.SessionDao
import com.tomatofocus.hyper.core.data.db.SessionMode
import com.tomatofocus.hyper.core.data.db.SessionStatus
import com.tomatofocus.hyper.core.data.db.StatsDao
import com.tomatofocus.hyper.core.data.db.UsageDao
import com.tomatofocus.hyper.core.data.db.isFocus
import com.tomatofocus.hyper.core.util.MidnightSplitter
import com.tomatofocus.hyper.core.util.TimeInterval
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StatsAggregator @Inject constructor(
    private val sessionDao: SessionDao,
    private val usageDao: UsageDao,
    private val statsDao: StatsDao,
) {
    private val mutex = Mutex()

    suspend fun rebuildAllStats() = mutex.withLock {
        val sessions = sessionDao.getAll().filter {
            it.mode.isFocus() &&
                it.status != SessionStatus.RUNNING &&
                it.status != SessionStatus.PAUSED &&
                it.effectiveMs > 0L
        }
        val pausesBySession = sessionDao.getAllPauses().groupBy { it.sessionId }
        val segments = usageDao.getAllSegments()
        val blocks = usageDao.getAllBlockEvents()
        val focusSessionIds = sessions.map { it.id }.toSet()

        data class MutableDaily(
            var focusMs: Long = 0L,
            var sessionCount: Int = 0,
            var completedPomodoros: Int = 0,
            var abortedCount: Int = 0,
            var blockCount: Int = 0,
        )

        val dailyMap = mutableMapOf<String, MutableDaily>()
        val dailyTagMap = mutableMapOf<Pair<String, Long>, Long>()

        for (s in sessions) {
            val zone = runCatching { ZoneId.of(s.zoneId) }.getOrDefault(ZoneId.systemDefault())
            val end = s.endAt ?: (s.startAt + s.effectiveMs + s.pausedMs)
            val pauseIntervals = pausesBySession[s.id].orEmpty().mapNotNull { p ->
                val r = p.resumeAt ?: end
                if (r > p.pauseAt) TimeInterval(p.pauseAt, r) else null
            }
            val slices = MidnightSplitter.split(s.startAt, end, pauseIntervals, zone)
            val activeTotal = slices.sumOf { it.durationMs }.coerceAtLeast(1L)

            if (slices.isEmpty()) {
                val date = MidnightSplitter.dateStringOf(s.startAt, zone)
                val bucket = dailyMap.getOrPut(date) { MutableDaily() }
                bucket.focusMs += s.effectiveMs
                bucket.sessionCount += 1
                if (s.mode == SessionMode.COUNTDOWN && s.status == SessionStatus.COMPLETED) bucket.completedPomodoros += 1
                if (s.status == SessionStatus.ABORTED || s.status == SessionStatus.ABORTED_EMERGENCY) bucket.abortedCount += 1
                s.tagId?.let { tid ->
                    val k = date to tid
                    dailyTagMap[k] = (dailyTagMap[k] ?: 0L) + s.effectiveMs
                }
            } else {
                val groupedByDate = slices.groupBy { it.date }
                val endDate = MidnightSplitter.dateStringOf(end, zone)
                groupedByDate.forEach { (date, daySlices) ->
                    val rawMs = daySlices.sumOf { it.durationMs }
                    val scaledMs = if (groupedByDate.size == 1) {
                        s.effectiveMs
                    } else {
                        ((s.effectiveMs.toDouble() * rawMs.toDouble()) / activeTotal.toDouble()).toLong()
                    }
                    val bucket = dailyMap.getOrPut(date) { MutableDaily() }
                    bucket.focusMs += scaledMs
                    bucket.sessionCount += 1
                    if (date == endDate) {
                        if (s.mode == SessionMode.COUNTDOWN && s.status == SessionStatus.COMPLETED) {
                            bucket.completedPomodoros += 1
                        }
                        if (s.status == SessionStatus.ABORTED || s.status == SessionStatus.ABORTED_EMERGENCY) {
                            bucket.abortedCount += 1
                        }
                    }
                    s.tagId?.let { tid ->
                        val k = date to tid
                        dailyTagMap[k] = (dailyTagMap[k] ?: 0L) + scaledMs
                    }
                }
            }
        }

        for (b in blocks) {
            if (b.sessionId !in focusSessionIds) continue
            val date = MidnightSplitter.dateStringOf(b.at)
            dailyMap.getOrPut(date) { MutableDaily() }.blockCount += 1
        }

        data class MutableDailyApp(
            var label: String,
            var durationMs: Long = 0L,
            val sessionIds: MutableSet<Long> = mutableSetOf(),
        )
        val dailyAppMap = mutableMapOf<Pair<String, String>, MutableDailyApp>()
        for (seg in segments) {
            if (seg.sessionId !in focusSessionIds || seg.durationMs <= 0L || seg.packageName == "com.tomatofocus.hyper") continue
            val slices = MidnightSplitter.split(seg.startAt, seg.endAt)
            for (slice in slices) {
                val k = slice.date to seg.packageName
                val bucket = dailyAppMap.getOrPut(k) { MutableDailyApp(seg.labelSnapshot) }
                bucket.durationMs += slice.durationMs
                bucket.sessionIds += seg.sessionId
                if (seg.labelSnapshot.isNotBlank()) bucket.label = seg.labelSnapshot
            }
        }

        val dailyEntities = dailyMap.map { (date, d) ->
            DailyStatEntity(
                date = date,
                focusMs = d.focusMs,
                sessionCount = d.sessionCount,
                completedPomodoros = d.completedPomodoros,
                abortedCount = d.abortedCount,
                blockCount = d.blockCount,
            )
        }
        val appEntities = dailyAppMap.map { (k, a) ->
            DailyAppStatEntity(
                date = k.first,
                packageName = k.second,
                labelSnapshot = a.label,
                durationMs = a.durationMs,
                sessionCount = a.sessionIds.size,
            )
        }
        val tagEntities = dailyTagMap.map { (k, ms) ->
            DailyTagStatEntity(date = k.first, tagId = k.second, focusMs = ms)
        }

        statsDao.clearDailyStats()
        statsDao.clearDailyAppStats()
        statsDao.clearDailyTagStats()
        if (dailyEntities.isNotEmpty()) statsDao.upsertDailyStats(dailyEntities)
        if (appEntities.isNotEmpty()) statsDao.upsertDailyAppStats(appEntities)
        if (tagEntities.isNotEmpty()) statsDao.upsertDailyTagStats(tagEntities)
    }

    /**
     * Pure helper for unit tests: computes current and best streak given a map of date -> focusMs.
     */
    fun computeStreaks(dailyFocusMs: Map<String, Long>, goalMs: Long, todayDate: String): Pair<Int, Int> {
        if (goalMs <= 0L) return 0 to 0
        val qualifying = dailyFocusMs.filter { it.value >= goalMs }.keys
            .mapNotNull { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
            .sorted()
        if (qualifying.isEmpty()) return 0 to 0

        var best = 1
        var run = 1
        for (i in 1 until qualifying.size) {
            if (qualifying[i] == qualifying[i - 1].plusDays(1)) {
                run++
                if (run > best) best = run
            } else {
                run = 1
            }
        }

        val today = java.time.LocalDate.parse(todayDate)
        val set = qualifying.toSet()
        var current = 0
        var cursor = if (today in set) today else today.minusDays(1)
        while (cursor in set) {
            current++
            cursor = cursor.minusDays(1)
        }
        return current to best
    }
}
