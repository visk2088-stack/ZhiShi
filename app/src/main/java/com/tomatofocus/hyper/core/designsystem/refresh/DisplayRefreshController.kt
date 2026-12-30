package com.tomatofocus.hyper.core.designsystem.refresh

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.Display
import android.view.View
import android.view.WindowManager
import com.tomatofocus.hyper.core.data.prefs.RefreshRateMode
import kotlin.math.abs
import kotlin.math.roundToInt

data class DisplayRefreshCapabilities(
    val supportedHz: List<Int>,
    val activeHz: Int,
    val maxHz: Int,
)

object DisplayRefreshController {

    private fun resolveDisplay(context: Context): Display? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { context.display }.getOrNull()?.let { return it }
        }
        return runCatching {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
        }.getOrNull()
    }

    fun queryCapabilities(context: Context): DisplayRefreshCapabilities {
        val display = resolveDisplay(context)
            ?: return DisplayRefreshCapabilities(supportedHz = listOf(60), activeHz = 60, maxHz = 60)
        val currentMode = display.mode
        val sameResModes = display.supportedModes.filter {
            it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight
        }
        val pool = sameResModes.ifEmpty { display.supportedModes.toList() }
        val hzList = pool.map { it.refreshRate.roundToInt() }.distinct().sorted()
        val activeHz = display.refreshRate.roundToInt()
        return DisplayRefreshCapabilities(
            supportedHz = hzList.ifEmpty { listOf(activeHz.coerceAtLeast(60)) },
            activeHz = activeHz,
            maxHz = hzList.maxOrNull() ?: activeHz.coerceAtLeast(60),
        )
    }

    fun describeScreen(context: Context): String {
        return runCatching {
            val caps = queryCapabilities(context)
            "当前屏幕支持 ${caps.supportedHz.joinToString("/")}Hz · 实时 ${caps.activeHz}Hz"
        }.getOrDefault("跟随系统屏幕刷新率")
    }

    fun applyToActivity(activity: Activity, mode: RefreshRateMode) {
        runCatching {
            val display = resolveDisplay(activity) ?: return
            val currentMode = display.mode
            val sameResModes = display.supportedModes.filter {
                it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight
            }

            val preferredModeId: Int
            val preferredHz: Float

            if (mode == RefreshRateMode.AUTO) {
                preferredModeId = 0
                preferredHz = 0f
            } else {
                val target = mode.targetHz
                val exact = sameResModes
                    .filter { abs(it.refreshRate - target) <= 3.5f }
                    .minByOrNull { abs(it.refreshRate - target) }

                if (exact != null) {
                    preferredModeId = exact.modeId
                    preferredHz = exact.refreshRate
                } else {
                    // LTPO panel (e.g. 60/120 requesting 90Hz) or 60Hz-only panel requesting 90/120Hz
                    val fallback = sameResModes
                        .filter { it.refreshRate >= target }
                        .minByOrNull { it.refreshRate }
                        ?: sameResModes.maxByOrNull { it.refreshRate }
                    preferredModeId = fallback?.modeId ?: 0
                    preferredHz = target
                }
            }

            val window = activity.window ?: return
            val attrs = window.attributes
            if (attrs.preferredDisplayModeId != preferredModeId || abs(attrs.preferredRefreshRate - preferredHz) > 0.1f) {
                attrs.preferredDisplayModeId = preferredModeId
                attrs.preferredRefreshRate = preferredHz
                window.attributes = attrs
            }

            if (Build.VERSION.SDK_INT >= 35) {
                val requested = if (mode == RefreshRateMode.AUTO) {
                    View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
                } else {
                    mode.targetHz
                }
                window.decorView.setRequestedFrameRate(requested)
            }
        }
    }

    fun applyToWindowParams(params: WindowManager.LayoutParams, mode: RefreshRateMode) {
        params.preferredRefreshRate = mode.targetHz
    }
}
