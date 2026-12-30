package com.tomatofocus.hyper.feature.focus

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tomatofocus.hyper.core.data.db.BlockEventEntity
import com.tomatofocus.hyper.core.data.db.DailyStatEntity
import com.tomatofocus.hyper.core.data.db.SessionDao
import com.tomatofocus.hyper.core.data.db.StatsDao
import com.tomatofocus.hyper.core.data.db.TagDao
import com.tomatofocus.hyper.core.data.db.TagEntity
import com.tomatofocus.hyper.core.data.db.UsageDao
import com.tomatofocus.hyper.core.data.db.WhitelistAppEntity
import com.tomatofocus.hyper.core.data.db.WhitelistDao
import com.tomatofocus.hyper.core.data.db.WhitelistProfileEntity
import com.tomatofocus.hyper.core.data.db.AppUsageSegmentEntity
import com.tomatofocus.hyper.core.data.prefs.UserPreferencesRepository
import com.tomatofocus.hyper.core.data.prefs.UserSettings
import com.tomatofocus.hyper.core.hyperos.PermissionChecker
import com.tomatofocus.hyper.core.hyperos.PermissionStatusSnapshot
import com.tomatofocus.hyper.core.util.AppCatalogRepository
import com.tomatofocus.hyper.core.util.MidnightSplitter
import com.tomatofocus.hyper.engine.FocusEngine
import com.tomatofocus.hyper.engine.FocusState
import com.tomatofocus.hyper.guard.GuardAccessibilityService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SummaryAppRow(
    val packageName: String,
    val label: String,
    val durationMs: Long,
)

@HiltViewModel
class FocusViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val focusEngine: FocusEngine,
    private val prefs: UserPreferencesRepository,
    private val tagDao: TagDao,
    private val whitelistDao: WhitelistDao,
    private val statsDao: StatsDao,
    private val sessionDao: SessionDao,
    private val usageDao: UsageDao,
    val appCatalog: AppCatalogRepository,
) : ViewModel() {

    val focusState: StateFlow<FocusState> = focusEngine.state

    val settings: StateFlow<UserSettings> = prefs.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val tags: StateFlow<List<TagEntity>> = tagDao.observeActiveTags()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val profiles: StateFlow<List<WhitelistProfileEntity>> = whitelistDao.observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allProfileApps: StateFlow<List<WhitelistAppEntity>> = whitelistDao.observeAllApps()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val todayDate = MidnightSplitter.dateStringOf(System.currentTimeMillis())
    val todayStat: StateFlow<DailyStatEntity?> = statsDao.observeDailyStat(todayDate)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val accessibilityOnline: StateFlow<Boolean> = GuardAccessibilityService.isOnline

    private val _permissions = MutableStateFlow(PermissionChecker.check(context, UserSettings()))
    val permissions: StateFlow<PermissionStatusSnapshot> = _permissions

    private val _summaryApps = MutableStateFlow<List<SummaryAppRow>>(emptyList())
    val summaryApps: StateFlow<List<SummaryAppRow>> = _summaryApps

    private val _summaryBlocks = MutableStateFlow<List<BlockEventEntity>>(emptyList())
    val summaryBlocks: StateFlow<List<BlockEventEntity>> = _summaryBlocks

    private val _selectedModeIndex = MutableStateFlow(0) // 0=倒计时, 1=正计时
    val selectedModeIndex: StateFlow<Int> = _selectedModeIndex

    private val _strictModeToggle = MutableStateFlow(false)
    val strictModeToggle: StateFlow<Boolean> = _strictModeToggle

    private val _pendingStartAfterA11y = MutableStateFlow(false)
    val pendingStartAfterA11y: StateFlow<Boolean> = _pendingStartAfterA11y

    private val _showA11yPermissionDialog = MutableStateFlow(false)
    val showA11yPermissionDialog: StateFlow<Boolean> = _showA11yPermissionDialog

    val activeProfileApps: StateFlow<List<String>> = combine(settings, allProfileApps) { s, apps ->
        apps.filter { it.profileId == s.activeProfileId }.sortedBy { it.sortOrder }.map { it.packageName }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            val s = prefs.currentSettings()
            _strictModeToggle.value = s.defaultStrictMode
            refreshPermissions()
        }
        viewModelScope.launch {
            focusState.collect { st ->
                val sid = st.sessionId
                if (st.phase == com.tomatofocus.hyper.engine.FocusPhase.SUMMARY && sid != null) {
                    loadSummaryDetails(sid)
                }
            }
        }
    }

    fun refreshPermissions() {
        viewModelScope.launch {
            val s = prefs.currentSettings()
            val perm = PermissionChecker.check(context, s)
            _permissions.value = perm
            if (_pendingStartAfterA11y.value && perm.accessibilityEnabled) {
                _pendingStartAfterA11y.value = false
                _showA11yPermissionDialog.value = false
                startFocusInternal(guardEnabled = true)
            }
        }
    }

    fun setPendingStartAfterA11y(pending: Boolean) {
        _pendingStartAfterA11y.value = pending
    }

    fun dismissA11yPermissionDialog() {
        _showA11yPermissionDialog.value = false
    }

    fun setModeIndex(index: Int) {
        _selectedModeIndex.value = index
    }

    fun setStrictToggle(enabled: Boolean) {
        _strictModeToggle.value = enabled
    }

    fun selectPresetMinutes(minutes: Int) {
        viewModelScope.launch { prefs.updateLastCountdownMinutes(minutes) }
    }

    fun selectTag(tagId: Long?) {
        viewModelScope.launch { prefs.updateActiveTagId(tagId) }
    }

    fun selectProfile(profileId: Long) {
        viewModelScope.launch { prefs.updateActiveProfileId(profileId) }
    }

    fun addTag(name: String, colorArgb: Int) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val order = tags.value.size
            val id = tagDao.insert(TagEntity(name = trimmed, colorArgb = colorArgb, sortOrder = order))
            prefs.updateActiveTagId(id)
        }
    }

    fun deleteTag(tag: TagEntity) {
        viewModelScope.launch {
            tagDao.update(tag.copy(archived = true))
            if (settings.value.activeTagId == tag.id) {
                prefs.updateActiveTagId(null)
            }
        }
    }

    fun startFocus(onBatteryHintNeeded: () -> Unit = {}) {
        viewModelScope.launch {
            val s = prefs.currentSettings()
            val perm = PermissionChecker.check(context, s)
            _permissions.value = perm
            val mode = _selectedModeIndex.value
            val needsGuard = (mode == 0) || (mode == 1 && s.stopwatchGuardEnabled)
            if (needsGuard && !perm.accessibilityEnabled) {
                _showA11yPermissionDialog.value = true
                return@launch
            }
            // Do NOT auto-launch battery settings (PowerDetailActivity / 安全服务) when starting focus;
            // battery optimization is configured inside Settings -> Permission Center.
            startFocusInternal(guardEnabled = needsGuard)
        }
    }

    fun startFocusTimerOnly() {
        _showA11yPermissionDialog.value = false
        _pendingStartAfterA11y.value = false
        viewModelScope.launch {
            startFocusInternal(guardEnabled = false)
        }
    }

    private suspend fun startFocusInternal(guardEnabled: Boolean) {
        val s = prefs.currentSettings()
        if (_selectedModeIndex.value == 0) {
            focusEngine.startCountdown(
                minutes = s.lastCountdownMinutes,
                strict = _strictModeToggle.value,
                profileId = s.activeProfileId,
                tagId = s.activeTagId,
                guardEnabled = guardEnabled,
            )
        } else {
            focusEngine.startStopwatch(
                guardEnabled = guardEnabled,
                profileId = s.activeProfileId,
                tagId = s.activeTagId,
            )
        }
    }

    fun startQuick25() {
        viewModelScope.launch {
            val s = prefs.currentSettings()
            val hasA11y = PermissionChecker.check(context, s).accessibilityEnabled
            focusEngine.startCountdown(25, s.defaultStrictMode && hasA11y, s.activeProfileId, s.activeTagId, guardEnabled = hasA11y)
        }
    }

    fun startQuickStopwatch() {
        viewModelScope.launch {
            val s = prefs.currentSettings()
            focusEngine.startStopwatch(s.stopwatchGuardEnabled, s.activeProfileId, s.activeTagId)
        }
    }

    fun pause() { viewModelScope.launch { focusEngine.pause() } }
    fun resume() { viewModelScope.launch { focusEngine.resume() } }
    fun abandon() { viewModelScope.launch { focusEngine.abandon() } }
    fun finishStopwatch(saveIfShort: Boolean) { viewModelScope.launch { focusEngine.finishStopwatch(saveIfShort) } }
    fun emergencyExit() { viewModelScope.launch { focusEngine.emergencyExit() } }

    fun completeSummary(mood: Int?, tagId: Long?, note: String?) {
        viewModelScope.launch { focusEngine.completeSummary(mood, tagId, note) }
    }

    fun startBreakFromSummary(mood: Int?, tagId: Long?, note: String?) {
        viewModelScope.launch {
            focusState.value.sessionId?.let { sid ->
                sessionDao.updateSummary(sid, mood, tagId, note?.takeIf { it.isNotBlank() })
            }
            focusEngine.startBreakFromSummary()
        }
    }

    fun remainingEmergencyExitsToday(): Int {
        val s = settings.value
        val today = MidnightSplitter.dateStringOf(System.currentTimeMillis())
        val used = if (s.emergencyExitDate == today) s.emergencyExitCount else 0
        return (s.maxEmergencyExitsPerDay - used).coerceAtLeast(0)
    }

    private suspend fun loadSummaryDetails(sessionId: Long) {
        val segs = usageDao.getSegmentsForSession(sessionId).filter { it.packageName != context.packageName }
        val grouped = segs.groupBy { it.packageName }.map { (pkg, list) ->
            val label = if (pkg == AppUsageSegmentEntity.SCREEN_OFF_PACKAGE) {
                "息屏"
            } else {
                list.last().labelSnapshot.ifBlank { appCatalog.getAppLabel(pkg) }
            }
            SummaryAppRow(pkg, label, list.sumOf { it.durationMs })
        }.sortedByDescending { it.durationMs }
        _summaryApps.value = grouped
        _summaryBlocks.value = usageDao.getBlockEventsForSession(sessionId)
    }
}
