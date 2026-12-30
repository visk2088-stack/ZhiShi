package com.tomatofocus.hyper.core.designsystem.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tomatofocus.hyper.core.designsystem.theme.LocalAnimationsEnabled
import com.tomatofocus.hyper.core.designsystem.theme.TomatoText
import com.tomatofocus.hyper.core.designsystem.theme.TomatoTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun FocusRingTimer(
    progress: Float,
    timeText: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    ringSize: Dp = 260.dp,
    strokeWidth: Dp = 14.dp,
    digitSizeSp: Int = 58,
    accentColor: Color = MiuixTheme.colorScheme.primary,
    accentSecondary: Color = accentColor.copy(alpha = 0.72f),
    trackColor: Color = TomatoTheme.colors.ringTrack,
    digitColor: Color = TomatoTheme.colors.textPrimary,
    subtitleColor: Color = TomatoTheme.colors.textSecondary,
    animateDigits: Boolean = true,
    currentMinutes: Int = 25,
    maxDialMinutes: Int = 120,
    onDialMinutesChange: ((Int) -> Unit)? = null,
    onDialGestureActive: ((Boolean) -> Unit)? = null,
    onDialMinutesFinished: (() -> Unit)? = null,
) {
    val animEnabled = LocalAnimationsEnabled.current
    var isDialDragging by remember { mutableStateOf(false) }
    val latestOnChange by rememberUpdatedState(onDialMinutesChange)
    val latestOnActive by rememberUpdatedState(onDialGestureActive)
    val latestOnFinished by rememberUpdatedState(onDialMinutesFinished)

    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = if (animEnabled && !isDialDragging) {
            tween(durationMillis = if (onDialMinutesChange != null) 140 else 900, easing = LinearEasing)
        } else {
            tween(0)
        },
        label = "ringProgress",
    )

    val dialModifier = if (onDialMinutesChange != null) {
        Modifier.pointerInput(maxDialMinutes) {
            var activeDrag = false
            fun angleToMinutes(pos: Offset): Int {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val angleDeg = Math.toDegrees(atan2((pos.y - cy).toDouble(), (pos.x - cx).toDouble()))
                val normalized = ((angleDeg + 90.0 + 360.0) % 360.0) / 360.0
                return (normalized * maxDialMinutes).roundToInt().coerceIn(1, maxDialMinutes)
            }
            detectDragGestures(
                onDragStart = { startPos ->
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val radius = (minOf(size.width, size.height) - strokeWidth.toPx()) / 2f
                    val dist = hypot(startPos.x - cx, startPos.y - cy)
                    if (abs(dist - radius) <= strokeWidth.toPx() * 2.8f) {
                        activeDrag = true
                        isDialDragging = true
                        latestOnActive?.invoke(true)
                        latestOnChange?.invoke(angleToMinutes(startPos))
                    }
                },
                onDrag = { change, _ ->
                    if (activeDrag) {
                        change.consume()
                        latestOnChange?.invoke(angleToMinutes(change.position))
                    }
                },
                onDragEnd = {
                    if (activeDrag) {
                        activeDrag = false
                        isDialDragging = false
                        latestOnActive?.invoke(false)
                        latestOnFinished?.invoke()
                    }
                },
                onDragCancel = {
                    if (activeDrag) {
                        activeDrag = false
                        isDialDragging = false
                        latestOnActive?.invoke(false)
                        latestOnFinished?.invoke()
                    }
                },
            )
        }
    } else Modifier

    Box(
        modifier = modifier
            .size(ringSize)
            .then(dialModifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            val topLeft = Offset(inset, inset)
            val radius = arcSize.width / 2f
            val center = Offset(size.width / 2f, size.height / 2f)

            // Base track circle
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            // Active progress arc with soft HyperOS gradient
            val sweep = animatedProgress * 360f
            if (sweep > 0.5f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0f to accentSecondary,
                        0.5f to accentColor,
                        1f to accentSecondary,
                    ),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }

            // Draggable luminous dial thumb when stepless dial mode is enabled
            if (onDialMinutesChange != null) {
                val angleRad = ((-90f + sweep) * PI / 180.0)
                val thumbCenter = Offset(
                    x = center.x + (radius * cos(angleRad)).toFloat(),
                    y = center.y + (radius * sin(angleRad)).toFloat(),
                )
                val haloRadius = strokePx * (if (isDialDragging) 1.05f else 0.85f)
                drawCircle(
                    color = accentColor.copy(alpha = if (isDialDragging) 0.28f else 0.18f),
                    radius = haloRadius,
                    center = thumbCenter,
                )
                drawCircle(
                    color = Color.White,
                    radius = strokePx * 0.58f,
                    center = thumbCenter,
                )
                drawCircle(
                    color = accentColor,
                    radius = strokePx * 0.58f,
                    center = thumbCenter,
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (animateDigits && animEnabled) {
                AnimatedContent(
                    targetState = timeText,
                    transitionSpec = {
                        (slideInVertically(tween(180)) { it / 5 } + fadeIn(tween(160))) togetherWith
                            (slideOutVertically(tween(160)) { -it / 5 } + fadeOut(tween(120)))
                    },
                    label = "timerDigits",
                ) { text ->
                    Text(
                        text = text,
                        style = TomatoText.tabularTimerStyle(digitSizeSp, FontWeight.SemiBold, digitColor),
                    )
                }
            } else {
                Text(
                    text = timeText,
                    style = TomatoText.tabularTimerStyle(digitSizeSp, FontWeight.SemiBold, digitColor),
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = subtitleColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Normal,
            )
        }
    }
}
