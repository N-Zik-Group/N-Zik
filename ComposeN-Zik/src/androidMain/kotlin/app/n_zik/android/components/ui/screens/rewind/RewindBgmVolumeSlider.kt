package app.n_zik.android.components.ui.screens.rewind

import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.ui.icons.iconBadgeBackground
import app.n_zik.android.components.ui.screens.rewind.slides.RewindColors
import app.n_zik.android.core.settings.DataStoreUtils

/**
 * The deck's vertical volume slider (spec 3) - a rounded 48 x 80 dp control revealed below
 * the volume toggle by a long press. It is custom rather than a material3 slider: the
 * alpha-version VerticalSlider's thin track proved ungrabbable on device, and a tap here
 * must jump the thumb while a vertical drag moves it. Both apply the volume live to the
 * hidden players ([onVolumeChange]); the DataStore write happens only when the finger
 * lifts ([onVolumeReleased]), so a drag never triggers per-frame I/O. The volume rises
 * with the thumb.
 */
@Composable
internal fun RewindBgmVolumeSlider(
    volume: Float,
    colors: RewindColors,
    onVolumeChange: (Float) -> Unit,
    onVolumeReleased: (Int) -> Unit
) {
    // Live value while the finger is down; [volume] (the persisted 0-100 value) re-syncs it
    var live by remember { mutableFloatStateOf(volume) }
    LaunchedEffect(volume) { live = volume }
    // Hoisted out of the semantics lambda, which is not a composable context
    val volumeCd = stringResource(R.string.rewind_background_music_volume_accessibility)
    // Track geometry: 56 dp tall, centered in the 80 dp control (12 dp above and below)
    val trackTopPx = with(LocalDensity.current) { 12.dp.toPx() }
    val trackBottomPx = with(LocalDensity.current) { 68.dp.toPx() }
    val trackHeightPx = trackBottomPx - trackTopPx
    Box(
        modifier = Modifier
            .size(width = 48.dp, height = 80.dp)
            .clip(RoundedCornerShape(14.dp))
            .iconBadgeBackground(colors.cream.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
            .semantics {
                contentDescription = volumeCd
            }
            .pointerInput(Unit) {
                // A tap is a zero-length drag: onDragStart jumps the thumb, onDragEnd persists
                detectDragGestures(
                    onDragStart = { pos ->
                        live = (((trackBottomPx - pos.y) / trackHeightPx * 100f).coerceIn(0f, 100f))
                        onVolumeChange(live)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        live = (((trackBottomPx - change.position.y) / trackHeightPx * 100f).coerceIn(0f, 100f))
                        onVolumeChange(live)
                    },
                    onDragEnd = { onVolumeReleased(live.roundToInt()) },
                    onDragCancel = { onVolumeReleased(live.roundToInt()) }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(56.dp)
                .background(colors.cream.copy(alpha = 0.25f), RoundedCornerShape(2.dp)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((56f * live / 100f).dp)
                    .background(colors.lime, RoundedCornerShape(2.dp))
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = (28f - 0.56f * DataStoreUtils.DEFAULT_REWIND_BGM_VOLUME).dp)
                .size(6.dp)
                .background(colors.cream, CircleShape)
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = (4f + 0.56f * live).dp)
                .size(16.dp)
                .background(colors.cream, CircleShape)
        )
    }
}
