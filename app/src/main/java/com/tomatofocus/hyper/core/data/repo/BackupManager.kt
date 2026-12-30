package com.tomatofocus.hyper.core.data.repo

import android.content.Context
import android.net.Uri
import com.tomatofocus.hyper.core.data.db.AppUsageSegmentEntity
import com.tomatofocus.hyper.core.data.db.BlockEventEntity
import com.tomatofocus.hyper.core.data.db.FocusSessionEntity
import com.tomatofocus.hyper.core.data.db.SessionDao
import com.tomatofocus.hyper.core.data.db.SessionMode
import com.tomatofocus.hyper.core.data.db.SessionPauseEntity
import com.tomatofocus.hyper.core.data.db.SessionStatus
import com.tomatofocus.hyper.core.data.db.TagDao
import com.tomatofocus.hyper.core.data.db.TagEntity
import com.tomatofocus.hyper.core.data.db.UsageDao
import com.tomatofocus.hyper.core.data.db.UsageSource
import com.tomatofocus.hyper.core.data.db.WhitelistAppEntity
import com.tomatofocus.hyper.core.data.db.WhitelistDao
import com.tomatofocus.hyper.core.data.db.WhitelistProfileEntity
import com.tomatofocus.hyper.stats.StatsAggregator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class BackupPayload(
    val schemaVersion: Int = 1,
    val exportedAt: Long,
    val tags: List<BackupTag>,
    val profiles: List<BackupProfile>,
    val profileApps: List<BackupProfileApp>,
    val sessions: List<BackupSession>,
    val pauses: List<BackupPause>,
    val segments: List<BackupSegment>,
    val blocks: List<BackupBlock>,
)

@Serializable data class BackupTag(val id: Long, val name: String, val colorArgb: Int, val sortOrder: Int, val archived: Boolean)
@Serializable data class BackupProfile(val id: Long, val name: String, val isDefault: Boolean)
@Serializable data class BackupProfileApp(val profileId: Long, val packageName: String, val sortOrder: Int)
@Serializable data class BackupSession(
    val id: Long,
    val mode: String,
    val status: String,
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
    val guardDegraded: Boolean,
    val cycleId: String?,
    val pomodoroIndex: Int?,
    val mood: Int?,
    val note: String?,
    val zoneId: String,
)
@Serializable data class BackupPause(val id: Long, val sessionId: Long, val pauseAt: Long, val resumeAt: Long?)
@Serializable data class BackupSegment(
    val id: Long,
    val sessionId: Long,
    val packageName: String,
    val labelSnapshot: String,
    val startAt: Long,
    val endAt: Long,
    val durationMs: Long,
    val source: String,
    val allowed: Boolean,
)
@Serializable data class BackupBlock(val id: Long, val sessionId: Long, val packageName: String, val labelSnapshot: String, val at: Long)

@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionDao: SessionDao,
    private val usageDao: UsageDao,
    private val tagDao: TagDao,
    private val whitelistDao: WhitelistDao,
    private val statsAggregator: StatsAggregator,
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    suspend fun exportJsonToUri(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = BackupPayload(
                exportedAt = System.currentTimeMillis(),
                tags = tagDao.getAllTags().map { BackupTag(it.id, it.name, it.colorArgb, it.sortOrder, it.archived) },
                profiles = whitelistDao.getAllProfiles().map { BackupProfile(it.id, it.name, it.isDefault) },
                profileApps = whitelistDao.getAllApps().map { BackupProfileApp(it.profileId, it.packageName, it.sortOrder) },
                sessions = sessionDao.getAll().map {
                    BackupSession(
                        it.id, it.mode.name, it.status.name, it.plannedMs, it.startAt, it.endAt,
                        it.effectiveMs, it.pausedMs, it.pauseCount, it.tagId, it.profileId,
                        it.strict, it.guardEnabled, it.guardDegraded, it.cycleId, it.pomodoroIndex,
                        it.mood, it.note, it.zoneId
                    )
                },
                pauses = sessionDao.getAllPauses().map { BackupPause(it.id, it.sessionId, it.pauseAt, it.resumeAt) },
                segments = usageDao.getAllSegments().map {
                    BackupSegment(it.id, it.sessionId, it.packageName, it.labelSnapshot, it.startAt, it.endAt, it.durationMs, it.source.name, it.allowed)
                },
                blocks = usageDao.getAllBlockEvents().map { BackupBlock(it.id, it.sessionId, it.packageName, it.labelSnapshot, it.at) },
            )
            val text = json.encodeToString(payload)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
            } ?: error("无法打开输出文件")
            payload.sessions.size
        }
    }

    suspend fun importJsonFromUri(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                input.readBytes().toString(Charsets.UTF_8)
            } ?: error("无法读取备份文件")
            val payload = json.decodeFromString<BackupPayload>(raw)

            usageDao.deleteAllBlockEvents()
            usageDao.deleteAllSegments()
            sessionDao.deleteAllPauses()
            sessionDao.deleteAll()
            whitelistDao.deleteAllApps()
            whitelistDao.deleteAllProfiles()
            tagDao.deleteAll()

            tagDao.insertAll(payload.tags.map { TagEntity(it.id, it.name, it.colorArgb, it.sortOrder, it.archived) })
            payload.profiles.forEach { whitelistDao.insertProfile(WhitelistProfileEntity(it.id, it.name, it.isDefault)) }
            whitelistDao.insertApps(payload.profileApps.map { WhitelistAppEntity(it.profileId, it.packageName, it.sortOrder) })
            payload.sessions.forEach {
                sessionDao.insert(
                    FocusSessionEntity(
                        it.id, SessionMode.valueOf(it.mode), SessionStatus.valueOf(it.status),
                        it.plannedMs, it.startAt, it.endAt, it.effectiveMs, it.pausedMs,
                        it.pauseCount, it.tagId, it.profileId, it.strict, it.guardEnabled,
                        it.guardDegraded, it.cycleId, it.pomodoroIndex, it.mood, it.note, it.zoneId
                    )
                )
            }
            payload.pauses.forEach { sessionDao.insertPause(SessionPauseEntity(it.id, it.sessionId, it.pauseAt, it.resumeAt)) }
            usageDao.insertSegments(payload.segments.map {
                AppUsageSegmentEntity(it.id, it.sessionId, it.packageName, it.labelSnapshot, it.startAt, it.endAt, it.durationMs, UsageSource.valueOf(it.source), it.allowed)
            })
            usageDao.insertBlockEvents(payload.blocks.map { BlockEventEntity(it.id, it.sessionId, it.packageName, it.labelSnapshot, it.at) })
            statsAggregator.rebuildAllStats()
            payload.sessions.size
        }
    }

    suspend fun exportCsvToUri(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val sessions = sessionDao.getAll()
            val tags = tagDao.getAllTags().associateBy { it.id }
            val sb = StringBuilder()
            sb.appendLine("id,mode,status,startAt,endAt,effectiveMinutes,pausedMinutes,pauseCount,tag,strict,guardDegraded,mood,note")
            for (s in sessions) {
                val tagName = s.tagId?.let { tags[it]?.name }.orEmpty().replace(",", " ")
                val note = s.note.orEmpty().replace(",", " ").replace("\n", " ")
                sb.appendLine(
                    "${s.id},${s.mode},${s.status},${s.startAt},${s.endAt ?: ""},${s.effectiveMs / 60000},${s.pausedMs / 60000},${s.pauseCount},$tagName,${s.strict},${s.guardDegraded},${s.mood ?: ""},$note"
                )
            }
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())) // UTF-8 BOM for Excel
                out.write(sb.toString().toByteArray(Charsets.UTF_8))
            } ?: error("无法打开输出文件")
            sessions.size
        }
    }

    suspend fun clearAllRecords() = withContext(Dispatchers.IO) {
        usageDao.deleteAllBlockEvents()
        usageDao.deleteAllSegments()
        sessionDao.deleteAllPauses()
        sessionDao.deleteAll()
        statsAggregator.rebuildAllStats()
    }
}
