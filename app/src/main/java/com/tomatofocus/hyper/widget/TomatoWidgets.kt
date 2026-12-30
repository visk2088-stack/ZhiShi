package com.tomatofocus.hyper.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.compose.ui.graphics.Color
import com.tomatofocus.hyper.app.MainActivity
import com.tomatofocus.hyper.core.data.db.StatsDao
import com.tomatofocus.hyper.core.data.prefs.UserPreferencesRepository
import com.tomatofocus.hyper.core.util.MidnightSplitter
import com.tomatofocus.hyper.core.util.TimeFormatter
import com.tomatofocus.hyper.engine.FocusEngine
import com.tomatofocus.hyper.engine.FocusPhase
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun focusEngine(): FocusEngine
    fun statsDao(): StatsDao
    fun prefs(): UserPreferencesRepository
}

object WidgetUpdater {
    fun requestUpdate(context: Context) {
        CoroutineScope(Dispatchers.Default).launch {
            runCatching { TimerGlanceWidget().updateAll(context) }
            runCatching { TodayStatsGlanceWidget().updateAll(context) }
        }
    }
}

class TimerGlanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val ep = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val state = ep.focusEngine().state.value
        val settings = ep.prefs().currentSettings()
        val displayText = when {
            state.phase == FocusPhase.RUNNING && state.plannedMs != null ->
                TimeFormatter.formatCountdown(state.currentRemainingMs())
            state.phase == FocusPhase.RUNNING ->
                TimeFormatter.formatStopwatch(state.currentEffectiveMs())
            state.phase == FocusPhase.PAUSED && state.plannedMs != null ->
                TimeFormatter.formatCountdown(state.currentRemainingMs())
            else -> "%02d:00".format(settings.lastCountdownMinutes)
        }
        val subtitle = when (state.phase) {
            FocusPhase.RUNNING -> if (state.isBreakSession) "休息中" else "专注中"
            FocusPhase.PAUSED -> "已暂停"
            else -> "点击开始专注"
        }

        provideContent {
            TimerWidgetContent(displayText, subtitle, state.isActive)
        }
    }

    @Composable
    private fun TimerWidgetContent(timeText: String, subtitle: String, isActive: Boolean) {
        val bg = if (isActive) Color(0xFF3482FF) else Color(0xFFFFFFFF)
        val fg = if (isActive) Color(0xFFFFFFFF) else Color(0xFF1A1A1A)
        val subFg = if (isActive) Color(0xCCFFFFFF) else Color(0xFF808080)
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(bg)
                .cornerRadius(20.dp)
                .padding(16.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "知时",
                style = TextStyle(color = ColorProvider(subFg), fontSize = 12.sp, fontWeight = FontWeight.Medium),
            )
            Spacer(GlanceModifier.height(6.dp))
            Text(
                text = timeText,
                style = TextStyle(color = ColorProvider(fg), fontSize = 28.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(GlanceModifier.height(4.dp))
            Text(
                text = subtitle,
                style = TextStyle(color = ColorProvider(subFg), fontSize = 12.sp),
            )
        }
    }
}

class TimerGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TimerGlanceWidget()
}

class TodayStatsGlanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val ep = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val today = MidnightSplitter.dateStringOf(System.currentTimeMillis())
        val stat = ep.statsDao().getDailyStat(today)
        val settings = ep.prefs().currentSettings()
        val focusMs = stat?.focusMs ?: 0L
        val pomos = stat?.completedPomodoros ?: 0
        val goalMs = settings.dailyGoalMinutes * 60_000L
        val pct = if (goalMs > 0) ((focusMs * 100) / goalMs).toInt().coerceIn(0, 100) else 0

        provideContent {
            TodayStatsWidgetContent(
                durationText = TimeFormatter.formatDurationCompact(focusMs),
                pomos = pomos,
                goalText = "${settings.dailyGoalMinutes}m",
                progressPct = pct,
            )
        }
    }

    @Composable
    private fun TodayStatsWidgetContent(
        durationText: String,
        pomos: Int,
        goalText: String,
        progressPct: Int,
    ) {
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(Color(0xFFFFFFFF))
                .cornerRadius(20.dp)
                .padding(16.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = "今日专注",
                    style = TextStyle(color = ColorProvider(Color(0xFF808080)), fontSize = 12.sp),
                )
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    text = durationText,
                    style = TextStyle(color = ColorProvider(Color(0xFF1A1A1A)), fontSize = 26.sp, fontWeight = FontWeight.Bold),
                )
                Spacer(GlanceModifier.height(2.dp))
                Text(
                    text = "目标 $goalText · 完成 $progressPct%",
                    style = TextStyle(color = ColorProvider(Color(0xFF3482FF)), fontSize = 12.sp),
                )
            }
            Spacer(GlanceModifier.width(12.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$pomos",
                    style = TextStyle(color = ColorProvider(Color(0xFF2BC06A)), fontSize = 28.sp, fontWeight = FontWeight.Bold),
                )
                Text(
                    text = "番茄",
                    style = TextStyle(color = ColorProvider(Color(0xFF808080)), fontSize = 12.sp),
                )
            }
        }
    }
}

class TodayStatsGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayStatsGlanceWidget()
}
