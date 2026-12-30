package com.tomatofocus.hyper.core.hyperos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import com.tomatofocus.hyper.R
import com.tomatofocus.hyper.app.MainActivity
import com.tomatofocus.hyper.core.data.db.SessionMode
import com.tomatofocus.hyper.core.util.TimeFormatter
import com.tomatofocus.hyper.engine.FocusPhase
import com.tomatofocus.hyper.engine.FocusState
import com.tomatofocus.hyper.service.FocusForegroundService
import org.json.JSONObject

object FocusNotificationCompat {
    const val CHANNEL_ONGOING = "focus_ongoing"
    const val CHANNEL_ALERT = "focus_alert"
    const val CHANNEL_WARNING = "guard_warning"
    const val CHANNEL_DAILY = "daily_summary"

    const val ID_ONGOING = 1001
    const val ID_ALERT = 1002
    const val ID_WARNING = 1003
    const val ID_DAILY = 1004
    const val ID_THREE_HOUR = 1005

    private const val PRIMARY_COLOR = 0xFF3482FF.toInt()

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ongoing = NotificationChannel(
            CHANNEL_ONGOING,
            "专注计时",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "显示正在进行的专注倒计时或正计时"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            enableVibration(false)
            setSound(null, null)
        }
        val alert = NotificationChannel(
            CHANNEL_ALERT,
            "专注提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "专注或休息结束时发出提醒"
            enableVibration(true)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                Notification.AUDIO_ATTRIBUTES_DEFAULT
            )
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val warning = NotificationChannel(
            CHANNEL_WARNING,
            "应用锁状态警告",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "无障碍服务在专注期间掉线时提醒"
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val daily = NotificationChannel(
            CHANNEL_DAILY,
            "每日学习总结",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "每晚 22:00 推送当日学习统计"
        }
        nm.createNotificationChannels(listOf(ongoing, alert, warning, daily))
    }

    fun buildOngoing(
        context: Context,
        state: FocusState,
        tagName: String?,
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val nowWall = System.currentTimeMillis()
        val isPaused = state.phase == FocusPhase.PAUSED
        val isCountdown = state.plannedMs != null
        val modeLabel = when (state.mode) {
            SessionMode.COUNTDOWN -> "专注中"
            SessionMode.STOPWATCH -> "正计时学习"
            SessionMode.BREAK_SHORT -> "短休中"
            SessionMode.BREAK_LONG -> "长休中"
        }
        val title = buildString {
            append(if (isPaused) "已暂停" else modeLabel)
            if (!tagName.isNullOrBlank() && state.isFocusSession) {
                append(" · ")
                append(tagName)
            }
        }
        val content = when {
            isPaused && isCountdown -> "剩余 ${TimeFormatter.formatCountdown(state.currentRemainingMs())}"
            isPaused -> "已用 ${TimeFormatter.formatStopwatch(state.currentEffectiveMs())}"
            isCountdown -> "第 ${state.pomodoroIndex}/${state.pomodoroTargetCount} 个番茄"
            else -> "已开始正计时学习"
        }

        val builder = Notification.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_tomato_stat)
            .setColor(PRIMARY_COLOR)
            .setContentTitle(title)
            .setContentText(content)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STOPWATCH)
            .setVisibility(Notification.VISIBILITY_PUBLIC)

        if (!isPaused) {
            builder.setUsesChronometer(true)
            if (isCountdown) {
                val endWall = state.estimatedEndWallMs(nowWall) ?: nowWall
                builder.setChronometerCountDown(true)
                builder.setWhen(endWall)
            } else {
                val startBaseWall = nowWall - state.currentEffectiveMs()
                builder.setChronometerCountDown(false)
                builder.setWhen(startBaseWall)
            }
        } else {
            builder.setUsesChronometer(false)
            builder.setWhen(nowWall)
        }

        // Actions hidden in Strict Mode
        if (!state.strict) {
            val toggleAction = if (isPaused) {
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_tomato_stat),
                    "继续",
                    servicePending(context, FocusForegroundService.ACTION_RESUME, 11)
                ).build()
            } else {
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_tomato_stat),
                    "暂停",
                    servicePending(context, FocusForegroundService.ACTION_PAUSE, 12)
                ).build()
            }
            val endAction = Notification.Action.Builder(
                Icon.createWithResource(context, R.drawable.ic_tomato_stat),
                if (state.mode == SessionMode.STOPWATCH) "结束" else "放弃",
                servicePending(context, FocusForegroundService.ACTION_STOP, 13)
            ).build()
            builder.addAction(toggleAction)
            builder.addAction(endAction)
        }

        // Android 16+ Live Updates (API 36)
        if (Build.VERSION.SDK_INT >= 36 && !isPaused) {
            runCatching {
                val method = builder.javaClass.getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
                method.invoke(builder, true)
            }
            if (isCountdown && state.plannedMs != null) {
                runCatching {
                    val progress = (state.currentProgress() * 1000).toInt().coerceIn(0, 1000)
                    val progressStyle = Notification.ProgressStyle()
                        .setProgress(progress)
                        .setProgressTrackerIcon(Icon.createWithResource(context, R.drawable.ic_tomato_stat))
                    builder.setStyle(progressStyle)
                }
            }
        }

        // HyperOS Focus Notification / Super Island experimental protocol v3 (Xiaomi only; graceful no-op)
        if (RomDetector.isHyperOs) {
            runCatching {
                val protocol = RomDetector.readFocusProtocol(context)
                if (protocol >= 2) {
                    val baseInfo = JSONObject().apply {
                        put("title", title)
                        put("content", content)
                        put("type", 1)
                    }
                    val paramV2 = JSONObject().apply {
                        put("protocol", minOf(protocol, 3))
                        put("business", "tomato_focus")
                        put("ticker", title)
                        put("baseInfo", baseInfo)
                    }
                    val extras = Bundle().apply {
                        putString("miui.focus.param", paramV2.toString())
                    }
                    builder.addExtras(extras)
                }
            }
        }

        return builder.build()
    }

    fun postCompletionAlert(context: Context, mode: SessionMode, effectiveMs: Long, playSound: Boolean) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openIntent = PendingIntent.getActivity(
            context,
            2,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = when (mode) {
            SessionMode.COUNTDOWN -> "知时专注已完成"
            SessionMode.STOPWATCH -> "正计时学习已结束"
            SessionMode.BREAK_SHORT -> "短休结束"
            SessionMode.BREAK_LONG -> "长休结束"
        }
        val body = "本次时长 ${TimeFormatter.formatDurationHuman(effectiveMs)}，点击查看总结"
        val builder = Notification.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_tomato_stat)
            .setColor(PRIMARY_COLOR)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_ALARM)
        if (!playSound) {
            builder.setOnlyAlertOnce(true)
        }
        nm.notify(ID_ALERT, builder.build())
    }

    fun postGuardDegradedWarning(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openA11y = PendingIntent.getActivity(
            context,
            3,
            Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_WARNING)
            .setSmallIcon(R.drawable.ic_tomato_stat)
            .setColor(0xFFF23C3C.toInt())
            .setContentTitle("应用锁已失效")
            .setContentText("检测到无障碍服务已离线，点击前往重新开启「知时 · 专注守护」")
            .setContentIntent(openA11y)
            .setAutoCancel(true)
            .build()
        nm.notify(ID_WARNING, notification)
    }

    fun postThreeHourReminder(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openIntent = PendingIntent.getActivity(
            context,
            4,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_tomato_stat)
            .setColor(PRIMARY_COLOR)
            .setContentTitle("还在学习吗？")
            .setContentText("正计时已超过 3 小时，记得适当休息或结束计时")
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        nm.notify(ID_THREE_HOUR, notification)
    }

    fun postDailySummary(context: Context, focusMs: Long, pomodoros: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openIntent = PendingIntent.getActivity(
            context,
            5,
            Intent(context, MainActivity::class.java).apply {
                action = "com.tomatofocus.hyper.ACTION_OPEN_STATS"
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_DAILY)
            .setSmallIcon(R.drawable.ic_tomato_stat)
            .setColor(PRIMARY_COLOR)
            .setContentTitle("今日学习总结")
            .setContentText("今天累计专注 ${TimeFormatter.formatDurationHuman(focusMs)}，完成 $pomodoros 个番茄")
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        nm.notify(ID_DAILY, notification)
    }

    private fun servicePending(context: Context, action: String, reqCode: Int): PendingIntent {
        val intent = Intent(context, FocusForegroundService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
