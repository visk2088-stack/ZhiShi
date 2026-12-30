package com.tomatofocus.hyper.core.data.db

import androidx.room.TypeConverter

class Converters {
    @TypeConverter
    fun fromSessionMode(value: SessionMode): String = value.name

    @TypeConverter
    fun toSessionMode(value: String): SessionMode = SessionMode.valueOf(value)

    @TypeConverter
    fun fromSessionStatus(value: SessionStatus): String = value.name

    @TypeConverter
    fun toSessionStatus(value: String): SessionStatus = SessionStatus.valueOf(value)

    @TypeConverter
    fun fromUsageSource(value: UsageSource): String = value.name

    @TypeConverter
    fun toUsageSource(value: String): UsageSource = UsageSource.valueOf(value)
}
