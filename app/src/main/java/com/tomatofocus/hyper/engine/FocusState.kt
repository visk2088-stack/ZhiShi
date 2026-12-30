package com.tomatofocus.hyper.engine

import android.os.SystemClock
import com.tomatofocus.hyper.core.data.db.SessionMode
import com.tomatofocus.hyper.core.data.db.SessionStatus
import com.tomatofocus.hyper.core.data.db.isBreak
import com.tomatofocus.hyper.core.data.db.isFocus

enum class FocusPhase {
    IDLE,
    RUNNING,
    PAUSED,
    SUMMARY,
}

data class FocusState(
    val phase: FocusPhase = FocusPhase.IDLE,
    val mode: SessionMode = SessionMode.COUNTDOWN,
    val sessionId: Long? = null,
    val plannedMs: Long? = null,
    val startWallMs: Long = 0L,
    val elapsedBaseRealtimeMs: Long = 0L,
    val accumulatedMs: Long = 0L,
    val pauseStartedRealtimeMs: Long? = null,
    val pauseStartedWallMs: Long? = null,
    val pausedAccumulatedMs: Long = 0L,
    val pauseCount: Int = 0,
    val pomodoroIndex: Int = 1,
    val pomodoroTargetCount: Int = 4,
    val cycleId: String? = null,
    val strict: Boolean = false,
    val guardEnabled: Boolean = false,
    val guardDegraded: Boolean = false,
    val profileId: Long? = null,
    val tagId: Long? = null,
    val lastStatus: SessionStatus? = null,
    val lastEffectiveMs: Long = 0L,
    val suggestedBreakMode: SessionMode? = null,
    val suggestedBreakMinutes: Int = 5,
    val oneMinuteWarned: Boolean = false,
    val threeHourWarned: Boolean = false,
    val savedDndFilter: Int? = null,
) {
    val isActive: Boolean
        get() = phase == FocusPhase.RUNNING || phase == FocusPhase.PAUSED

    val isGuardActive: Boolean
        get() = phase == FocusPhase.RUNNING && guardEnabled && mode.isFocus()

    val isFocusSession: Boolean
        get() = mode.isFocus()

    val isBreakSession: Boolean
        get() = mode.isBreak()

    fun currentEffectiveMs(nowRealtimeMs: Long = SystemClock.elapsedRealtime()): Long {
        return when (phase) {
            FocusPhase.RUNNING -> {
                val delta = (nowRealtimeMs - elapsedBaseRealtimeMs).coerceAtLeast(0L)
                accumulatedMs + delta
            }
            FocusPhase.PAUSED -> accumulatedMs
            FocusPhase.SUMMARY -> lastEffectiveMs
            FocusPhase.IDLE -> 0L
        }
    }

    fun currentRemainingMs(nowRealtimeMs: Long = SystemClock.elapsedRealtime()): Long {
        val planned = plannedMs ?: return 0L
        return (planned - currentEffectiveMs(nowRealtimeMs)).coerceAtLeast(0L)
    }

    fun currentProgress(nowRealtimeMs: Long = SystemClock.elapsedRealtime()): Float {
        val planned = plannedMs ?: return 0f
        if (planned <= 0L) return 0f
        return (currentEffectiveMs(nowRealtimeMs).toFloat() / planned.toFloat()).coerceIn(0f, 1f)
    }

    fun estimatedEndWallMs(
        nowWallMs: Long = System.currentTimeMillis(),
        nowRealtimeMs: Long = SystemClock.elapsedRealtime(),
    ): Long? {
        val planned = plannedMs ?: return null
        return nowWallMs + currentRemainingMs(nowRealtimeMs)
    }
}
