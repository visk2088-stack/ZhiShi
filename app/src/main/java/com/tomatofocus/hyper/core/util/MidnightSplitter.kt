package com.tomatofocus.hyper.core.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class TimeInterval(val startAt: Long, val endAt: Long)

data class DaySlice(
    val date: String,
    val localDate: LocalDate,
    val startAt: Long,
    val endAt: Long,
    val durationMs: Long,
)

object MidnightSplitter {
    private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun formatDate(date: LocalDate): String = date.format(dateFormatter)

    fun dateOf(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDate()

    fun dateStringOf(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): String =
        formatDate(dateOf(epochMs, zoneId))

    /**
     * Subtracts pause intervals from [startAt, endAt] and splits the remaining active intervals
     * across local midnights for the given [zoneId].
     */
    fun split(
        startAt: Long,
        endAt: Long,
        pauses: List<TimeInterval> = emptyList(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<DaySlice> {
        if (endAt <= startAt) return emptyList()
        val activeIntervals = subtractIntervals(TimeInterval(startAt, endAt), pauses)
        if (activeIntervals.isEmpty()) return emptyList()

        val result = mutableListOf<DaySlice>()
        for (interval in activeIntervals) {
            var cursor = interval.startAt
            while (cursor < interval.endAt) {
                val date = Instant.ofEpochMilli(cursor).atZone(zoneId).toLocalDate()
                val nextMidnight = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                val sliceEnd = minOf(interval.endAt, nextMidnight)
                if (sliceEnd > cursor) {
                    result += DaySlice(
                        date = formatDate(date),
                        localDate = date,
                        startAt = cursor,
                        endAt = sliceEnd,
                        durationMs = sliceEnd - cursor,
                    )
                }
                cursor = if (nextMidnight > cursor) nextMidnight else interval.endAt
            }
        }
        return result
    }

    /**
     * Merges overlapping intervals and subtracts them from [base].
     */
    fun subtractIntervals(base: TimeInterval, removals: List<TimeInterval>): List<TimeInterval> {
        if (base.endAt <= base.startAt) return emptyList()
        if (removals.isEmpty()) return listOf(base)

        val clipped = removals
            .mapNotNull { r ->
                val s = maxOf(r.startAt, base.startAt)
                val e = minOf(r.endAt, base.endAt)
                if (e > s) TimeInterval(s, e) else null
            }
            .sortedBy { it.startAt }

        if (clipped.isEmpty()) return listOf(base)

        val merged = mutableListOf<TimeInterval>()
        for (r in clipped) {
            val last = merged.lastOrNull()
            if (last == null || r.startAt > last.endAt) {
                merged += r
            } else {
                merged[merged.lastIndex] = TimeInterval(last.startAt, maxOf(last.endAt, r.endAt))
            }
        }

        val active = mutableListOf<TimeInterval>()
        var cursor = base.startAt
        for (r in merged) {
            if (r.startAt > cursor) {
                active += TimeInterval(cursor, r.startAt)
            }
            cursor = maxOf(cursor, r.endAt)
        }
        if (cursor < base.endAt) {
            active += TimeInterval(cursor, base.endAt)
        }
        return active
    }
}

object TimeFormatter {
    fun formatCountdown(millis: Long): String {
        val totalSeconds = ((millis.coerceAtLeast(0L)) + 999L) / 1000L
        return formatSeconds(totalSeconds)
    }

    fun formatStopwatch(millis: Long): String {
        val totalSeconds = millis.coerceAtLeast(0L) / 1000L
        return formatSeconds(totalSeconds)
    }

    private fun formatSeconds(totalSeconds: Long): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) {
            "%d:%02d:%02d".format(h, m, s)
        } else {
            "%02d:%02d".format(m, s)
        }
    }

    fun formatDurationHuman(millis: Long): String {
        val totalMinutes = millis.coerceAtLeast(0L) / 60_000L
        val seconds = (millis.coerceAtLeast(0L) % 60_000L) / 1000L
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return when {
            h > 0 && m > 0 -> "${h}小时${m}分钟"
            h > 0 -> "${h}小时"
            m > 0 -> "${m}分钟"
            else -> "${seconds}秒"
        }
    }

    fun formatDurationCompact(millis: Long): String {
        val totalMinutes = millis.coerceAtLeast(0L) / 60_000L
        val seconds = (millis.coerceAtLeast(0L) % 60_000L) / 1000L
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            m > 0 -> "${m}m"
            else -> "${seconds}s"
        }
    }
}
