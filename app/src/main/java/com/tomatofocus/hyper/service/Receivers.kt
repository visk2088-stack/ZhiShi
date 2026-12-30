package com.tomatofocus.hyper.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tomatofocus.hyper.core.data.db.StatsDao
import com.tomatofocus.hyper.core.data.prefs.UserPreferencesRepository
import com.tomatofocus.hyper.core.hyperos.FocusNotificationCompat
import com.tomatofocus.hyper.core.util.MidnightSplitter
import com.tomatofocus.hyper.engine.AlarmScheduler
import com.tomatofocus.hyper.engine.FocusEngine
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class AlarmReceiver : BroadcastReceiver() {
    @Inject lateinit var focusEngine: FocusEngine
    @Inject lateinit var statsDao: StatsDao
    @Inject lateinit var prefs: UserPreferencesRepository
    @Inject lateinit var alarmScheduler: AlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                when (intent.action) {
                    ACTION_SESSION_END -> focusEngine.onSessionTimerReached()
                    ACTION_ONE_MIN_WARN -> focusEngine.onOneMinuteWarning()
                    ACTION_PAUSE_TIMEOUT -> focusEngine.resume()
                    ACTION_DAILY_SUMMARY -> {
                        val settings = prefs.currentSettings()
                        if (settings.dailySummaryNotify) {
                            val today = MidnightSplitter.dateStringOf(System.currentTimeMillis())
                            val stat = statsDao.getDailyStat(today)
                            FocusNotificationCompat.postDailySummary(
                                context,
                                stat?.focusMs ?: 0L,
                                stat?.completedPomodoros ?: 0,
                            )
                            alarmScheduler.scheduleDailySummary(true)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_SESSION_END = "com.tomatofocus.hyper.alarm.SESSION_END"
        const val ACTION_ONE_MIN_WARN = "com.tomatofocus.hyper.alarm.ONE_MIN_WARN"
        const val ACTION_PAUSE_TIMEOUT = "com.tomatofocus.hyper.alarm.PAUSE_TIMEOUT"
        const val ACTION_DAILY_SUMMARY = "com.tomatofocus.hyper.alarm.DAILY_SUMMARY"
        const val EXTRA_SESSION_ID = "session_id"
    }
}

@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {
    @Inject lateinit var focusEngine: FocusEngine
    @Inject lateinit var prefs: UserPreferencesRepository
    @Inject lateinit var alarmScheduler: AlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                when (intent.action) {
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_LOCKED_BOOT_COMPLETED,
                    -> {
                        focusEngine.recoverIfNeeded()
                        val settings = prefs.currentSettings()
                        alarmScheduler.scheduleDailySummary(settings.dailySummaryNotify)
                    }
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    -> {
                        val settings = prefs.currentSettings()
                        alarmScheduler.scheduleDailySummary(settings.dailySummaryNotify)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
