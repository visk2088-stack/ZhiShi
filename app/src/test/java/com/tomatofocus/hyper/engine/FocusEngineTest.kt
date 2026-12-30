package com.tomatofocus.hyper.engine

import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import com.tomatofocus.hyper.core.data.db.FocusSessionEntity
import com.tomatofocus.hyper.core.data.db.SessionDao
import com.tomatofocus.hyper.core.data.db.SessionMode
import com.tomatofocus.hyper.core.data.db.SessionStatus
import com.tomatofocus.hyper.core.data.prefs.UserPreferencesRepository
import com.tomatofocus.hyper.core.data.prefs.UserSettings
import com.tomatofocus.hyper.stats.StatsAggregator
import com.tomatofocus.hyper.stats.UsageReconciler
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FocusEngineTest {

    private var fakeRealtimeMs = 1_000L
    private lateinit var sessionDao: SessionDao
    private lateinit var prefs: UserPreferencesRepository
    private lateinit var alarmScheduler: AlarmScheduler
    private lateinit var statsAggregator: StatsAggregator
    private lateinit var usageReconciler: UsageReconciler
    private lateinit var context: Context
    private val storedSessions = mutableMapOf<Long, FocusSessionEntity>()

    @Before
    fun setup() {
        fakeRealtimeMs = 1_000L
        storedSessions.clear()
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } answers { fakeRealtimeMs }

        val nm = mockk<NotificationManager>(relaxed = true) {
            every { isNotificationPolicyAccessGranted } returns false
        }
        context = mockk(relaxed = true) {
            every { getSystemService(Context.NOTIFICATION_SERVICE) } returns nm
        }
        sessionDao = mockk(relaxed = true)
        coEvery { sessionDao.insert(any()) } answers {
            val entity = firstArg<FocusSessionEntity>().copy(id = 42L)
            storedSessions[42L] = entity
            42L
        }
        coEvery { sessionDao.getById(any()) } answers { storedSessions[firstArg<Long>()] }
        coEvery { sessionDao.update(any()) } answers {
            val e = firstArg<FocusSessionEntity>()
            storedSessions[e.id] = e
        }

        prefs = mockk(relaxed = true) {
            coEvery { currentSettings() } returns UserSettings(maxPauseCount = 3, maxPauseMinutes = 10)
            coEvery { getLastCycleIndex() } returns 1
        }
        alarmScheduler = mockk(relaxed = true)
        statsAggregator = mockk(relaxed = true)
        usageReconciler = mockk(relaxed = true)
    }

    @After
    fun tearDown() {
        unmockkStatic(SystemClock::class)
    }

    private fun createEngine(scope: CoroutineScope) = FocusEngine(
        context = context,
        sessionDao = sessionDao,
        prefs = prefs,
        alarmScheduler = alarmScheduler,
        statsAggregator = statsAggregator,
        usageReconciler = usageReconciler,
        appScope = scope,
    )

    @Test
    fun focusStateComputesCountdownAndStopwatchProgressAccurately() {
        val countdown = FocusState(
            phase = FocusPhase.RUNNING,
            mode = SessionMode.COUNTDOWN,
            plannedMs = 25 * 60_000L,
            elapsedBaseRealtimeMs = 1_000L,
            accumulatedMs = 5 * 60_000L,
        )
        assertEquals(10 * 60_000L, countdown.currentEffectiveMs(1_000L + 5 * 60_000L))
        assertEquals(15 * 60_000L, countdown.currentRemainingMs(1_000L + 5 * 60_000L))
        assertEquals(0.4f, countdown.currentProgress(1_000L + 5 * 60_000L), 0.001f)

        val paused = countdown.copy(phase = FocusPhase.PAUSED)
        assertEquals(5 * 60_000L, paused.currentEffectiveMs(999_999L))

        val stopwatch = FocusState(
            phase = FocusPhase.RUNNING,
            mode = SessionMode.STOPWATCH,
            plannedMs = null,
            elapsedBaseRealtimeMs = 2_000L,
            accumulatedMs = 30_000L,
        )
        assertEquals(90_000L, stopwatch.currentEffectiveMs(62_000L))
        assertEquals(0L, stopwatch.currentRemainingMs(62_000L))
    }

    @Test
    fun startPauseResumeAndShortAbandonDiscardsSession() = runTest {
        val engine = createEngine(backgroundScope)
        val started = engine.startCountdown(minutes = 25, strict = false, profileId = 1L, tagId = null)
        assertTrue(started)
        assertEquals(FocusPhase.RUNNING, engine.state.value.phase)

        fakeRealtimeMs += 20_000L
        assertTrue(engine.pause())
        assertEquals(FocusPhase.PAUSED, engine.state.value.phase)
        assertEquals(20_000L, engine.state.value.accumulatedMs)
        assertEquals(1, engine.state.value.pauseCount)

        fakeRealtimeMs += 10_000L
        assertTrue(engine.resume())
        assertEquals(FocusPhase.RUNNING, engine.state.value.phase)
        assertEquals(10_000L, engine.state.value.pausedAccumulatedMs)

        // Total effective = 30s < 60s -> abandon discards session
        fakeRealtimeMs += 10_000L
        assertTrue(engine.abandon())
        assertEquals(FocusPhase.IDLE, engine.state.value.phase)
        coVerify { sessionDao.deleteById(42L) }
    }

    @Test
    fun abandonAfterOneMinuteRecordsAbortedAndOpensSummary() = runTest {
        val engine = createEngine(backgroundScope)
        assertTrue(engine.startCountdown(minutes = 25, strict = false, profileId = 1L, tagId = null))

        fakeRealtimeMs += 90_000L
        assertTrue(engine.abandon())
        assertEquals(FocusPhase.SUMMARY, engine.state.value.phase)
        assertEquals(SessionStatus.ABORTED, storedSessions[42L]?.status)
        assertEquals(90_000L, storedSessions[42L]?.effectiveMs)
    }

    @Test
    fun strictModePreventsPauseAndAbandonButCompletionMovesToSummary() = runTest {
        val engine = createEngine(backgroundScope)
        assertTrue(engine.startCountdown(minutes = 25, strict = true, profileId = 1L, tagId = null))
        assertFalse(engine.pause())
        assertFalse(engine.abandon())

        engine.onSessionTimerReached()
        assertEquals(FocusPhase.SUMMARY, engine.state.value.phase)
        assertEquals(SessionStatus.COMPLETED, storedSessions[42L]?.status)
        assertEquals(25 * 60_000L, storedSessions[42L]?.effectiveMs)
    }
}
