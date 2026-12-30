package com.tomatofocus.hyper.service

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.tomatofocus.hyper.app.MainActivity
import com.tomatofocus.hyper.core.data.prefs.UserPreferencesRepository
import com.tomatofocus.hyper.core.util.TimeFormatter
import com.tomatofocus.hyper.engine.FocusEngine
import com.tomatofocus.hyper.engine.FocusPhase
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class FocusTileService : TileService() {

    @Inject lateinit var focusEngine: FocusEngine
    @Inject lateinit var prefs: UserPreferencesRepository

    private var refreshJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
        refreshJob?.cancel()
        refreshJob = CoroutineScope(Dispatchers.Main.immediate).launch {
            while (isActive) {
                refreshTile()
                delay(1_000L)
            }
        }
    }

    override fun onStopListening() {
        refreshJob?.cancel()
        refreshJob = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val state = focusEngine.state.value
        if (state.isActive) {
            val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } else {
            CoroutineScope(Dispatchers.Default).launch {
                val settings = prefs.currentSettings()
                focusEngine.startCountdown(
                    minutes = settings.lastCountdownMinutes,
                    strict = settings.defaultStrictMode,
                    profileId = settings.activeProfileId,
                    tagId = settings.activeTagId,
                )
                refreshTile()
            }
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val state = focusEngine.state.value
        when (state.phase) {
            FocusPhase.RUNNING -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = if (state.plannedMs != null) {
                    TimeFormatter.formatCountdown(state.currentRemainingMs())
                } else {
                    TimeFormatter.formatStopwatch(state.currentEffectiveMs())
                }
                tile.subtitle = if (state.isBreakSession) "休息中" else "专注中"
            }
            FocusPhase.PAUSED -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = "已暂停"
                tile.subtitle = if (state.plannedMs != null) {
                    TimeFormatter.formatCountdown(state.currentRemainingMs())
                } else {
                    TimeFormatter.formatStopwatch(state.currentEffectiveMs())
                }
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                tile.label = "知时专注"
                tile.subtitle = "点按开始"
            }
        }
        tile.updateTile()
    }
}
