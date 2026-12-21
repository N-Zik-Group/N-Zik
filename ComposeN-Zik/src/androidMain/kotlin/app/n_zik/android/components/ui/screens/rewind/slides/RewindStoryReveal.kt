package app.n_zik.android.components.ui.screens.rewind.slides

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone

import android.text.format.DateFormat
import androidx.annotation.PluralsRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

import app.n_zik.android.components.ui.screens.rewind.rewindCaptureMode
import app.n_zik.android.components.ui.screens.rewind.rewindShareCaptureActive
import app.n_zik.android.utils.ui.conditional
import app.n_zik.android.core.settings.disableScrollingTextKey
import app.n_zik.android.core.settings.rememberPreference

internal enum class RewindRevealDirection {
    Up,
    Down,
    Left,
    Right
}

/** Skips stagger delays during export so captured pages settle immediately. */
internal suspend fun rewindRevealDelay(millis: Int) {
    if (!rewindShareCaptureActive.value) delay(millis.toLong())
}

/** Snaps to the final reveal state during export. */
internal suspend fun rewindDriveTo(
    anim: Animatable<Float, *>,
    target: Float,
    spec: AnimationSpec<Float>
) {
    if (rewindShareCaptureActive.value) {
        anim.snapTo(target)
    } else {
        anim.animateTo(target, spec)
    }
}

/** Reveals content once per activation. */
@Composable
internal fun RewindReveal(
    active: Boolean,
    delayMillis: Int = 0,
    modifier: Modifier = Modifier,
    distance: Dp = 24.dp,
    direction: RewindRevealDirection = RewindRevealDirection.Up,
    scaleFrom: Float = 0.98f,
    durationMillis: Int = 520,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(active) {
        if (!active) {
            progress.snapTo(0f)
        } else {
            progress.snapTo(0f)
            if (rewindShareCaptureActive.value) {
                // Export capture: settle straight to the revealed state
                progress.snapTo(1f)
            } else {
                if (delayMillis > 0) delay(delayMillis.toLong())
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis, easing = LinearOutSlowInEasing)
                )
            }
        }
    }
    Box(
        modifier = modifier.graphicsLayer {
            alpha = progress.value
            val travel = distance.toPx() * (1f - progress.value)
            when (direction) {
                RewindRevealDirection.Up -> translationY = travel
                RewindRevealDirection.Down -> translationY = -travel
                RewindRevealDirection.Left -> translationX = travel
                RewindRevealDirection.Right -> translationX = -travel
            }
            scaleX = scaleFrom + (1f - scaleFrom) * progress.value
            scaleY = scaleFrom + (1f - scaleFrom) * progress.value
        }
    ) {
        content()
    }
}

@Composable
internal fun RewindAnimatedNumber(
    value: Long,
    active: Boolean,
    color: Color,
    fontSize: Int,
    delayMillis: Int = 220,
    modifier: Modifier = Modifier,
    durationMillis: Int = 1050
) {
    val anim = remember(value) { Animatable(0f) }
    LaunchedEffect(active, value) {
        if (!active) {
            anim.snapTo(0f)
        } else {
            anim.snapTo(0f)
            val target = value.coerceAtLeast(0).toFloat()
            if (rewindShareCaptureActive.value) {
                // Export capture: show the final number straight away
                anim.snapTo(target)
            } else {
                delay(delayMillis.toLong())
                anim.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis, easing = FastOutSlowInEasing)
                )
            }
        }
    }
    // The sizing policy scales the base size; the line height is derived from the scaled
    // size so both stay in ratio (the deck's tight display lines never re-wrap).
    val textScale = LocalRewindTextScale.current
    val size = textScale.size(fontSize.sp)
    Text(
        text = formatRewindNumber(anim.value.toLong()),
        color = color,
        fontSize = size,
        lineHeight = size * 0.90f,
        letterSpacing = textScale.letterSpacing((-3.2).sp),
        fontWeight = FontWeight.Black,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.rewindMarqueeOnly()
    )
}

/** Applies any caller width cap before filling the remaining width for marquee. */
@Composable
internal fun Modifier.rewindHeroLine(): Modifier = this
    .fillMaxWidth()
    .rewindMarqueeOnly()

/** Preserves natural width and skips scrolling on inactive or captured pages. */
@Composable
internal fun Modifier.rewindMarqueeOnly(): Modifier {
    val isScrollingTextDisabled by rememberPreference(disableScrollingTextKey, false)
    val active = LocalRewindActive.current
    return this.conditional(active && !isScrollingTextDisabled && !rewindShareCaptureActive.value && !rewindCaptureMode.value) {
        basicMarquee(iterations = Int.MAX_VALUE)
    }
}

/** Preserves up to two design lines and falls back to one scrolling line on overflow. */
@Composable
internal fun RewindAdaptiveTitle(
    text: String,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    lineHeight: TextUnit = fontSize,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight = FontWeight.Normal,
    textAlign: TextAlign = TextAlign.Start
) {
    val isScrollingTextDisabled by rememberPreference(disableScrollingTextKey, false)
    val active = LocalRewindActive.current
    val canMarquee = active && !isScrollingTextDisabled && !rewindShareCaptureActive.value && !rewindCaptureMode.value
    var marqueeLine by remember(text) { mutableStateOf(false) }
    val useMarqueeLine = canMarquee && marqueeLine
    Text(
        // Marquee fallback: flatten the design line breaks so the line scrolls cleanly.
        text = if (useMarqueeLine) text.replace('\n', ' ') else text,
        color = color,
        fontSize = fontSize,
        lineHeight = lineHeight,
        letterSpacing = letterSpacing,
        fontWeight = fontWeight,
        textAlign = textAlign,
        maxLines = if (useMarqueeLine) 1 else 2,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { result ->
            // Two-line mode: an ellipsis on the last visible line means the text would
            // need a third line, degrade to the single-line marquee (sticky).
            if (canMarquee && !marqueeLine && result.lineCount > 0 && result.isLineEllipsized(result.lineCount - 1)) {
                marqueeLine = true
            }
        },
        modifier = modifier.conditional(useMarqueeLine) {
            basicMarquee(iterations = Int.MAX_VALUE)
        }
    )
}

internal fun formatRewindNumber(value: Long): String =
    NumberFormat.getIntegerInstance().format(value.coerceAtLeast(0))

internal fun formatRewindMinutes(minutes: Long): String =
    formatRewindNumber(minutes.coerceAtLeast(0))

internal fun firstNonBlank(vararg values: String?): String =
    values.firstOrNull { !it.isNullOrBlank() && it != "null" }.orEmpty()

@Composable
internal fun formatHourLabel(hour: String?): String {
    val raw = hour?.substringBefore(':')?.toIntOrNull()?.takeIf { it in 0..23 } ?: return "\u2014"
    val locale = LocalConfiguration.current.locales[0]
    val pattern = DateFormat.getBestDateTimePattern(locale, "ha")
    return SimpleDateFormat(pattern, locale).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(raw * 3_600_000L))
}

@Composable
internal fun rewindCount(@PluralsRes id: Int, count: Long): String =
    pluralStringResource(id, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), formatRewindNumber(count))

@Composable
internal fun rewindCount(@PluralsRes id: Int, count: Long, duration: String): String =
    pluralStringResource(id, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), duration, formatRewindNumber(count))
