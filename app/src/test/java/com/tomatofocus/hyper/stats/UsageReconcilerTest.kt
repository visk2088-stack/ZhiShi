package com.tomatofocus.hyper.stats

import android.app.usage.UsageEvents
import com.tomatofocus.hyper.core.util.TimeInterval
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

class UsageReconcilerTest {
    private val reconciler = UsageReconciler(
        context = mockk(relaxed = true),
        sessionDao = mockk(relaxed = true),
        usageDao = mockk(relaxed = true),
        appCatalog = mockk(relaxed = true),
        statsAggregator = mockk(relaxed = true),
        whitelistResolver = mockk(relaxed = true),
    )

    @Test
    fun pairsResumedAndPausedAndClipsToSessionAndPauses() {
        val events = listOf(
            RawUsageEvent("com.study.app", UsageEvents.Event.ACTIVITY_RESUMED, 0L),
            RawUsageEvent("com.study.app", UsageEvents.Event.ACTIVITY_PAUSED, 300_000L),
            RawUsageEvent("com.other.app", UsageEvents.Event.ACTIVITY_RESUMED, 300_000L),
            RawUsageEvent("com.other.app", UsageEvents.Event.SCREEN_NON_INTERACTIVE, 420_000L),
        )
        val pauses = listOf(TimeInterval(120_000L, 180_000L))
        val result = reconciler.buildIntervalsFromEvents(
            events = events,
            sessionStart = 60_000L,
            sessionEnd = 600_000L,
            pauses = pauses,
        )

        val studyIntervals = result["com.study.app"].orEmpty()
        assertEquals(2, studyIntervals.size)
        assertEquals(TimeInterval(60_000L, 120_000L), studyIntervals[0])
        assertEquals(TimeInterval(180_000L, 300_000L), studyIntervals[1])

        val otherIntervals = result["com.other.app"].orEmpty()
        assertEquals(1, otherIntervals.size)
        assertEquals(TimeInterval(300_000L, 420_000L), otherIntervals[0])
    }

    @Test
    fun closesOpenIntervalAtSessionEnd() {
        val events = listOf(
            RawUsageEvent("com.reader.app", UsageEvents.Event.ACTIVITY_RESUMED, 10_000L),
        )
        val result = reconciler.buildIntervalsFromEvents(events, 0L, 120_000L, emptyList())
        assertEquals(listOf(TimeInterval(10_000L, 120_000L)), result["com.reader.app"])
    }

    @Test
    fun excludesSelfPackageEvents() {
        val events = listOf(
            RawUsageEvent("com.tomatofocus.hyper", UsageEvents.Event.ACTIVITY_RESUMED, 0L),
            RawUsageEvent("com.tomatofocus.hyper", UsageEvents.Event.ACTIVITY_PAUSED, 60_000L),
            RawUsageEvent("com.study.app", UsageEvents.Event.ACTIVITY_RESUMED, 60_000L),
            RawUsageEvent("com.study.app", UsageEvents.Event.ACTIVITY_PAUSED, 180_000L),
        )
        val result = reconciler.buildIntervalsFromEvents(events, 0L, 200_000L, emptyList())
        assertEquals(null, result["com.tomatofocus.hyper"])
        assertEquals(listOf(TimeInterval(60_000L, 180_000L)), result["com.study.app"])
    }
}
