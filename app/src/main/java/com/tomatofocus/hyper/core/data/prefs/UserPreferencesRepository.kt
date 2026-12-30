package com.tomatofocus.hyper.core.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tomatofocus.hyper.core.data.db.SessionMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.tomatoDataStore: DataStore<Preferences> by preferencesDataStore(name = "tomato_focus_prefs")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class RefreshRateMode(val targetHz: Float, val displayName: String) {
    AUTO(0f, "智能自适应 (60–120Hz / LTPO)"),
    HZ_120(120f, "120Hz 极致丝滑"),
    HZ_90(90f, "90Hz 均衡流畅"),
    HZ_60(60f, "60Hz 标准省电"),
}

data class UserSettings(
    val lastCountdownMinutes: Int = 25,
    val focusMinutes: Int = 25,
    val shortBreakMinutes: Int = 5,
    val longBreakMinutes: Int = 15,
    val longBreakInterval: Int = 4,
    val pomodoroCycleEnabled: Boolean = true,
    val autoStartBreak: Boolean = true,
    val autoStartNextFocus: Boolean = false,
    val maxPauseCount: Int = 3,
    val maxPauseMinutes: Int = 10,
    val dailyGoalMinutes: Int = 60,
    val stopwatchGuardEnabled: Boolean = false,
    val defaultStrictMode: Boolean = false,
    val maxEmergencyExitsPerDay: Int = 3,
    val emergencyExitDate: String = "",
    val emergencyExitCount: Int = 0,
    val vibrationEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val soundChoice: Int = 0, // 0=系统默认, 1=清脆, 2=柔和
    val oneMinuteWarning: Boolean = true,
    val autoDndEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val refreshRateMode: RefreshRateMode = RefreshRateMode.AUTO,
    val dynamicBackground: Boolean = true,
    val keepScreenOn: Boolean = false,
    val digitFlipAnimation: Boolean = true,
    val activeProfileId: Long = 1L,
    val activeTagId: Long? = null,
    val onboardingDone: Boolean = false,
    val dailySummaryNotify: Boolean = false,
    // Manual checks for HyperOS settings that cannot be queried reliably
    val autoStartConfirmed: Boolean = false,
    val batteryUnrestrictedConfirmed: Boolean = false,
    val recentsLockedConfirmed: Boolean = false,
    val restrictedSettingsConfirmed: Boolean = false,
)

@Serializable
data class ActiveSessionSnapshot(
    val sessionId: Long,
    val mode: SessionMode,
    val plannedMs: Long? = null,
    val startWallMs: Long,
    val elapsedBaseRealtimeMs: Long,
    val accumulatedMs: Long,
    val isPaused: Boolean,
    val pauseStartedWallMs: Long? = null,
    val pauseStartedRealtimeMs: Long? = null,
    val pausedAccumulatedMs: Long = 0L,
    val pauseCount: Int = 0,
    val lastHeartbeatWallMs: Long,
    val lastHeartbeatRealtimeMs: Long,
    val cycleId: String? = null,
    val pomodoroIndex: Int = 1,
    val strict: Boolean = false,
    val guardEnabled: Boolean = false,
    val profileId: Long? = null,
    val tagId: Long? = null,
    val savedDndFilter: Int? = null,
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val LAST_COUNTDOWN = intPreferencesKey("last_countdown_minutes")
        val FOCUS_MIN = intPreferencesKey("focus_minutes")
        val SHORT_BREAK_MIN = intPreferencesKey("short_break_minutes")
        val LONG_BREAK_MIN = intPreferencesKey("long_break_minutes")
        val LONG_BREAK_INTERVAL = intPreferencesKey("long_break_interval")
        val CYCLE_ENABLED = booleanPreferencesKey("pomodoro_cycle_enabled")
        val AUTO_START_BREAK = booleanPreferencesKey("auto_start_break")
        val AUTO_START_NEXT = booleanPreferencesKey("auto_start_next_focus")
        val MAX_PAUSE_COUNT = intPreferencesKey("max_pause_count")
        val MAX_PAUSE_MINUTES = intPreferencesKey("max_pause_minutes")
        val DAILY_GOAL_MINUTES = intPreferencesKey("daily_goal_minutes")
        val STOPWATCH_GUARD = booleanPreferencesKey("stopwatch_guard_enabled")
        val DEFAULT_STRICT = booleanPreferencesKey("default_strict_mode")
        val MAX_EMERGENCY = intPreferencesKey("max_emergency_exits_per_day")
        val EMERGENCY_DATE = stringPreferencesKey("emergency_exit_date")
        val EMERGENCY_COUNT = intPreferencesKey("emergency_exit_count")
        val VIBRATION = booleanPreferencesKey("vibration_enabled")
        val SOUND = booleanPreferencesKey("sound_enabled")
        val SOUND_CHOICE = intPreferencesKey("sound_choice")
        val ONE_MIN_WARN = booleanPreferencesKey("one_minute_warning")
        val AUTO_DND = booleanPreferencesKey("auto_dnd_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val REFRESH_RATE_MODE = stringPreferencesKey("refresh_rate_mode")
        val DYNAMIC_BG = booleanPreferencesKey("dynamic_background")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val DIGIT_FLIP = booleanPreferencesKey("digit_flip_animation")
        val ACTIVE_PROFILE_ID = longPreferencesKey("active_profile_id")
        val ACTIVE_TAG_ID = longPreferencesKey("active_tag_id")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val DAILY_SUMMARY_NOTIFY = booleanPreferencesKey("daily_summary_notify")
        val AUTOSTART_CONFIRMED = booleanPreferencesKey("autostart_confirmed")
        val BATTERY_CONFIRMED = booleanPreferencesKey("battery_unrestricted_confirmed")
        val RECENTS_CONFIRMED = booleanPreferencesKey("recents_locked_confirmed")
        val RESTRICTED_CONFIRMED = booleanPreferencesKey("restricted_settings_confirmed")
        val ACTIVE_SNAPSHOT = stringPreferencesKey("active_session_snapshot_json")
        val LAST_CYCLE_INDEX = intPreferencesKey("last_cycle_index")
    }

    val settings: Flow<UserSettings> = context.tomatoDataStore.data.map { p ->
        UserSettings(
            lastCountdownMinutes = p[Keys.LAST_COUNTDOWN] ?: 25,
            focusMinutes = p[Keys.FOCUS_MIN] ?: 25,
            shortBreakMinutes = p[Keys.SHORT_BREAK_MIN] ?: 5,
            longBreakMinutes = p[Keys.LONG_BREAK_MIN] ?: 15,
            longBreakInterval = p[Keys.LONG_BREAK_INTERVAL] ?: 4,
            pomodoroCycleEnabled = p[Keys.CYCLE_ENABLED] ?: true,
            autoStartBreak = p[Keys.AUTO_START_BREAK] ?: true,
            autoStartNextFocus = p[Keys.AUTO_START_NEXT] ?: false,
            maxPauseCount = p[Keys.MAX_PAUSE_COUNT] ?: 3,
            maxPauseMinutes = p[Keys.MAX_PAUSE_MINUTES] ?: 10,
            dailyGoalMinutes = p[Keys.DAILY_GOAL_MINUTES] ?: 60,
            stopwatchGuardEnabled = p[Keys.STOPWATCH_GUARD] ?: false,
            defaultStrictMode = p[Keys.DEFAULT_STRICT] ?: false,
            maxEmergencyExitsPerDay = p[Keys.MAX_EMERGENCY] ?: 3,
            emergencyExitDate = p[Keys.EMERGENCY_DATE] ?: "",
            emergencyExitCount = p[Keys.EMERGENCY_COUNT] ?: 0,
            vibrationEnabled = p[Keys.VIBRATION] ?: true,
            soundEnabled = p[Keys.SOUND] ?: true,
            soundChoice = p[Keys.SOUND_CHOICE] ?: 0,
            oneMinuteWarning = p[Keys.ONE_MIN_WARN] ?: true,
            autoDndEnabled = p[Keys.AUTO_DND] ?: false,
            themeMode = p[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            refreshRateMode = p[Keys.REFRESH_RATE_MODE]?.let { runCatching { RefreshRateMode.valueOf(it) }.getOrNull() } ?: RefreshRateMode.AUTO,
            dynamicBackground = p[Keys.DYNAMIC_BG] ?: true,
            keepScreenOn = p[Keys.KEEP_SCREEN_ON] ?: false,
            digitFlipAnimation = p[Keys.DIGIT_FLIP] ?: true,
            activeProfileId = p[Keys.ACTIVE_PROFILE_ID] ?: 1L,
            activeTagId = p[Keys.ACTIVE_TAG_ID]?.takeIf { it > 0L },
            onboardingDone = p[Keys.ONBOARDING_DONE] ?: false,
            dailySummaryNotify = p[Keys.DAILY_SUMMARY_NOTIFY] ?: false,
            autoStartConfirmed = p[Keys.AUTOSTART_CONFIRMED] ?: false,
            batteryUnrestrictedConfirmed = p[Keys.BATTERY_CONFIRMED] ?: false,
            recentsLockedConfirmed = p[Keys.RECENTS_CONFIRMED] ?: false,
            restrictedSettingsConfirmed = p[Keys.RESTRICTED_CONFIRMED] ?: false,
        )
    }

    suspend fun currentSettings(): UserSettings = settings.first()

    suspend fun updateLastCountdownMinutes(minutes: Int) = edit {
        it[Keys.LAST_COUNTDOWN] = minutes.coerceIn(1, 180)
    }

    suspend fun updatePomodoroCycle(
        enabled: Boolean? = null,
        focusMinutes: Int? = null,
        shortBreakMinutes: Int? = null,
        longBreakMinutes: Int? = null,
        longBreakInterval: Int? = null,
        autoStartBreak: Boolean? = null,
        autoStartNextFocus: Boolean? = null,
    ) = edit { p ->
        enabled?.let { p[Keys.CYCLE_ENABLED] = it }
        focusMinutes?.let { p[Keys.FOCUS_MIN] = it.coerceIn(1, 180) }
        shortBreakMinutes?.let { p[Keys.SHORT_BREAK_MIN] = it.coerceIn(1, 60) }
        longBreakMinutes?.let { p[Keys.LONG_BREAK_MIN] = it.coerceIn(1, 90) }
        longBreakInterval?.let { p[Keys.LONG_BREAK_INTERVAL] = it.coerceIn(2, 10) }
        autoStartBreak?.let { p[Keys.AUTO_START_BREAK] = it }
        autoStartNextFocus?.let { p[Keys.AUTO_START_NEXT] = it }
    }

    suspend fun updatePauseLimits(maxCount: Int, maxMinutes: Int) = edit {
        it[Keys.MAX_PAUSE_COUNT] = maxCount.coerceIn(0, 10)
        it[Keys.MAX_PAUSE_MINUTES] = maxMinutes.coerceIn(1, 30)
    }

    suspend fun updateDailyGoalMinutes(minutes: Int) = edit {
        it[Keys.DAILY_GOAL_MINUTES] = minutes.coerceIn(10, 600)
    }

    suspend fun updateStopwatchGuard(enabled: Boolean) = edit { it[Keys.STOPWATCH_GUARD] = enabled }
    suspend fun updateDefaultStrict(enabled: Boolean) = edit { it[Keys.DEFAULT_STRICT] = enabled }
    suspend fun updateMaxEmergencyExits(count: Int) = edit { it[Keys.MAX_EMERGENCY] = count.coerceIn(1, 10) }

    suspend fun recordEmergencyExit(dateStr: String): Int {
        var newCount = 1
        edit { p ->
            val currentDate = p[Keys.EMERGENCY_DATE] ?: ""
            newCount = if (currentDate == dateStr) (p[Keys.EMERGENCY_COUNT] ?: 0) + 1 else 1
            p[Keys.EMERGENCY_DATE] = dateStr
            p[Keys.EMERGENCY_COUNT] = newCount
        }
        return newCount
    }

    suspend fun updateReminders(
        vibration: Boolean? = null,
        sound: Boolean? = null,
        soundChoice: Int? = null,
        oneMinuteWarning: Boolean? = null,
        autoDnd: Boolean? = null,
        dailySummary: Boolean? = null,
    ) = edit { p ->
        vibration?.let { p[Keys.VIBRATION] = it }
        sound?.let { p[Keys.SOUND] = it }
        soundChoice?.let { p[Keys.SOUND_CHOICE] = it }
        oneMinuteWarning?.let { p[Keys.ONE_MIN_WARN] = it }
        autoDnd?.let { p[Keys.AUTO_DND] = it }
        dailySummary?.let { p[Keys.DAILY_SUMMARY_NOTIFY] = it }
    }

    suspend fun updateAppearance(
        themeMode: ThemeMode? = null,
        refreshRateMode: RefreshRateMode? = null,
        dynamicBg: Boolean? = null,
        keepScreenOn: Boolean? = null,
        digitFlip: Boolean? = null,
    ) = edit { p ->
        themeMode?.let { p[Keys.THEME_MODE] = it.name }
        refreshRateMode?.let { p[Keys.REFRESH_RATE_MODE] = it.name }
        dynamicBg?.let { p[Keys.DYNAMIC_BG] = it }
        keepScreenOn?.let { p[Keys.KEEP_SCREEN_ON] = it }
        digitFlip?.let { p[Keys.DIGIT_FLIP] = it }
    }

    suspend fun updateActiveProfileId(profileId: Long) = edit { it[Keys.ACTIVE_PROFILE_ID] = profileId }
    suspend fun updateActiveTagId(tagId: Long?) = edit { it[Keys.ACTIVE_TAG_ID] = tagId ?: -1L }
    suspend fun setOnboardingDone(done: Boolean) = edit { it[Keys.ONBOARDING_DONE] = done }

    suspend fun setAutoStartConfirmed(confirmed: Boolean) = edit { it[Keys.AUTOSTART_CONFIRMED] = confirmed }
    suspend fun setBatteryUnrestrictedConfirmed(confirmed: Boolean) = edit { it[Keys.BATTERY_CONFIRMED] = confirmed }
    suspend fun setRecentsLockedConfirmed(confirmed: Boolean) = edit { it[Keys.RECENTS_CONFIRMED] = confirmed }
    suspend fun setRestrictedSettingsConfirmed(confirmed: Boolean) = edit { it[Keys.RESTRICTED_CONFIRMED] = confirmed }

    suspend fun saveSnapshot(snapshot: ActiveSessionSnapshot?) = edit { p ->
        if (snapshot == null) {
            p.remove(Keys.ACTIVE_SNAPSHOT)
        } else {
            p[Keys.ACTIVE_SNAPSHOT] = json.encodeToString(snapshot)
        }
    }

    suspend fun getSnapshot(): ActiveSessionSnapshot? {
        val raw = context.tomatoDataStore.data.first()[Keys.ACTIVE_SNAPSHOT] ?: return null
        return runCatching { json.decodeFromString<ActiveSessionSnapshot>(raw) }.getOrNull()
    }

    suspend fun saveLastCycleIndex(index: Int) = edit { it[Keys.LAST_CYCLE_INDEX] = index }
    suspend fun getLastCycleIndex(): Int = context.tomatoDataStore.data.first()[Keys.LAST_CYCLE_INDEX] ?: 1

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.tomatoDataStore.edit(block)
    }
}
