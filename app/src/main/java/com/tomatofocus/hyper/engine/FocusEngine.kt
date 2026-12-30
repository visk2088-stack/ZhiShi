package com.tomatofocus.hyper.engine

import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import com.tomatofocus.hyper.core.data.db.FocusSessionEntity
import com.tomatofocus.hyper.core.data.db.SessionDao
import com.tomatofocus.hyper.core.data.db.SessionMode
import com.tomatofocus.hyper.core.data.db.SessionPauseEntity
import com.tomatofocus.hyper.core.data.db.SessionStatus
import com.tomatofocus.hyper.core.data.db.isBreak
import com.tomatofocus.hyper.core.data.db.isFocus
import com.tomatofocus.hyper.core.data.di.ApplicationScope
import com.tomatofocus.hyper.core.data.prefs.ActiveSessionSnapshot
import com.tomatofocus.hyper.core.data.prefs.UserPreferencesRepository
import com.tomatofocus.hyper.core.util.MidnightSplitter
import com.tomatofocus.hyper.stats.StatsAggregator
import com.tomatofocus.hyper.stats.UsageReconciler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

sealed interface FocusEngineEvent {
    data class SessionCompleted(val sessionId: Long, val mode: SessionMode, val effectiveMs: Long) : FocusEngineEvent
    data object OneMinuteWarning : FocusEngineEvent
    data object ThreeHourReminder : FocusEngineEvent
    data class GuardDegraded(val sessionId: Long) : FocusEngineEvent
    data class ServiceCommand(val start: Boolean) : FocusEngineEvent
    data object WidgetRefreshRequested : FocusEngineEvent
}

@Singleton
class FocusEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionDao: SessionDao,
    private val prefs: UserPreferencesRepository,
    private val alarmScheduler: AlarmScheduler,
    private val statsAggregator: StatsAggregator,
    private val usageReconciler: UsageReconciler,
    @ApplicationScope private val appScope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val _state = MutableStateFlow(FocusState())
    val state: StateFlow<FocusState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<FocusEngineEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<FocusEngineEvent> = _events.asSharedFlow()

    // Hook invoked synchronously/asynchronously by UsageTracker to close/open segments
    var onUsageBoundary: ((UsageBoundary) -> Unit)? = null

    sealed interface UsageBoundary {
        data class Start(val sessionId: Long, val profileId: Long?) : UsageBoundary
        data object Pause : UsageBoundary
        data object Resume : UsageBoundary
        data class End(val sessionId: Long, val startWallMs: Long, val endWallMs: Long) : UsageBoundary
    }

    private var heartbeatJob: Job? = null
    private var lastActionElapsedMs: Long = 0L

    suspend fun recoverIfNeeded() = mutex.withLock {
        val snapshot = prefs.getSnapshot() ?: return@withLock
        val entity = sessionDao.getById(snapshot.sessionId) ?: run {
            prefs.saveSnapshot(null)
            return@withLock
        }
        if (entity.status != SessionStatus.RUNNING && entity.status != SessionStatus.PAUSED) {
            prefs.saveSnapshot(null)
            return@withLock
        }

        val nowRealtime = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val settings = prefs.currentSettings()
        val rebooted = nowRealtime < snapshot.lastHeartbeatRealtimeMs || nowRealtime < snapshot.elapsedBaseRealtimeMs

        if (rebooted) {
            // Device rebooted while a session was active
            if (snapshot.mode == SessionMode.STOPWATCH) {
                val endWall = snapshot.lastHeartbeatWallMs.coerceAtLeast(snapshot.startWallMs)
                val effective = (snapshot.accumulatedMs + (snapshot.lastHeartbeatWallMs - snapshot.startWallMs - snapshot.pausedAccumulatedMs).coerceAtLeast(0L))
                    .coerceAtLeast(snapshot.accumulatedMs)
                settleSessionLocked(
                    sessionId = snapshot.sessionId,
                    status = SessionStatus.INTERRUPTED,
                    endWallMs = endWall,
                    effectiveMs = effective,
                    pausedMs = snapshot.pausedAccumulatedMs,
                    pauseCount = snapshot.pauseCount,
                    savedDndFilter = snapshot.savedDndFilter,
                    openSummary = false,
                )
            } else {
                val planned = snapshot.plannedMs ?: 0L
                val wallElapsedSinceStart = (nowWall - snapshot.startWallMs - snapshot.pausedAccumulatedMs).coerceAtLeast(0L)
                if (snapshot.isPaused) {
                    val remaining = (planned - snapshot.accumulatedMs).coerceAtLeast(0L)
                    if (remaining <= 0L) {
                        settleSessionLocked(
                            sessionId = snapshot.sessionId,
                            status = SessionStatus.COMPLETED,
                            endWallMs = snapshot.lastHeartbeatWallMs,
                            effectiveMs = planned,
                            pausedMs = snapshot.pausedAccumulatedMs,
                            pauseCount = snapshot.pauseCount,
                            savedDndFilter = snapshot.savedDndFilter,
                            openSummary = snapshot.mode.isFocus(),
                        )
                    } else {
                        restoreActiveStateLocked(snapshot, nowRealtime, nowWall, settings.longBreakInterval)
                    }
                } else if (wallElapsedSinceStart >= planned) {
                    val plannedEnd = snapshot.startWallMs + planned + snapshot.pausedAccumulatedMs
                    settleSessionLocked(
                        sessionId = snapshot.sessionId,
                        status = SessionStatus.COMPLETED,
                        endWallMs = minOf(plannedEnd, nowWall),
                        effectiveMs = planned,
                        pausedMs = snapshot.pausedAccumulatedMs,
                        pauseCount = snapshot.pauseCount,
                        savedDndFilter = snapshot.savedDndFilter,
                        openSummary = snapshot.mode.isFocus(),
                    )
                } else {
                    val adjustedSnapshot = snapshot.copy(
                        accumulatedMs = wallElapsedSinceStart,
                        elapsedBaseRealtimeMs = nowRealtime,
                        lastHeartbeatRealtimeMs = nowRealtime,
                        lastHeartbeatWallMs = nowWall,
                    )
                    prefs.saveSnapshot(adjustedSnapshot)
                    restoreActiveStateLocked(adjustedSnapshot, nowRealtime, nowWall, settings.longBreakInterval)
                }
            }
        } else {
            // Same boot session: seamless recovery
            if (snapshot.mode != SessionMode.STOPWATCH && !snapshot.isPaused) {
                val planned = snapshot.plannedMs ?: 0L
                val effective = snapshot.accumulatedMs + (nowRealtime - snapshot.elapsedBaseRealtimeMs).coerceAtLeast(0L)
                if (effective >= planned) {
                    settleSessionLocked(
                        sessionId = snapshot.sessionId,
                        status = SessionStatus.COMPLETED,
                        endWallMs = nowWall,
                        effectiveMs = planned,
                        pausedMs = snapshot.pausedAccumulatedMs,
                        pauseCount = snapshot.pauseCount,
                        savedDndFilter = snapshot.savedDndFilter,
                        openSummary = snapshot.mode.isFocus(),
                    )
                    return@withLock
                }
            }
            restoreActiveStateLocked(snapshot, nowRealtime, nowWall, settings.longBreakInterval)
        }
    }

    private fun restoreActiveStateLocked(
        snapshot: ActiveSessionSnapshot,
        nowRealtime: Long,
        nowWall: Long,
        targetCount: Int,
    ) {
        val state = FocusState(
            phase = if (snapshot.isPaused) FocusPhase.PAUSED else FocusPhase.RUNNING,
            mode = snapshot.mode,
            sessionId = snapshot.sessionId,
            plannedMs = snapshot.plannedMs,
            startWallMs = snapshot.startWallMs,
            elapsedBaseRealtimeMs = snapshot.elapsedBaseRealtimeMs,
            accumulatedMs = snapshot.accumulatedMs,
            pauseStartedRealtimeMs = snapshot.pauseStartedRealtimeMs,
            pauseStartedWallMs = snapshot.pauseStartedWallMs,
            pausedAccumulatedMs = snapshot.pausedAccumulatedMs,
            pauseCount = snapshot.pauseCount,
            pomodoroIndex = snapshot.pomodoroIndex,
            pomodoroTargetCount = targetCount,
            cycleId = snapshot.cycleId,
            strict = snapshot.strict,
            guardEnabled = snapshot.guardEnabled,
            profileId = snapshot.profileId,
            tagId = snapshot.tagId,
            savedDndFilter = snapshot.savedDndFilter,
        )
        _state.value = state
        if (!snapshot.isPaused && snapshot.plannedMs != null) {
            val endWall = nowWall + state.currentRemainingMs(nowRealtime)
            alarmScheduler.scheduleSessionEnd(endWall, snapshot.sessionId)
        }
        startHeartbeatLoop()
        _events.tryEmit(FocusEngineEvent.ServiceCommand(start = true))
        _events.tryEmit(FocusEngineEvent.WidgetRefreshRequested)
    }

    suspend fun startCountdown(
        minutes: Int,
        strict: Boolean,
        profileId: Long?,
        tagId: Long?,
        guardEnabled: Boolean = true,
        cycleId: String? = null,
        pomodoroIndex: Int? = null,
    ): Boolean = mutex.withLock {
        val nowRealtime = SystemClock.elapsedRealtime()
        if (nowRealtime - lastActionElapsedMs < 400L) return@withLock false
        if (_state.value.isActive) return@withLock false
        lastActionElapsedMs = nowRealtime

        val settings = prefs.currentSettings()
        val plannedMs = minutes.coerceIn(1, 180) * 60_000L
        val nowWall = System.currentTimeMillis()
        val effectiveCycleId = cycleId ?: UUID.randomUUID().toString()
        val index = pomodoroIndex ?: prefs.getLastCycleIndex().coerceIn(1, settings.longBreakInterval)
        val savedDnd = enableDndIfConfigured(settings.autoDndEnabled)

        val entity = FocusSessionEntity(
            mode = SessionMode.COUNTDOWN,
            status = SessionStatus.RUNNING,
            plannedMs = plannedMs,
            startAt = nowWall,
            endAt = null,
            effectiveMs = 0L,
            pausedMs = 0L,
            pauseCount = 0,
            tagId = tagId,
            profileId = profileId,
            strict = strict,
            guardEnabled = guardEnabled,
            cycleId = effectiveCycleId,
            pomodoroIndex = index,
            zoneId = ZoneId.systemDefault().id,
        )
        val sessionId = sessionDao.insert(entity)

        val newState = FocusState(
            phase = FocusPhase.RUNNING,
            mode = SessionMode.COUNTDOWN,
            sessionId = sessionId,
            plannedMs = plannedMs,
            startWallMs = nowWall,
            elapsedBaseRealtimeMs = nowRealtime,
            accumulatedMs = 0L,
            pomodoroIndex = index,
            pomodoroTargetCount = settings.longBreakInterval,
            cycleId = effectiveCycleId,
            strict = strict,
            guardEnabled = guardEnabled,
            profileId = profileId,
            tagId = tagId,
            savedDndFilter = savedDnd,
        )
        _state.value = newState
        prefs.updateLastCountdownMinutes(minutes)
        prefs.saveSnapshot(newState.toSnapshot(nowWall, nowRealtime))

        alarmScheduler.scheduleSessionEnd(nowWall + plannedMs, sessionId)
        if (settings.oneMinuteWarning && plannedMs > 90_000L) {
            alarmScheduler.scheduleOneMinuteWarning(nowWall + plannedMs - 60_000L, sessionId)
        }
        startHeartbeatLoop()
        onUsageBoundary?.invoke(UsageBoundary.Start(sessionId, profileId))
        _events.tryEmit(FocusEngineEvent.ServiceCommand(start = true))
        _events.tryEmit(FocusEngineEvent.WidgetRefreshRequested)
        true
    }

    suspend fun startStopwatch(
        guardEnabled: Boolean,
        profileId: Long?,
        tagId: Long?,
    ): Boolean = mutex.withLock {
        val nowRealtime = SystemClock.elapsedRealtime()
        if (nowRealtime - lastActionElapsedMs < 400L) return@withLock false
        if (_state.value.isActive) return@withLock false
        lastActionElapsedMs = nowRealtime

        val settings = prefs.currentSettings()
        val nowWall = System.currentTimeMillis()
        val savedDnd = enableDndIfConfigured(settings.autoDndEnabled)

        val entity = FocusSessionEntity(
            mode = SessionMode.STOPWATCH,
            status = SessionStatus.RUNNING,
            plannedMs = null,
            startAt = nowWall,
            endAt = null,
            effectiveMs = 0L,
            pausedMs = 0L,
            pauseCount = 0,
            tagId = tagId,
            profileId = profileId,
            strict = false,
            guardEnabled = guardEnabled,
            zoneId = ZoneId.systemDefault().id,
        )
        val sessionId = sessionDao.insert(entity)

        val newState = FocusState(
            phase = FocusPhase.RUNNING,
            mode = SessionMode.STOPWATCH,
            sessionId = sessionId,
            plannedMs = null,
            startWallMs = nowWall,
            elapsedBaseRealtimeMs = nowRealtime,
            accumulatedMs = 0L,
            pomodoroTargetCount = settings.longBreakInterval,
            strict = false,
            guardEnabled = guardEnabled,
            profileId = profileId,
            tagId = tagId,
            savedDndFilter = savedDnd,
        )
        _state.value = newState
        prefs.saveSnapshot(newState.toSnapshot(nowWall, nowRealtime))
        startHeartbeatLoop()
        onUsageBoundary?.invoke(UsageBoundary.Start(sessionId, profileId))
        _events.tryEmit(FocusEngineEvent.ServiceCommand(start = true))
        _events.tryEmit(FocusEngineEvent.WidgetRefreshRequested)
        true
    }

    suspend fun startBreak(mode: SessionMode, minutes: Int): Boolean = mutex.withLock {
        if (!mode.isBreak()) return@withLock false
        val current = _state.value
        val nowRealtime = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val settings = prefs.currentSettings()
        val plannedMs = minutes.coerceIn(1, 90) * 60_000L

        val entity = FocusSessionEntity(
            mode = mode,
            status = SessionStatus.RUNNING,
            plannedMs = plannedMs,
            startAt = nowWall,
            endAt = null,
            effectiveMs = 0L,
            pausedMs = 0L,
            pauseCount = 0,
            tagId = null,
            profileId = current.profileId,
            strict = false,
            guardEnabled = false,
            cycleId = current.cycleId,
            pomodoroIndex = current.pomodoroIndex,
            zoneId = ZoneId.systemDefault().id,
        )
        val sessionId = sessionDao.insert(entity)
        val newState = FocusState(
            phase = FocusPhase.RUNNING,
            mode = mode,
            sessionId = sessionId,
            plannedMs = plannedMs,
            startWallMs = nowWall,
            elapsedBaseRealtimeMs = nowRealtime,
            accumulatedMs = 0L,
            pomodoroIndex = current.pomodoroIndex,
            pomodoroTargetCount = settings.longBreakInterval,
            cycleId = current.cycleId,
            strict = false,
            guardEnabled = false,
            profileId = current.profileId,
            tagId = settings.activeTagId,
        )
        _state.value = newState
        prefs.saveSnapshot(newState.toSnapshot(nowWall, nowRealtime))
        alarmScheduler.scheduleSessionEnd(nowWall + plannedMs, sessionId)
        startHeartbeatLoop()
        _events.tryEmit(FocusEngineEvent.ServiceCommand(start = true))
        _events.tryEmit(FocusEngineEvent.WidgetRefreshRequested)
        true
    }

    suspend fun pause(): Boolean = mutex.withLock {
        val current = _state.value
        if (current.phase != FocusPhase.RUNNING) return@withLock false
        if (current.strict) return@withLock false
        val settings = prefs.currentSettings()
        if (current.mode == SessionMode.COUNTDOWN && current.pauseCount >= settings.maxPauseCount) {
            return@withLock false
        }
        val sessionId = current.sessionId ?: return@withLock false
        val nowRealtime = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val newAccumulated = current.currentEffectiveMs(nowRealtime)

        alarmScheduler.cancelSessionEnd()
        alarmScheduler.cancelOneMinuteWarning()
        if (current.mode == SessionMode.COUNTDOWN) {
            alarmScheduler.schedulePauseTimeout(nowWall + settings.maxPauseMinutes * 60_000L, sessionId)
        }
        sessionDao.insertPause(SessionPauseEntity(sessionId = sessionId, pauseAt = nowWall, resumeAt = null))

        val updated = current.copy(
            phase = FocusPhase.PAUSED,
            accumulatedMs = newAccumulated,
            pauseStartedRealtimeMs = nowRealtime,
            pauseStartedWallMs = nowWall,
            pauseCount = current.pauseCount + 1,
        )
        _state.value = updated
        prefs.saveSnapshot(updated.toSnapshot(nowWall, nowRealtime))
        onUsageBoundary?.invoke(UsageBoundary.Pause)
        _events.tryEmit(FocusEngineEvent.WidgetRefreshRequested)
        true
    }

    suspend fun resume(): Boolean = mutex.withLock {
        val current = _state.value
        if (current.phase != FocusPhase.PAUSED) return@withLock false
        val sessionId = current.sessionId ?: return@withLock false
        val nowRealtime = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val settings = prefs.currentSettings()
        val extraPaused = current.pauseStartedRealtimeMs?.let { (nowRealtime - it).coerceAtLeast(0L) } ?: 0L
        val totalPaused = current.pausedAccumulatedMs + extraPaused

        alarmScheduler.cancelPauseTimeout()
        sessionDao.closeOpenPauses(sessionId, nowWall)

        val updated = current.copy(
            phase = FocusPhase.RUNNING,
            elapsedBaseRealtimeMs = nowRealtime,
            pauseStartedRealtimeMs = null,
            pauseStartedWallMs = null,
            pausedAccumulatedMs = totalPaused,
        )
        _state.value = updated
        prefs.saveSnapshot(updated.toSnapshot(nowWall, nowRealtime))

        if (updated.plannedMs != null) {
            val remaining = updated.currentRemainingMs(nowRealtime)
            alarmScheduler.scheduleSessionEnd(nowWall + remaining, sessionId)
            if (settings.oneMinuteWarning && remaining > 90_000L && !updated.oneMinuteWarned) {
                alarmScheduler.scheduleOneMinuteWarning(nowWall + remaining - 60_000L, sessionId)
            }
        }
        onUsageBoundary?.invoke(UsageBoundary.Resume)
        _events.tryEmit(FocusEngineEvent.WidgetRefreshRequested)
        true
    }

    suspend fun abandon(): Boolean = mutex.withLock {
        val current = _state.value
        if (!current.isActive || current.strict) return@withLock false
        val sessionId = current.sessionId ?: return@withLock false
        val nowRealtime = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val extraPaused = if (current.phase == FocusPhase.PAUSED) {
            current.pauseStartedRealtimeMs?.let { (nowRealtime - it).coerceAtLeast(0L) } ?: 0L
        } else 0L
        val effective = current.currentEffectiveMs(nowRealtime)

        if (current.mode.isBreak()) {
            settleSessionLocked(
                sessionId = sessionId,
                status = SessionStatus.ABORTED,
                endWallMs = nowWall,
                effectiveMs = effective,
                pausedMs = current.pausedAccumulatedMs + extraPaused,
                pauseCount = current.pauseCount,
                savedDndFilter = current.savedDndFilter,
                openSummary = false,
            )
            return@withLock true
        }

        // Abandoned countdown < 1 minute is discarded
        if (current.mode == SessionMode.COUNTDOWN && effective < 60_000L) {
            discardSessionLocked(sessionId, current.savedDndFilter)
            return@withLock true
        }

        settleSessionLocked(
            sessionId = sessionId,
            status = SessionStatus.ABORTED,
            endWallMs = nowWall,
            effectiveMs = effective,
            pausedMs = current.pausedAccumulatedMs + extraPaused,
            pauseCount = current.pauseCount,
            savedDndFilter = current.savedDndFilter,
            openSummary = true,
        )
        true
    }

    suspend fun emergencyExit(): Boolean = mutex.withLock {
        val current = _state.value
        if (!current.isActive || !current.strict) return@withLock false
        val sessionId = current.sessionId ?: return@withLock false
        val settings = prefs.currentSettings()
        val today = MidnightSplitter.dateStringOf(System.currentTimeMillis())
        val used = if (settings.emergencyExitDate == today) settings.emergencyExitCount else 0
        if (used >= settings.maxEmergencyExitsPerDay) return@withLock false
        prefs.recordEmergencyExit(today)

        val nowRealtime = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val effective = current.currentEffectiveMs(nowRealtime)
        settleSessionLocked(
            sessionId = sessionId,
            status = SessionStatus.ABORTED_EMERGENCY,
            endWallMs = nowWall,
            effectiveMs = effective,
            pausedMs = current.pausedAccumulatedMs,
            pauseCount = current.pauseCount,
            savedDndFilter = current.savedDndFilter,
            openSummary = true,
        )
        true
    }

    suspend fun finishStopwatch(saveIfShort: Boolean): Boolean = mutex.withLock {
        val current = _state.value
        if (!current.isActive || current.mode != SessionMode.STOPWATCH) return@withLock false
        val sessionId = current.sessionId ?: return@withLock false
        val nowRealtime = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val extraPaused = if (current.phase == FocusPhase.PAUSED) {
            current.pauseStartedRealtimeMs?.let { (nowRealtime - it).coerceAtLeast(0L) } ?: 0L
        } else 0L
        val effective = current.currentEffectiveMs(nowRealtime)

        if (effective < 60_000L && !saveIfShort) {
            discardSessionLocked(sessionId, current.savedDndFilter)
            return@withLock true
        }

        settleSessionLocked(
            sessionId = sessionId,
            status = SessionStatus.COMPLETED,
            endWallMs = nowWall,
            effectiveMs = effective,
            pausedMs = current.pausedAccumulatedMs + extraPaused,
            pauseCount = current.pauseCount,
            savedDndFilter = current.savedDndFilter,
            openSummary = true,
        )
        true
    }

    suspend fun onSessionTimerReached() = mutex.withLock {
        val current = _state.value
        if (current.phase != FocusPhase.RUNNING || current.plannedMs == null) return@withLock
        val sessionId = current.sessionId ?: return@withLock
        val nowWall = System.currentTimeMillis()
        val effective = current.plannedMs
        settleSessionLocked(
            sessionId = sessionId,
            status = SessionStatus.COMPLETED,
            endWallMs = nowWall,
            effectiveMs = effective,
            pausedMs = current.pausedAccumulatedMs,
            pauseCount = current.pauseCount,
            savedDndFilter = current.savedDndFilter,
            openSummary = current.mode.isFocus(),
        )
    }

    suspend fun onOneMinuteWarning() = mutex.withLock {
        val current = _state.value
        if (current.phase == FocusPhase.RUNNING && !current.oneMinuteWarned) {
            _state.value = current.copy(oneMinuteWarned = true)
            _events.tryEmit(FocusEngineEvent.OneMinuteWarning)
        }
    }

    suspend fun markGuardDegraded() = mutex.withLock {
        val current = _state.value
        val sessionId = current.sessionId ?: return@withLock
        if (!current.guardDegraded) {
            _state.value = current.copy(guardDegraded = true)
            sessionDao.markGuardDegraded(sessionId)
            _events.tryEmit(FocusEngineEvent.GuardDegraded(sessionId))
        }
    }

    suspend fun completeSummary(mood: Int?, tagId: Long?, note: String?) = mutex.withLock {
        val current = _state.value
        val sessionId = current.sessionId
        if (sessionId != null) {
            sessionDao.updateSummary(sessionId, mood, tagId, note?.takeIf { it.isNotBlank() })
            appScope.launch { statsAggregator.rebuildAllStats() }
        }
        _state.value = FocusState()
        _events.tryEmit(FocusEngineEvent.WidgetRefreshRequested)
    }

    suspend fun startBreakFromSummary() {
        val current = _state.value
        val breakMode = current.suggestedBreakMode ?: SessionMode.BREAK_SHORT
        val breakMin = current.suggestedBreakMinutes
        _state.value = FocusState(
            cycleId = current.cycleId,
            pomodoroIndex = current.pomodoroIndex,
            profileId = current.profileId,
        )
        startBreak(breakMode, breakMin)
    }

    private suspend fun discardSessionLocked(sessionId: Long, savedDndFilter: Int?) {
        stopHeartbeatLoop()
        alarmScheduler.cancelSessionEnd()
        alarmScheduler.cancelOneMinuteWarning()
        alarmScheduler.cancelPauseTimeout()
        restoreDnd(savedDndFilter)
        onUsageBoundary?.invoke(UsageBoundary.Pause)
        sessionDao.deletePauses(sessionId)
        sessionDao.deleteById(sessionId)
        prefs.saveSnapshot(null)
        _state.value = FocusState()
        _events.tryEmit(FocusEngineEvent.ServiceCommand(start = false))
        _events.tryEmit(FocusEngineEvent.WidgetRefreshRequested)
    }

    private suspend fun settleSessionLocked(
        sessionId: Long,
        status: SessionStatus,
        endWallMs: Long,
        effectiveMs: Long,
        pausedMs: Long,
        pauseCount: Int,
        savedDndFilter: Int?,
        openSummary: Boolean,
    ) {
        val current = _state.value
        stopHeartbeatLoop()
        alarmScheduler.cancelSessionEnd()
        alarmScheduler.cancelOneMinuteWarning()
        alarmScheduler.cancelPauseTimeout()
        restoreDnd(savedDndFilter)
        sessionDao.closeOpenPauses(sessionId, endWallMs)

        val entity = sessionDao.getById(sessionId)
        if (entity != null) {
            sessionDao.update(
                entity.copy(
                    status = status,
                    endAt = endWallMs,
                    effectiveMs = effectiveMs.coerceAtLeast(0L),
                    pausedMs = pausedMs.coerceAtLeast(0L),
                    pauseCount = pauseCount,
                )
            )
            onUsageBoundary?.invoke(UsageBoundary.End(sessionId, entity.startAt, endWallMs))
        }
        prefs.saveSnapshot(null)

        val settings = prefs.currentSettings()
        var nextBreakMode: SessionMode? = null
        var nextBreakMin = settings.shortBreakMinutes
        val mode = entity?.mode ?: current.mode
        val currentIdx = entity?.pomodoroIndex ?: current.pomodoroIndex

        if (mode == SessionMode.COUNTDOWN && status == SessionStatus.COMPLETED) {
            val isLong = currentIdx >= settings.longBreakInterval
            nextBreakMode = if (isLong) SessionMode.BREAK_LONG else SessionMode.BREAK_SHORT
            nextBreakMin = if (isLong) settings.longBreakMinutes else settings.shortBreakMinutes
            val nextIdx = if (isLong) 1 else currentIdx + 1
            prefs.saveLastCycleIndex(nextIdx)
        }

        _events.tryEmit(FocusEngineEvent.SessionCompleted(sessionId, mode, effectiveMs))
        _events.tryEmit(FocusEngineEvent.ServiceCommand(start = false))
        _events.tryEmit(FocusEngineEvent.WidgetRefreshRequested)

        // Update stats immediately, then schedule UsageStats reconciliation after 5s delay
        appScope.launch {
            statsAggregator.rebuildAllStats()
            if (mode.isFocus()) {
                usageReconciler.scheduleDelayedReconcile(sessionId)
            }
        }

        if (openSummary) {
            _state.value = current.copy(
                phase = FocusPhase.SUMMARY,
                mode = mode,
                sessionId = sessionId,
                lastStatus = status,
                lastEffectiveMs = effectiveMs,
                suggestedBreakMode = nextBreakMode,
                suggestedBreakMinutes = nextBreakMin,
                guardEnabled = false,
                strict = false,
            )
        } else {
            _state.value = FocusState()
            if (mode.isBreak() && status == SessionStatus.COMPLETED && settings.autoStartNextFocus) {
                appScope.launch {
                    delay(500)
                    startCountdown(
                        minutes = settings.lastCountdownMinutes,
                        strict = settings.defaultStrictMode,
                        profileId = settings.activeProfileId,
                        tagId = settings.activeTagId,
                        cycleId = entity?.cycleId,
                        pomodoroIndex = prefs.getLastCycleIndex(),
                    )
                }
            }
        }
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = appScope.launch {
            while (isActive) {
                delay(1_000L)
                val s = _state.value
                if (!s.isActive) break
                val nowRealtime = SystemClock.elapsedRealtime()
                val nowWall = System.currentTimeMillis()
                if (s.phase == FocusPhase.RUNNING) {
                    val effective = s.currentEffectiveMs(nowRealtime)
                    if (s.plannedMs != null && effective >= s.plannedMs) {
                        onSessionTimerReached()
                        break
                    }
                    if (s.mode == SessionMode.STOPWATCH && effective >= 12 * 3600_000L) {
                        finishStopwatch(saveIfShort = true)
                        break
                    }
                    if (s.mode == SessionMode.STOPWATCH && effective >= 3 * 3600_000L && !s.threeHourWarned) {
                        _state.value = s.copy(threeHourWarned = true)
                        _events.tryEmit(FocusEngineEvent.ThreeHourReminder)
                    }
                }
                // Persist heartbeat every 30s to minimize flash writes
                if (nowRealtime % 30_000L < 1_050L && s.sessionId != null) {
                    prefs.saveSnapshot(s.toSnapshot(nowWall, nowRealtime))
                }
            }
        }
    }

    private fun stopHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    private fun enableDndIfConfigured(enabled: Boolean): Int? {
        if (!enabled || !notificationManager.isNotificationPolicyAccessGranted) return null
        return runCatching {
            val previous = notificationManager.currentInterruptionFilter
            notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            previous
        }.getOrNull()
    }

    private fun restoreDnd(previousFilter: Int?) {
        if (previousFilter == null || !notificationManager.isNotificationPolicyAccessGranted) return
        runCatching {
            notificationManager.setInterruptionFilter(previousFilter)
        }
    }

    private fun FocusState.toSnapshot(nowWall: Long, nowRealtime: Long): ActiveSessionSnapshot =
        ActiveSessionSnapshot(
            sessionId = sessionId ?: -1L,
            mode = mode,
            plannedMs = plannedMs,
            startWallMs = startWallMs,
            elapsedBaseRealtimeMs = elapsedBaseRealtimeMs,
            accumulatedMs = accumulatedMs,
            isPaused = phase == FocusPhase.PAUSED,
            pauseStartedWallMs = pauseStartedWallMs,
            pauseStartedRealtimeMs = pauseStartedRealtimeMs,
            pausedAccumulatedMs = pausedAccumulatedMs,
            pauseCount = pauseCount,
            lastHeartbeatWallMs = nowWall,
            lastHeartbeatRealtimeMs = nowRealtime,
            cycleId = cycleId,
            pomodoroIndex = pomodoroIndex,
            strict = strict,
            guardEnabled = guardEnabled,
            profileId = profileId,
            tagId = tagId,
            savedDndFilter = savedDndFilter,
        )
}
