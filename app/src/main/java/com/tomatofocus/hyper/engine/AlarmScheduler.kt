package com.tomatofocus.hyper.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.tomatofocus.hyper.app.MainActivity
import com.tomatofocus.hyper.service.AlarmReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun scheduleSessionEnd(triggerAtWallMs: Long, sessionId: Long) {
        val pending = actionPendingIntent(AlarmReceiver.ACTION_SESSION_END, REQ_SESSION_END, sessionId)
        val showIntent = PendingIntent.getActivity(
            context,
            REQ_SHOW_APP,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAlarmClock(
                    AlarmManager.AlarmClockInfo(triggerAtWallMs, showIntent),
                    pending,
                )
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtWallMs, pending)
            }
        }
    }

    fun cancelSessionEnd() {
        alarmManager.cancel(actionPendingIntent(AlarmReceiver.ACTION_SESSION_END, REQ_SESSION_END, -1L))
    }

    fun scheduleOneMinuteWarning(triggerAtWallMs: Long, sessionId: Long) {
        val pending = actionPendingIntent(AlarmReceiver.ACTION_ONE_MIN_WARN, REQ_ONE_MIN, sessionId)
        runCatching {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtWallMs, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtWallMs, pending)
            }
        }
    }

    fun cancelOneMinuteWarning() {
        alarmManager.cancel(actionPendingIntent(AlarmReceiver.ACTION_ONE_MIN_WARN, REQ_ONE_MIN, -1L))
    }

    fun schedulePauseTimeout(triggerAtWallMs: Long, sessionId: Long) {
        val pending = actionPendingIntent(AlarmReceiver.ACTION_PAUSE_TIMEOUT, REQ_PAUSE_TIMEOUT, sessionId)
        runCatching {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtWallMs, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtWallMs, pending)
            }
        }
    }

    fun cancelPauseTimeout() {
        alarmManager.cancel(actionPendingIntent(AlarmReceiver.ACTION_PAUSE_TIMEOUT, REQ_PAUSE_TIMEOUT, -1L))
    }

    fun scheduleDailySummary(enabled: Boolean) {
        val pending = actionPendingIntent(AlarmReceiver.ACTION_DAILY_SUMMARY, REQ_DAILY_SUMMARY, -1L)
        alarmManager.cancel(pending)
        if (!enabled) return
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        var target = LocalDate.now(zone).atTime(LocalTime.of(22, 0)).atZone(zone).toInstant().toEpochMilli()
        if (target <= now) {
            target = LocalDate.now(zone).plusDays(1).atTime(LocalTime.of(22, 0)).atZone(zone).toInstant().toEpochMilli()
        }
        runCatching {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pending)
        }
    }

    private fun actionPendingIntent(action: String, requestCode: Int, sessionId: Long): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            this.action = action
            putExtra(AlarmReceiver.EXTRA_SESSION_ID, sessionId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        private const val REQ_SESSION_END = 1001
        private const val REQ_ONE_MIN = 1002
        private const val REQ_PAUSE_TIMEOUT = 1003
        private const val REQ_DAILY_SUMMARY = 1004
        private const val REQ_SHOW_APP = 1005
    }
}
