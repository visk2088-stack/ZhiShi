package com.tomatofocus.hyper.stats

import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsAggregatorTest {
    private val aggregator = StatsAggregator(
        sessionDao = mockk(relaxed = true),
        usageDao = mockk(relaxed = true),
        statsDao = mockk(relaxed = true),
    )

    @Test
    fun computesCurrentAndBestStreaks() {
        val goal = 60 * 60_000L
        val map = mapOf(
            "2026-12-20" to goal,
            "2026-12-21" to goal + 1000L,
            "2026-12-22" to goal,
            "2026-12-23" to goal, // 4-day historical best
            "2026-12-25" to 30 * 60_000L, // below goal
            "2026-12-28" to goal,
            "2026-12-29" to goal,
            "2026-12-30" to goal, // 3-day current streak
        )
        val (current, best) = aggregator.computeStreaks(map, goal, "2026-12-30")
        assertEquals(3, current)
        assertEquals(4, best)
    }

    @Test
    fun keepsYesterdayStreakAliveBeforeTodaysGoalReached() {
        val goal = 60 * 60_000L
        val map = mapOf(
            "2026-12-28" to goal,
            "2026-12-29" to goal,
        )
        val (current, best) = aggregator.computeStreaks(map, goal, "2026-12-30")
        assertEquals(2, current)
        assertEquals(2, best)
    }
}
