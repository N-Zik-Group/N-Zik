package app.n_zik.android.components.ui.screens.rewind.slides

import kotlin.math.roundToInt

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import app.n_zik.android.R
import app.n_zik.android.core.metadata.cleanPrefix
import app.n_zik.android.components.ui.screens.rewind.RewindData
import app.n_zik.android.components.ui.screens.rewind.RewindLevel

@Composable
internal fun RewindKicker(
    text: String,
    background: Color,
    // The pill is a small solid surface the slide scrim does not cover, so contrast is
    // judged on the pill itself.
    foreground: Color = rewindColors.value.flatTextOn(background),
    modifier: Modifier = Modifier,
    preserveCase: Boolean = false
) {
    val textScale = LocalRewindTextScale.current
    Text(
        text = if (preserveCase) text else text.uppercase(),
        color = foreground,
        fontSize = textScale.size(10.sp),
        lineHeight = textScale.size(11.sp),
        fontWeight = FontWeight.Black,
        letterSpacing = textScale.letterSpacing(1.0.sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .rewindCardBackground(background, RoundedCornerShape(2.dp))
            .padding(horizontal = 9.dp, vertical = 6.dp)
            .rewindMarqueeOnly()
    )
}

@Composable
internal fun RewindRankRow(
    rank: Int,
    title: String,
    subtitle: String,
    meta: String,
    imageUrl: String?,
    foreground: Color,
    accent: Color,
    active: Boolean,
    delayMillis: Int,
    modifier: Modifier = Modifier,
    circularArt: Boolean = false,
    rowBackground: Color? = null
) {
    RewindReveal(
        active = active,
        delayMillis = delayMillis,
        direction = RewindRevealDirection.Left,
        distance = 18.dp,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (rowBackground != null) {
                        Modifier
                            .rewindCardBackground(rowBackground, RoundedCornerShape(11.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    } else {
                        Modifier
                    }
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val textScale = LocalRewindTextScale.current
            Text(
                text = rank.toString(),
                color = accent,
                fontSize = textScale.size(25.sp),
                lineHeight = textScale.size(26.sp),
                fontWeight = FontWeight.Black,
                // widthIn (not a fixed width) so a two-digit rank ("10") widens the slot
                // instead of wrapping on an enlarged font; single digits keep the 27dp slot
                modifier = Modifier.widthIn(min = 27.dp),
                textAlign = TextAlign.Center
            )
            RewindArtworkWithFallback(
                imageUrl = imageUrl,
                title = title,
                modifier = Modifier.size(44.dp),
                circular = circularArt,
                background = accent.copy(alpha = 0.28f),
                foreground = foreground
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = cleanPrefix(title).ifBlank { "\u2014" },
                    color = foreground,
                    fontSize = textScale.size(13.sp),
                    lineHeight = textScale.size(15.sp),
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.rewindMarqueeOnly()
                )
                Text(
                    text = cleanPrefix(subtitle).ifBlank { "\u2014" },
                    color = foreground.copy(alpha = 0.62f),
                    fontSize = textScale.size(10.sp),
                    lineHeight = textScale.size(13.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.rewindMarqueeOnly()
                )
            }
            Text(
                text = meta,
                color = foreground.copy(alpha = 0.72f),
                fontSize = textScale.size(10.sp),
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.End,
                modifier = Modifier.width(60.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Shows the listening level and tagline on the show slides. */
@Composable
internal fun RewindLevelBadge(
    level: RewindLevel,
    foreground: Color,
    pillBackground: Color,
    pillForeground: Color,
    modifier: Modifier = Modifier
) {
    val textScale = LocalRewindTextScale.current
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.rewind_label_your_level),
            color = foreground.copy(alpha = 0.62f),
            fontSize = textScale.size(8.sp),
            lineHeight = textScale.size(10.sp),
            fontWeight = FontWeight.Black,
            letterSpacing = textScale.letterSpacing(1.0.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = stringResource(level.nameId),
            color = pillForeground,
            fontSize = textScale.size(10.sp),
            lineHeight = textScale.size(12.sp),
            fontWeight = FontWeight.Black,
            letterSpacing = textScale.letterSpacing(0.7.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .rewindCardBackground(pillBackground, RoundedCornerShape(100.dp))
                .padding(horizontal = 11.dp, vertical = 6.dp)
                .rewindMarqueeOnly()
        )
        Spacer(Modifier.height(5.dp))
        RewindAdaptiveTitle(
            text = stringResource(level.taglineId),
            color = foreground.copy(alpha = 0.72f),
            fontSize = textScale.size(10.sp),
            lineHeight = textScale.size(13.sp),
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun RewindEmptyState(
    title: String,
    body: String,
    foreground: Color,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val textScale = LocalRewindTextScale.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RewindKicker(stringResource(R.string.rewind_empty_state_kicker), accent)
        RewindAdaptiveTitle(
            text = title,
            color = foreground,
            fontSize = textScale.size(34.sp),
            lineHeight = textScale.size(34.sp),
            letterSpacing = textScale.letterSpacing((-1.7).sp),
            fontWeight = FontWeight.Black
        )
        RewindAdaptiveTitle(
            text = body,
            color = foreground.copy(alpha = 0.66f),
            fontSize = textScale.size(13.sp),
            lineHeight = textScale.size(18.sp)
        )
    }
}

internal data class ListenerBadge(
    val titleId: Int,
    val subtitleId: Int,
    val index: Int,
    val tier: Int
)

/** Scales annual listening thresholds to the period covered by local history. */
internal fun calculateListenerBadge(data: RewindData): ListenerBadge {
    val scale = data.daysInPeriod.toDouble() / 365.25
    val minuteRatio = if (scale > 0.0) (data.stats.totalMinutes.toDouble() / (45_000.0 * scale)).coerceIn(0.0, 2.4) else 0.0
    val playRatio = if (scale > 0.0) (data.stats.totalPlays.toDouble() / (14_000.0 * scale)).coerceIn(0.0, 2.4) else 0.0
    val dayRatio = if (scale > 0.0) (data.daysWithMusic.toDouble() / (201.0 * scale)).coerceIn(0.0, 1.82) else 0.0
    val uniqueRatio = if (scale > 0.0) (data.totalUniqueSongs.toDouble() / (5_612.0 * scale)).coerceIn(0.0, 2.4) else 0.0
    val intensity = (
        minuteRatio * 0.38 +
            playRatio * 0.25 +
            dayRatio * 0.22 +
            uniqueRatio * 0.15
        )
    val index = (intensity * 70.0).roundToInt().coerceIn(0, 170)
    return when {
        index < 15 -> ListenerBadge(R.string.rewind_badge_tier_0_name, R.string.rewind_badge_tier_0_sub, index, 0)
        index < 30 -> ListenerBadge(R.string.rewind_badge_tier_1_name, R.string.rewind_badge_tier_1_sub, index, 1)
        index < 45 -> ListenerBadge(R.string.rewind_badge_tier_2_name, R.string.rewind_badge_tier_2_sub, index, 2)
        index < 60 -> ListenerBadge(R.string.rewind_badge_tier_3_name, R.string.rewind_badge_tier_3_sub, index, 3)
        index < 75 -> ListenerBadge(R.string.rewind_badge_tier_4_name, R.string.rewind_badge_tier_4_sub, index, 4)
        index < 90 -> ListenerBadge(R.string.rewind_badge_tier_5_name, R.string.rewind_badge_tier_5_sub, index, 5)
        index < 110 -> ListenerBadge(R.string.rewind_badge_tier_6_name, R.string.rewind_badge_tier_6_sub, index, 6)
        index < 130 -> ListenerBadge(R.string.rewind_badge_tier_7_name, R.string.rewind_badge_tier_7_sub, index, 7)
        else -> ListenerBadge(R.string.rewind_badge_tier_8_name, R.string.rewind_badge_tier_8_sub, index, 8)
    }
}
