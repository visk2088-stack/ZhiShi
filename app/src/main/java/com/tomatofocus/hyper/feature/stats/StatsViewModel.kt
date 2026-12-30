package com.tomatofocus.hyper.feature.stats

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tomatofocus.hyper.core.data.db.AppUsageSegmentEntity
import com.tomatofocus.hyper.core.data.db.BlockEventEntity
import com.tomatofocus.hyper.core.data.db.DailyAppStatEntity
import com.tomatofocus.hyper.core.data.db.FocusSessionEntity
import com.tomatofocus.hyper.core.data.db.SessionDao
import com.tomatofocus.hyper.core.data.db.SessionStatus
import com.tomatofocus.hyper.core.data.db.StatsDao
import com.tomatofocus.hyper.core.data.db.TagDao
import com.tomatofocus.hyper.core.data.db.TagEntity
import com.tomatofocus.hyper.core.data.db.UsageDao
import com.tomatofocus.hyper.core.data.db.isFocus
import com.tomatofocus.hyper.core.data.prefs.UserPreferencesRepository
import com.tomatofocus.hyper.core.designsystem.component.BarDatum
import com.tomatofocus.hyper.core.designsystem.component.DonutSlice
import com.tomatofocus.hyper.core.designsystem.component.TimelineBlock
import com.tomatofocus.hyper.core.util.AppCatalogRepository
import com.tomatofocus.hyper.core.util.MidnightSplitter
import com.tomatofocus.hyper.stats.StatsAggregator
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

enum class StatsPeriod { DAY, WEEK, MONTH, YEAR }

data class AppStatRow(
    val packageName: String,
    val label: String,
    val durationMs: Long,
    val sessionCount: Int,
    val fullDayMs: Long? = null,
)

data class BlockedSummaryRow(
    val packageName: String,
    val label: String,
    val count: Int,
)

data class StatsUiState(
    val period: StatsPeriod = StatsPeriod.DAY,
    val anchorDate: LocalDate = LocalDate.now(),
    val rangeTitle: String = "",
    val totalFocusMs: Long = 0L,
    val prevFocusMs: Long = 0L,
    val completedPomodoros: Int = 0,
    val totalSessions: Int = 0,
    val completionRatePct: Int = 0,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val totalBlocks: Int = 0,
    val blockedBreakdown: List<BlockedSummaryRow> = emptyList(),
    val bars: List<BarDatum> = emptyList(),
    val timelineBlocks: List<TimelineBlock> = emptyList(),
    val dayStartMs: Long = 0L,
    val appStats: List<AppStatRow> = emptyList(),
    val donutSlices: List<DonutSlice> = emptyList(),
    val heatmapValuesMs: List<Long> = emptyList(),
    val goalMs: Long = 60 * 60_000L,
    val sessions: List<FocusSessionEntity> = emptyList(),
    val tagsById: Map<Long, TagEntity> = emptyMap(),
    val hasUsageAccess: Boolean = true,
    val showFullDayCompare: Boolean = false,
)

data class SessionDetailState(
    val session: FocusSessionEntity? = null,
    val tag: TagEntity? = null,
    val segments: List<AppUsageSegmentEntity> = emptyList(),
    val appTotals: List<AppStatRow> = emptyList(),
    val blocks: List<BlockEventEntity> = emptyList(),
)

data class AppFocusDetailItem(
    val session: FocusSessionEntity,
    val durationMs: Long,
)

@HiltViewModel
class StatsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val statsDao: StatsDao,
    private val sessionDao: SessionDao,
    private val usageDao: UsageDao,
    private val tagDao: TagDao,
    private val prefs: UserPreferencesRepository,
    private val statsAggregator: StatsAggregator,
    val appCatalog: AppCatalogRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StatsUiState())
    val uiState: StateFlow<StatsUiState> = _uiState.asStateFlow()

    private val _sessionDetail = MutableStateFlow(SessionDetailState())
    val sessionDetail: StateFlow<SessionDetailState> = _sessionDetail.asStateFlow()

    private val _appDetail = MutableStateFlow<List<AppFocusDetailItem>>(emptyList())
    val appDetail: StateFlow<List<AppFocusDetailItem>> = _appDetail.asStateFlow()

    init {
        refresh()
    }

    fun selectPeriod(period: StatsPeriod) {
        _uiState.value = _uiState.value.copy(period = period, anchorDate = LocalDate.now())
        refresh()
    }

    fun shiftPeriod(delta: Long) {
        val st = _uiState.value
        val newAnchor = when (st.period) {
            StatsPeriod.DAY -> st.anchorDate.plusDays(delta)
            StatsPeriod.WEEK -> st.anchorDate.plusWeeks(delta)
            StatsPeriod.MONTH -> st.anchorDate.plusMonths(delta)
            StatsPeriod.YEAR -> st.anchorDate.plusYears(delta)
        }
        _uiState.value = st.copy(anchorDate = newAnchor)
        refresh()
    }

    fun toggleFullDayCompare() {
        _uiState.value = _uiState.value.copy(showFullDayCompare = !_uiState.value.showFullDayCompare)
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val st = _uiState.value
            val zone = ZoneId.systemDefault()
            val settings = prefs.currentSettings()
            val goalMs = settings.dailyGoalMinutes * 60_000L
            val tags = tagDao.getAllTags().associateBy { it.id }

            val (startDate, endDate, prevStart, prevEnd, title) = computeRange(st.period, st.anchorDate)
            val fromStr = MidnightSplitter.formatDate(startDate)
            val toStr = MidnightSplitter.formatDate(endDate)
            val prevFromStr = MidnightSplitter.formatDate(prevStart)
            val prevToStr = MidnightSplitter.formatDate(prevEnd)

            val allDaily = statsDao.getAllDailyStats()
            val (curStreak, bestStreak) = statsAggregator.computeStreaks(
                allDaily.associate { it.date to it.focusMs },
                goalMs,
                MidnightSplitter.formatDate(LocalDate.now(zone)),
            )

            val curDaily = statsDao.getDailyStats(fromStr, toStr)
            val prevDaily = statsDao.getDailyStats(prevFromStr, prevToStr)

            val totalFocusMs = curDaily.sumOf { it.focusMs }
            val prevFocusMs = prevDaily.sumOf { it.focusMs }
            val completedPomos = curDaily.sumOf { it.completedPomodoros }
            val totalSessions = curDaily.sumOf { it.sessionCount }
            val abortedCount = curDaily.sumOf { it.abortedCount }
            val completionPct = if (totalSessions > 0) {
                (((totalSessions - abortedCount).coerceAtLeast(0) * 100f) / totalSessions).toInt()
            } else 0

            val rangeStartMs = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
            val rangeEndMs = endDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val rangeSessions = sessionDao.getOverlapping(rangeStartMs, rangeEndMs)
                .filter { it.mode.isFocus() && it.status != SessionStatus.RUNNING && it.status != SessionStatus.PAUSED }

            // Block events breakdown
            val blocks = usageDao.getBlockEventsBetween(rangeStartMs, rangeEndMs)
            val blockedBreakdown = blocks.groupBy { it.packageName }.map { (pkg, list) ->
                BlockedSummaryRow(pkg, list.last().labelSnapshot.ifBlank { appCatalog.getAppLabel(pkg) }, list.size)
            }.sortedByDescending { it.count }

            // App usage stats
            val hasUsage = hasUsageAccess()
            val fullDayMap = if (st.showFullDayCompare && hasUsage && st.period == StatsPeriod.DAY) {
                queryFullDayUsage(rangeStartMs, rangeEndMs)
            } else emptyMap()
            val rawAppStats = statsDao.getDailyAppStats(fromStr, toStr).filter { it.packageName != context.packageName }
            val appStats = rawAppStats.groupBy { it.packageName }.map { (pkg, rows) ->
                val label = if (pkg == AppUsageSegmentEntity.SCREEN_OFF_PACKAGE) {
                    "息屏"
                } else {
                    rows.last().labelSnapshot.ifBlank { appCatalog.getAppLabel(pkg) }
                }
                AppStatRow(
                    packageName = pkg,
                    label = label,
                    durationMs = rows.sumOf { it.durationMs },
                    sessionCount = rows.sumOf { it.sessionCount },
                    fullDayMs = fullDayMap[pkg],
                )
            }.sortedByDescending { it.durationMs }

            // Subject donut chart
            val rawTagStats = statsDao.getDailyTagStats(fromStr, toStr)
            val tagTotals = rawTagStats.groupBy { it.tagId }.mapValues { (_, list) -> list.sumOf { it.focusMs } }
            val taggedSum = tagTotals.values.sum()
            val donut = tagTotals.entries.sortedByDescending { it.value }.map { (tid, ms) ->
                val tag = tags[tid]
                DonutSlice(
                    label = tag?.name ?: "已删除",
                    valueMs = ms,
                    color = tag?.let { Color(it.colorArgb) } ?: Color(0xFF9E9E9E),
                )
            }.toMutableList()
            if (totalFocusMs > taggedSum + 1_000L) {
                donut += DonutSlice("未分类", totalFocusMs - taggedSum, Color(0xFF9E9EA7))
            }

            // Bars per period
            val curDailyMap = curDaily.associateBy { it.date }
            val bars = buildBars(st.period, startDate, endDate, curDailyMap, rangeSessions, rangeStartMs, rangeEndMs, zone)

            // Day timeline blocks
            val timeline = if (st.period == StatsPeriod.DAY) {
                rangeSessions.mapNotNull { s ->
                    val sEnd = s.endAt ?: return@mapNotNull null
                    val clippedStart = maxOf(s.startAt, rangeStartMs)
                    val clippedEnd = minOf(sEnd, rangeEndMs)
                    if (clippedEnd <= clippedStart) return@mapNotNull null
                    val color = s.tagId?.let { tags[it]?.colorArgb }?.let { Color(it) } ?: Color(0xFF3482FF)
                    TimelineBlock(s.id, clippedStart, clippedEnd, color, s.tagId?.let { tags[it]?.name } ?: "专注")
                }
            } else emptyList()

            // Year heatmap
            val heatmap = if (st.period == StatsPeriod.YEAR) {
                val days = mutableListOf<Long>()
                var d = startDate
                while (!d.isAfter(endDate)) {
                    days += curDailyMap[MidnightSplitter.formatDate(d)]?.focusMs ?: 0L
                    d = d.plusDays(1)
                }
                days
            } else emptyList()

            _uiState.value = st.copy(
                rangeTitle = title,
                totalFocusMs = totalFocusMs,
                prevFocusMs = prevFocusMs,
                completedPomodoros = completedPomos,
                totalSessions = totalSessions,
                completionRatePct = completionPct,
                currentStreak = curStreak,
                bestStreak = bestStreak,
                totalBlocks = blocks.size,
                blockedBreakdown = blockedBreakdown,
                bars = bars,
                timelineBlocks = timeline,
                dayStartMs = rangeStartMs,
                appStats = appStats,
                donutSlices = donut,
                heatmapValuesMs = heatmap,
                goalMs = goalMs,
                sessions = rangeSessions,
                tagsById = tags,
                hasUsageAccess = hasUsage,
            )
        }
    }

    fun loadSessionDetail(sessionId: Long) {
        viewModelScope.launch {
            val session = sessionDao.getById(sessionId)
            val tag = session?.tagId?.let { tagDao.getById(it) }
            val segments = usageDao.getSegmentsForSession(sessionId).filter { it.packageName != context.packageName }
            val blocks = usageDao.getBlockEventsForSession(sessionId)
            val appTotals = segments.groupBy { it.packageName }.map { (pkg, list) ->
                val label = if (pkg == AppUsageSegmentEntity.SCREEN_OFF_PACKAGE) "息屏"
                else list.last().labelSnapshot.ifBlank { appCatalog.getAppLabel(pkg) }
                AppStatRow(pkg, label, list.sumOf { it.durationMs }, 1)
            }.sortedByDescending { it.durationMs }
            _sessionDetail.value = SessionDetailState(session, tag, segments, appTotals, blocks)
        }
    }

    fun updateSessionNoteAndTag(sessionId: Long, tagId: Long?, note: String?) {
        viewModelScope.launch {
            sessionDao.updateTag(sessionId, tagId)
            sessionDao.updateNote(sessionId, note?.takeIf { it.isNotBlank() })
            statsAggregator.rebuildAllStats()
            loadSessionDetail(sessionId)
            refresh()
        }
    }

    fun deleteSession(sessionId: Long, onDeleted: () -> Unit) {
        viewModelScope.launch {
            usageDao.deleteSegmentsForSession(sessionId)
            usageDao.deleteBlockEventsForSession(sessionId)
            sessionDao.deletePauses(sessionId)
            sessionDao.deleteById(sessionId)
            statsAggregator.rebuildAllStats()
            refresh()
            onDeleted()
        }
    }

    fun loadAppFocusDetail(pkg: String) {
        viewModelScope.launch {
            val segs = usageDao.getSegmentsForPackage(pkg)
            val grouped = segs.groupBy { it.sessionId }
            val items = grouped.mapNotNull { (sid, list) ->
                val s = sessionDao.getById(sid) ?: return@mapNotNull null
                AppFocusDetailItem(s, list.sumOf { it.durationMs })
            }.sortedByDescending { it.session.startAt }
            _appDetail.value = items
        }
    }

    private fun buildBars(
        period: StatsPeriod,
        startDate: LocalDate,
        endDate: LocalDate,
        dailyMap: Map<String, com.tomatofocus.hyper.core.data.db.DailyStatEntity>,
        sessions: List<FocusSessionEntity>,
        dayStartMs: Long,
        dayEndMs: Long,
        zone: ZoneId,
    ): List<BarDatum> {
        return when (period) {
            StatsPeriod.DAY -> {
                val hours = LongArray(24)
                for (s in sessions) {
                    val sEnd = s.endAt ?: continue
                    val cs = maxOf(s.startAt, dayStartMs)
                    val ce = minOf(sEnd, dayEndMs)
                    if (ce <= cs) continue
                    val h = Instant.ofEpochMilli(cs).atZone(zone).hour
                    hours[h] += (ce - cs)
                }
                (0..23).map { h -> BarDatum("$h", hours[h], "${h}:00 - ${h + 1}:00") }
            }
            StatsPeriod.WEEK -> {
                val names = listOf("一", "二", "三", "四", "五", "六", "日")
                (0L..6L).map { i ->
                    val d = startDate.plusDays(i)
                    val ms = dailyMap[MidnightSplitter.formatDate(d)]?.focusMs ?: 0L
                    BarDatum(names[i.toInt()], ms, "${d.monthValue}月${d.dayOfMonth}日 周${names[i.toInt()]}")
                }
            }
            StatsPeriod.MONTH -> {
                val list = mutableListOf<BarDatum>()
                var d = startDate
                while (!d.isAfter(endDate)) {
                    val ms = dailyMap[MidnightSplitter.formatDate(d)]?.focusMs ?: 0L
                    list += BarDatum("${d.dayOfMonth}", ms, "${d.monthValue}月${d.dayOfMonth}日")
                    d = d.plusDays(1)
                }
                list
            }
            StatsPeriod.YEAR -> {
                (1..12).map { m ->
                    val prefix = "${startDate.year}-%02d".format(m)
                    val sum = dailyMap.entries.filter { it.key.startsWith(prefix) }.sumOf { it.value.focusMs }
                    BarDatum("${m}月", sum, "${startDate.year}年${m}月")
                }
            }
        }
    }

    private data class PeriodRange(
        val start: LocalDate,
        val end: LocalDate,
        val prevStart: LocalDate,
        val prevEnd: LocalDate,
        val title: String,
    )

    private fun computeRange(period: StatsPeriod, anchor: LocalDate): PeriodRange {
        val dayFmt = DateTimeFormatter.ofPattern("M月d日 E")
        return when (period) {
            StatsPeriod.DAY -> PeriodRange(
                anchor, anchor, anchor.minusDays(1), anchor.minusDays(1),
                anchor.format(dayFmt),
            )
            StatsPeriod.WEEK -> {
                val mon = anchor.with(DayOfWeek.MONDAY)
                val sun = mon.plusDays(6)
                PeriodRange(mon, sun, mon.minusWeeks(1), sun.minusWeeks(1), "${mon.monthValue}/${mon.dayOfMonth} - ${sun.monthValue}/${sun.dayOfMonth}")
            }
            StatsPeriod.MONTH -> {
                val ym = YearMonth.from(anchor)
                val prevYm = ym.minusMonths(1)
                PeriodRange(ym.atDay(1), ym.atEndOfMonth(), prevYm.atDay(1), prevYm.atEndOfMonth(), "${ym.year}年${ym.monthValue}月")
            }
            StatsPeriod.YEAR -> {
                val y = anchor.year
                PeriodRange(
                    LocalDate.of(y, 1, 1), LocalDate.of(y, 12, 31),
                    LocalDate.of(y - 1, 1, 1), LocalDate.of(y - 1, 12, 31),
                    "${y}年",
                )
            }
        }
    }

    private suspend fun queryFullDayUsage(fromMs: Long, toMs: Long): Map<String, Long> =
        withContext(Dispatchers.IO) {
            runCatching {
                val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
                usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, fromMs, toMs)
                    .groupBy { it.packageName }
                    .mapValues { (_, list) -> list.sumOf { it.totalTimeInForeground } }
            }.getOrDefault(emptyMap())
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
