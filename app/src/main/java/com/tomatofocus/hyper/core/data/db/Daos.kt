package com.tomatofocus.hyper.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: FocusSessionEntity): Long

    @Update
    suspend fun update(session: FocusSessionEntity)

    @Query("SELECT * FROM focus_session WHERE id = :id")
    suspend fun getById(id: Long): FocusSessionEntity?

    @Query("SELECT * FROM focus_session WHERE id = :id")
    fun observeById(id: Long): Flow<FocusSessionEntity?>

    @Query("SELECT * FROM focus_session WHERE status IN ('RUNNING', 'PAUSED') ORDER BY startAt DESC LIMIT 1")
    suspend fun getActiveSession(): FocusSessionEntity?

    @Query("SELECT * FROM focus_session WHERE startAt >= :from AND startAt < :to ORDER BY startAt DESC")
    fun observeBetween(from: Long, to: Long): Flow<List<FocusSessionEntity>>

    @Query("SELECT * FROM focus_session WHERE startAt < :to AND (endAt IS NULL OR endAt > :from) ORDER BY startAt DESC")
    suspend fun getOverlapping(from: Long, to: Long): List<FocusSessionEntity>

    @Query("SELECT * FROM focus_session ORDER BY startAt ASC")
    suspend fun getAll(): List<FocusSessionEntity>

    @Query("UPDATE focus_session SET guardDegraded = 1 WHERE id = :sessionId")
    suspend fun markGuardDegraded(sessionId: Long)

    @Query("UPDATE focus_session SET tagId = :tagId WHERE id = :sessionId")
    suspend fun updateTag(sessionId: Long, tagId: Long?)

    @Query("UPDATE focus_session SET mood = :mood, tagId = :tagId, note = :note WHERE id = :sessionId")
    suspend fun updateSummary(sessionId: Long, mood: Int?, tagId: Long?, note: String?)

    @Query("UPDATE focus_session SET note = :note WHERE id = :sessionId")
    suspend fun updateNote(sessionId: Long, note: String?)

    @Query("DELETE FROM focus_session WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM focus_session")
    suspend fun deleteAll()

    // Pauses
    @Insert
    suspend fun insertPause(pause: SessionPauseEntity): Long

    @Query("UPDATE session_pause SET resumeAt = :resumeAt WHERE sessionId = :sessionId AND resumeAt IS NULL")
    suspend fun closeOpenPauses(sessionId: Long, resumeAt: Long)

    @Query("SELECT * FROM session_pause WHERE sessionId = :sessionId ORDER BY pauseAt ASC")
    suspend fun getPauses(sessionId: Long): List<SessionPauseEntity>

    @Query("SELECT * FROM session_pause ORDER BY pauseAt ASC")
    suspend fun getAllPauses(): List<SessionPauseEntity>

    @Query("DELETE FROM session_pause WHERE sessionId = :sessionId")
    suspend fun deletePauses(sessionId: Long)

    @Query("DELETE FROM session_pause")
    suspend fun deleteAllPauses()
}

@Dao
interface UsageDao {
    @Insert
    suspend fun insertSegment(segment: AppUsageSegmentEntity): Long

    @Insert
    suspend fun insertSegments(segments: List<AppUsageSegmentEntity>)

    @Query("SELECT * FROM app_usage_segment WHERE sessionId = :sessionId ORDER BY startAt ASC")
    suspend fun getSegmentsForSession(sessionId: Long): List<AppUsageSegmentEntity>

    @Query("SELECT * FROM app_usage_segment WHERE sessionId = :sessionId ORDER BY startAt ASC")
    fun observeSegmentsForSession(sessionId: Long): Flow<List<AppUsageSegmentEntity>>

    @Query("SELECT * FROM app_usage_segment WHERE packageName = :pkg ORDER BY startAt DESC")
    suspend fun getSegmentsForPackage(pkg: String): List<AppUsageSegmentEntity>

    @Query("SELECT * FROM app_usage_segment ORDER BY startAt ASC")
    suspend fun getAllSegments(): List<AppUsageSegmentEntity>

    @Query("DELETE FROM app_usage_segment WHERE sessionId = :sessionId AND packageName = :pkg")
    suspend fun deleteSegmentsForSessionPackage(sessionId: Long, pkg: String)

    @Query("DELETE FROM app_usage_segment WHERE packageName = :pkg")
    suspend fun deleteSegmentsByPackage(pkg: String)

    @Query("DELETE FROM app_usage_segment WHERE packageName IN (:pkgs)")
    suspend fun deleteSegmentsByPackages(pkgs: List<String>)

    @Query("DELETE FROM app_usage_segment WHERE sessionId = :sessionId")
    suspend fun deleteSegmentsForSession(sessionId: Long)

    @Query("DELETE FROM app_usage_segment")
    suspend fun deleteAllSegments()

    // Block events
    @Insert
    suspend fun insertBlockEvent(event: BlockEventEntity): Long

    @Insert
    suspend fun insertBlockEvents(events: List<BlockEventEntity>)

    @Query("SELECT * FROM block_event WHERE sessionId = :sessionId ORDER BY at ASC")
    suspend fun getBlockEventsForSession(sessionId: Long): List<BlockEventEntity>

    @Query("SELECT * FROM block_event WHERE sessionId = :sessionId ORDER BY at ASC")
    fun observeBlockEventsForSession(sessionId: Long): Flow<List<BlockEventEntity>>

    @Query("SELECT * FROM block_event WHERE at >= :from AND at < :to ORDER BY at DESC")
    suspend fun getBlockEventsBetween(from: Long, to: Long): List<BlockEventEntity>

    @Query("SELECT * FROM block_event ORDER BY at ASC")
    suspend fun getAllBlockEvents(): List<BlockEventEntity>

    @Query("DELETE FROM block_event WHERE sessionId = :sessionId")
    suspend fun deleteBlockEventsForSession(sessionId: Long)

    @Query("DELETE FROM block_event WHERE packageName IN (:pkgs)")
    suspend fun deleteBlockEventsByPackages(pkgs: List<String>)

    @Query("DELETE FROM block_event")
    suspend fun deleteAllBlockEvents()
}

@Dao
interface TagDao {
    @Query("SELECT * FROM tag WHERE archived = 0 ORDER BY sortOrder ASC, id ASC")
    fun observeActiveTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tag ORDER BY sortOrder ASC, id ASC")
    fun observeAllTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tag ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllTags(): List<TagEntity>

    @Query("SELECT * FROM tag WHERE id = :id")
    suspend fun getById(id: Long): TagEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(tag: TagEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tags: List<TagEntity>)

    @Update
    suspend fun update(tag: TagEntity)

    @Query("DELETE FROM tag WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT COUNT(*) FROM tag")
    suspend fun count(): Int

    @Query("DELETE FROM tag")
    suspend fun deleteAll()
}

@Dao
interface WhitelistDao {
    @Query("SELECT * FROM whitelist_profile ORDER BY isDefault DESC, id ASC")
    fun observeProfiles(): Flow<List<WhitelistProfileEntity>>

    @Query("SELECT * FROM whitelist_profile ORDER BY isDefault DESC, id ASC")
    suspend fun getAllProfiles(): List<WhitelistProfileEntity>

    @Query("SELECT * FROM whitelist_profile WHERE id = :id")
    suspend fun getProfileById(id: Long): WhitelistProfileEntity?

    @Query("SELECT * FROM whitelist_profile WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefaultProfile(): WhitelistProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: WhitelistProfileEntity): Long

    @Update
    suspend fun updateProfile(profile: WhitelistProfileEntity)

    @Query("UPDATE whitelist_profile SET isDefault = CASE WHEN id = :profileId THEN 1 ELSE 0 END")
    suspend fun setDefaultProfile(profileId: Long)

    @Query("DELETE FROM whitelist_profile WHERE id = :id")
    suspend fun deleteProfile(id: Long)

    @Query("SELECT * FROM whitelist_app WHERE profileId = :profileId ORDER BY sortOrder ASC")
    fun observeApps(profileId: Long): Flow<List<WhitelistAppEntity>>

    @Query("SELECT * FROM whitelist_app WHERE profileId = :profileId ORDER BY sortOrder ASC")
    suspend fun getApps(profileId: Long): List<WhitelistAppEntity>

    @Query("SELECT * FROM whitelist_app ORDER BY profileId ASC, sortOrder ASC")
    fun observeAllApps(): Flow<List<WhitelistAppEntity>>

    @Query("SELECT * FROM whitelist_app ORDER BY profileId ASC, sortOrder ASC")
    suspend fun getAllApps(): List<WhitelistAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertApps(apps: List<WhitelistAppEntity>)

    @Query("DELETE FROM whitelist_app WHERE profileId = :profileId")
    suspend fun clearApps(profileId: Long)

    @Query("DELETE FROM whitelist_app WHERE packageName = :pkg")
    suspend fun removePackageEverywhere(pkg: String)

    @Query("SELECT COUNT(*) FROM whitelist_profile")
    suspend fun countProfiles(): Int

    @Query("DELETE FROM whitelist_app")
    suspend fun deleteAllApps()

    @Query("DELETE FROM whitelist_profile")
    suspend fun deleteAllProfiles()
}

@Dao
interface StatsDao {
    // DailyStat
    @Query("SELECT * FROM daily_stat WHERE date = :date")
    fun observeDailyStat(date: String): Flow<DailyStatEntity?>

    @Query("SELECT * FROM daily_stat WHERE date = :date")
    suspend fun getDailyStat(date: String): DailyStatEntity?

    @Query("SELECT * FROM daily_stat WHERE date BETWEEN :from AND :to ORDER BY date ASC")
    fun observeDailyStats(from: String, to: String): Flow<List<DailyStatEntity>>

    @Query("SELECT * FROM daily_stat WHERE date BETWEEN :from AND :to ORDER BY date ASC")
    suspend fun getDailyStats(from: String, to: String): List<DailyStatEntity>

    @Query("SELECT * FROM daily_stat ORDER BY date ASC")
    suspend fun getAllDailyStats(): List<DailyStatEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyStats(items: List<DailyStatEntity>)

    @Query("DELETE FROM daily_stat")
    suspend fun clearDailyStats()

    // DailyAppStat
    @Query("SELECT * FROM daily_app_stat WHERE date BETWEEN :from AND :to ORDER BY durationMs DESC")
    fun observeDailyAppStats(from: String, to: String): Flow<List<DailyAppStatEntity>>

    @Query("SELECT * FROM daily_app_stat WHERE date BETWEEN :from AND :to ORDER BY durationMs DESC")
    suspend fun getDailyAppStats(from: String, to: String): List<DailyAppStatEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyAppStats(items: List<DailyAppStatEntity>)

    @Query("DELETE FROM daily_app_stat")
    suspend fun clearDailyAppStats()

    // DailyTagStat
    @Query("SELECT * FROM daily_tag_stat WHERE date BETWEEN :from AND :to")
    fun observeDailyTagStats(from: String, to: String): Flow<List<DailyTagStatEntity>>

    @Query("SELECT * FROM daily_tag_stat WHERE date BETWEEN :from AND :to")
    suspend fun getDailyTagStats(from: String, to: String): List<DailyTagStatEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyTagStats(items: List<DailyTagStatEntity>)

    @Query("DELETE FROM daily_tag_stat")
    suspend fun clearDailyTagStats()
}
