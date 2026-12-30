package com.tomatofocus.hyper.core.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "focus_session",
    indices = [Index("startAt"), Index("tagId"), Index("profileId")]
)
data class FocusSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mode: SessionMode,
    val status: SessionStatus,
    val plannedMs: Long?,
    val startAt: Long,
    val endAt: Long?,
    val effectiveMs: Long,
    val pausedMs: Long,
    val pauseCount: Int,
    val tagId: Long?,
    val profileId: Long?,
    val strict: Boolean,
    val guardEnabled: Boolean,
    val guardDegraded: Boolean = false,
    val cycleId: String? = null,
    val pomodoroIndex: Int? = null,
    val mood: Int? = null,
    val note: String? = null,
    val zoneId: String,
)

@Entity(
    tableName = "session_pause",
    indices = [Index("sessionId")]
)
data class SessionPauseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val pauseAt: Long,
    val resumeAt: Long?,
)

@Entity(
    tableName = "app_usage_segment",
    indices = [Index("sessionId"), Index("packageName"), Index("startAt")]
)
data class AppUsageSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val packageName: String,
    val labelSnapshot: String,
    val startAt: Long,
    val endAt: Long,
    val durationMs: Long,
    val source: UsageSource,
    val allowed: Boolean,
) {
    companion object {
        const val SCREEN_OFF_PACKAGE = "__SCREEN_OFF__"
        const val SCREEN_OFF_LABEL = "息屏"
    }
}

@Entity(
    tableName = "block_event",
    indices = [Index("sessionId"), Index("at")]
)
data class BlockEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val packageName: String,
    val labelSnapshot: String,
    val at: Long,
)

@Entity(tableName = "tag")
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorArgb: Int,
    val sortOrder: Int,
    val archived: Boolean = false,
)

@Entity(tableName = "whitelist_profile")
data class WhitelistProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isDefault: Boolean = false,
)

@Entity(
    tableName = "whitelist_app",
    primaryKeys = ["profileId", "packageName"]
)
data class WhitelistAppEntity(
    val profileId: Long,
    val packageName: String,
    val sortOrder: Int,
)

@Entity(tableName = "daily_stat")
data class DailyStatEntity(
    @PrimaryKey val date: String,
    val focusMs: Long,
    val sessionCount: Int,
    val completedPomodoros: Int,
    val abortedCount: Int,
    val blockCount: Int,
)

@Entity(
    tableName = "daily_app_stat",
    primaryKeys = ["date", "packageName"]
)
data class DailyAppStatEntity(
    val date: String,
    val packageName: String,
    val labelSnapshot: String,
    val durationMs: Long,
    val sessionCount: Int,
)

@Entity(
    tableName = "daily_tag_stat",
    primaryKeys = ["date", "tagId"]
)
data class DailyTagStatEntity(
    val date: String,
    val tagId: Long,
    val focusMs: Long,
)
