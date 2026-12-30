package com.tomatofocus.hyper.util

import com.tomatofocus.hyper.core.util.MidnightSplitter
import com.tomatofocus.hyper.core.util.TimeFormatter
import com.tomatofocus.hyper.core.util.TimeInterval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class MidnightSplitterTest {
    private val shanghai = ZoneId.of("Asia/Shanghai")

    private fun ms(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        LocalDateTime.of(y, m, d, h, min).atZone(shanghai).toInstant().toEpochMilli()

    @Test
    fun splitsAcrossMidnightAccurately() {
        // 23:50 -> 00:15 (25 minutes) => 10 min today + 15 min tomorrow
        val start = ms(2026, 12, 30, 23, 50)
        val end = ms(2026, 12, 31, 0, 15)
        val slices = MidnightSplitter.split(start, end, emptyList(), shanghai)

        assertEquals(2, slices.size)
        assertEquals("2026-12-30", slices[0].date)
        assertEquals(10 * 60_000L, slices[0].durationMs)
        assertEquals("2026-12-31", slices[1].date)
        assertEquals(15 * 60_000L, slices[1].durationMs)
    }

    @Test
    fun subtractsPausesBeforeSplitting() {
        val start = ms(2026, 12, 30, 23, 40)
        val end = ms(2026, 12, 31, 0, 20)
        val pause = TimeInterval(ms(2026, 12, 30, 23, 50), ms(2026, 12, 31, 0, 5))
        val slices = MidnightSplitter.split(start, end, listOf(pause), shanghai)

        assertEquals(2, slices.size)
        assertEquals("2026-12-30", slices[0].date)
        assertEquals(10 * 60_000L, slices[0].durationMs)
        assertEquals("2026-12-31", slices[1].date)
        assertEquals(15 * 60_000L, slices[1].durationMs)
    }

    @Test
    fun handlesOverlappingPauses() {
        val base = TimeInterval(1000L, 10_000L)
        val removals = listOf(TimeInterval(2000L, 5000L), TimeInterval(4000L, 7000L))
        val remaining = MidnightSplitter.subtractIntervals(base, removals)

        assertEquals(2, remaining.size)
        assertEquals(TimeInterval(1000L, 2000L), remaining[0])
        assertEquals(TimeInterval(7000L, 10_000L), remaining[1])
    }

    @Test
    fun returnsEmptyWhenEndBeforeStart() {
        assertTrue(MidnightSplitter.split(5000L, 5000L, emptyList(), shanghai).isEmpty())
    }

    @Test
    fun formatsCountdownAndStopwatch() {
        assertEquals("25:00", TimeFormatter.formatCountdown(25 * 60_000L))
        assertEquals("1:05:00", TimeFormatter.formatCountdown(65 * 60_000L))
        assertEquals("00:09", TimeFormatter.formatStopwatch(9_400L))
        assertEquals("1h 25m", TimeFormatter.formatDurationCompact(85 * 60_000L))
    }
}
