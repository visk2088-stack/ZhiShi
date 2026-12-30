package com.tomatofocus.hyper.core.designsystem.theme

import android.app.Activity
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.tomatofocus.hyper.core.data.prefs.ThemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

@Immutable
data class TomatoSemanticColors(
    val success: Color,
    val warning: Color,
    val danger: Color,
    val pageBackground: Color,
    val cardSurface: Color,
    val subtleSurface: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val ringTrack: Color,
    val glassTint: Color,
    val isDark: Boolean,
)

val LightSemanticColors = TomatoSemanticColors(
    success = Color(0xFF2BC06A),
    warning = Color(0xFFFF8A00),
    danger = Color(0xFFF23C3C),
    pageBackground = Color(0xFFF7F7F7),
    cardSurface = Color(0xFFFFFFFF),
    subtleSurface = Color(0xFFEFF1F5),
    textPrimary = Color(0xE6000000),
    textSecondary = Color(0x80000000),
    divider = Color(0x14000000),
    ringTrack = Color(0x14000000),
    glassTint = Color(0xBDF7F7F7),
    isDark = false,
)

val DarkSemanticColors = TomatoSemanticColors(
    success = Color(0xFF33C774),
    warning = Color(0xFFFF9A1F),
    danger = Color(0xFFFF5050),
    pageBackground = Color(0xFF000000),
    cardSurface = Color(0xFF242424),
    subtleSurface = Color(0xFF1A1A1A),
    textPrimary = Color(0xE6FFFFFF),
    textSecondary = Color(0x80FFFFFF),
    divider = Color(0x1AFFFFFF),
    ringTrack = Color(0x1FFFFFFF),
    glassTint = Color(0xBF0A0A0A),
    isDark = true,
)

val TomatoTagPalette: List<Color> = listOf(
    Color(0xFF3482FF), // 蓝
    Color(0xFF2BC06A), // 绿
    Color(0xFFFF8A00), // 橙
    Color(0xFFF23C3C), // 红
    Color(0xFF8B5CF6), // 紫
    Color(0xFF14B8C4), // 青
    Color(0xFFFFB800), // 黄
    Color(0xFFEC4899), // 粉
)

val LocalTomatoColors = staticCompositionLocalOf { LightSemanticColors }
val LocalAnimationsEnabled = staticCompositionLocalOf { true }

val TomatoPrimaryLight = Color(0xFF3482FF)
val TomatoPrimaryDark = Color(0xFF277AF7)

object TomatoText {
    fun tabularTimerStyle(sizeSp: Int, weight: FontWeight = FontWeight.Medium, color: Color = Color.Unspecified): TextStyle =
        TextStyle(
            fontSize = sizeSp.sp,
            fontWeight = weight,
            fontFeatureSettings = "tnum",
            color = color,
            letterSpacing = (-0.5).sp,
        )

    fun tabularNumber(sizeSp: Int, weight: FontWeight = FontWeight.Medium, color: Color = Color.Unspecified): TextStyle =
        TextStyle(
            fontSize = sizeSp.sp,
            fontWeight = weight,
            fontFeatureSettings = "tnum",
            color = color,
        )
}

object TomatoTheme {
    val colors: TomatoSemanticColors
        @Composable get() = LocalTomatoColors.current
}

@Composable
fun TomatoFocusTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useDark
            controller.isAppearanceLightNavigationBars = !useDark
        }
    }

    val animationsEnabled = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }.getOrDefault(true)

    val semantic = if (useDark) DarkSemanticColors else LightSemanticColors
    val miuixColors = if (useDark) {
        darkColorScheme(
            primary = TomatoPrimaryDark,
            onPrimary = Color.White,
            background = semantic.pageBackground,
            surface = semantic.pageBackground,
            surfaceContainer = semantic.cardSurface,
            surfaceContainerHigh = Color(0xFF2E2E2E),
            onSurface = semantic.textPrimary,
            onSurfaceSecondary = semantic.textSecondary,
            dividerLine = semantic.divider,
            error = semantic.danger,
        )
    } else {
        lightColorScheme(
            primary = TomatoPrimaryLight,
            onPrimary = Color.White,
            background = semantic.pageBackground,
            surface = semantic.pageBackground,
            surfaceContainer = semantic.cardSurface,
            surfaceContainerHigh = Color(0xFFFFFFFF),
            onSurface = semantic.textPrimary,
            onSurfaceSecondary = semantic.textSecondary,
            dividerLine = semantic.divider,
            error = semantic.danger,
        )
    }

    val existingNavOwner = LocalNavigationEventDispatcherOwner.current
    val fallbackNavOwner = remember {
        object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher = NavigationEventDispatcher()
        }
    }
    val effectiveNavOwner = existingNavOwner ?: fallbackNavOwner

    CompositionLocalProvider(
        LocalTomatoColors provides semantic,
        LocalAnimationsEnabled provides animationsEnabled,
        LocalNavigationEventDispatcherOwner provides effectiveNavOwner,
    ) {
        MiuixTheme(colors = miuixColors) {
            content()
        }
    }
}
