package com.tomatofocus.hyper.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        FocusSessionEntity::class,
        SessionPauseEntity::class,
        AppUsageSegmentEntity::class,
        BlockEventEntity::class,
        TagEntity::class,
        WhitelistProfileEntity::class,
        WhitelistAppEntity::class,
        DailyStatEntity::class,
        DailyAppStatEntity::class,
        DailyTagStatEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class TomatoDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun usageDao(): UsageDao
    abstract fun tagDao(): TagDao
    abstract fun whitelistDao(): WhitelistDao
    abstract fun statsDao(): StatsDao
}
