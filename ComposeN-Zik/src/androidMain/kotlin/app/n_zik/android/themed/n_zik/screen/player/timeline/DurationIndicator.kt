package app.n_zik.android.themed.n_zik.screen.player.timeline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.components.player.timeline.PlayerSkipTimeGlass
import app.n_zik.android.components.player.timeline.displayedTimeRemainingOf
import app.n_zik.android.components.player.artwork.playerTextOutlineColor
import app.n_zik.android.listentogether.rememberListenTogetherGuestLock
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.ui.styling.favoritesIcon
import app.n_zik.android.utils.DURATION_INDICATOR_HEIGHT
import app.n_zik.android.utils.formatAsDuration
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.semiBold
import app.n_zik.android.utils.showRemainingSongTimeKey
import app.n_zik.android.utils.showSkipTimeButtonsKey
import app.n_zik.android.utils.textoutlineKey

/** Uses the current playback bounds at tap time. */
@UnstableApi
@Composable
private fun RowScope.SkipTimeButton(
    player: Player,
    // A screen-off track change can leave the composed position stale.
    position: () -> Long,
    composedPosition: Long,
    operation: Long.(Long) -> Long,
    valueSelector: (Long, Long) -> Long,
    comparedValue: () -> Long,
    contentDescription: String,
    onClickLabel: String,
    onLongClickLabel: String,
    modifier: Modifier = Modifier,
    tapAdjustment: Long = 5_000L,
    doubleTapAdjustment: Long = 10_000L,
    longTapAdjustment: Long = 30_000L,
    onSeekIssued: (Long) -> Unit = {}
) {
    // A guest cannot seek, so the label must not hold its target.
    val ltGuestLocked = rememberListenTogetherGuestLock()
    fun seekTo( adjustment: Long ) {
        val base = position()
        val adjustedPosition = base.operation( adjustment )
        val newPosition = valueSelector( adjustedPosition, comparedValue() )
        Timber.tag( PLAYBACK_DIAG_TAG ).d(
            "SKIP_TAP adj=%d base=%d composed=%d target=%d",
            adjustedPosition - base, base, composedPosition, newPosition
        )
        // An unset duration can produce a negative forward target.
        if ( newPosition < 0 ) return
        if ( !ltGuestLocked ) onSeekIssued( newPosition )
        player.seekTo( newPosition )
    }

    PlayerSkipTimeGlass(
        onClickLabel = onClickLabel,
        onClick = { seekTo(tapAdjustment) },
        onDoubleClick = { seekTo(doubleTapAdjustment) },
        onLongClickLabel = onLongClickLabel,
        onLongClick = { seekTo(longTapAdjustment) },
    ) {
        Icon(
            painter = painterResource( R.drawable.play_forward ),
            tint = colorPalette().favoritesIcon,
            contentDescription = contentDescription,
            modifier = modifier.size( DURATION_INDICATOR_HEIGHT.dp )
                .testTag("player.skipTime.glyph.$contentDescription")
        )
    }
}

@Composable
private fun timelineOutlineColor(): Color {
    val textOutline by rememberPreference( textoutlineKey, false )
    return timelineOutlineColor(textOutline, colorPalette().isDark)
}

@Composable
internal fun timelineOutlineColor(textOutline: Boolean, isDark: Boolean): Color {
    return if (textOutline) playerTextOutlineColor(isDark, .5f) else Color.Transparent
}

@Composable
private fun OutlinedText( text: String, outlineColor: Color ) {
    BasicText(
        text = text,
        style = typography().xxs.semiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )

    BasicText(
        text = text,
        style = typography().xxs
                            .semiBold
                            .merge(
                                TextStyle(
                                    drawStyle = Stroke(width = 1.0f, join = StrokeJoin.Round),
                                    color = outlineColor
                                )
                            ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@UnstableApi
@Composable
fun DurationIndicator(
    player: Player,
    scrubbingPosition: Long?,
    position: Long,
    duration: Long,
    // Hold the requested position until the player commits it.
    onSeekIssued: (Long) -> Unit = {},
    // Use the pending seek when taps arrive before recomposition.
    seekBasePosition: () -> Long = { position },
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding( horizontal = 10.dp )
                           .fillMaxWidth()
    ) {
        val showSkipTimeButtons by rememberPreference( showSkipTimeButtonsKey, true )
        if (showSkipTimeButtons) {
            SkipTimeButton(
                player, seekBasePosition, position, Long::minus, ::maxOf, { 0L }, stringResource(R.string.rewind_title), stringResource(R.string.player_seek_backward_five_seconds), stringResource(R.string.player_seek_backward_thirty_seconds), Modifier.rotate( 180f ), onSeekIssued = onSeekIssued
            )

            Spacer( Modifier.width( 5.dp ) )
        }

        // Both labels share the same preference state.
        val outlineColor = timelineOutlineColor()

        Box(
            modifier = Modifier.weight( 1f )
                               .height( DURATION_INDICATOR_HEIGHT.dp ),
            contentAlignment = Alignment.CenterStart
        ) {
            // Include the pending target in the keys to avoid stale elapsed time.
            val toDisplay by remember( scrubbingPosition, position ) {
                derivedStateOf { formatAsDuration( scrubbingPosition ?: position ) }
            }
            OutlinedText( toDisplay, outlineColor )
        }

        val showRemainingSongTime by rememberPreference( showRemainingSongTimeKey, true )
        if( showRemainingSongTime ) {
            Box(
                modifier = Modifier.weight( 1f )
                                   .height( DURATION_INDICATOR_HEIGHT.dp ),
                contentAlignment = Alignment.Center
            ) {
                // Use the same held seek position as the elapsed label so both tick together.
                val toDisplay = remember( duration, scrubbingPosition, position ) {
                    val remaining = displayedTimeRemainingOf( duration, scrubbingPosition ?: position )
                    if (remaining < 0) "--:--" else formatAsDuration(remaining)
                }
                OutlinedText( toDisplay, outlineColor )
            }
        }

        Box(
            modifier = Modifier.weight( 1f )
                               .height( DURATION_INDICATOR_HEIGHT.dp ),
            contentAlignment = Alignment.CenterEnd
        ) {
            val toDisplay = remember( duration ) {
                if( duration <= 0 ) "--:--" else formatAsDuration( duration )
            }
            OutlinedText( toDisplay, outlineColor )
        }

        if (showSkipTimeButtons) {
            Spacer( Modifier.width( 5.dp ) )

            SkipTimeButton(
                player, seekBasePosition, position, Long::plus, ::minOf, { player.duration }, stringResource(R.string.player_action_seek_forward), stringResource(R.string.player_action_seek_forward_5_seconds), stringResource(R.string.player_action_seek_forward_30_seconds), onSeekIssued = onSeekIssued
            )
        }
    }
}
