package app.n_zik.android.app.navigation.header

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.n_zik.android.data.settings.chromeCollapseDistanceKey
import app.n_zik.android.data.settings.rememberPreference

// One dp starts on the first real scroll while ignoring taps and edge overscroll.
internal const val DefaultChromeCollapseDp = 1
internal val ChromeCollapseChoices = listOf(0, DefaultChromeCollapseDp, 96, 160, 240, 320, 480, 640)

internal fun chromeDistanceDp(value: Int): Int =
    value.takeIf { it in ChromeCollapseChoices } ?: DefaultChromeCollapseDp

@Composable
internal fun rememberChromeCollapsePx(): Float {
    val distance by rememberPreference(chromeCollapseDistanceKey, DefaultChromeCollapseDp)
    return with(LocalDensity.current) { chromeDistanceDp(distance).dp.toPx() }
}

internal val DockRevealTravel = 50.dp

/** Follow actual page travel; a downward edge drag may reveal chrome already hidden. */
internal fun chromeScrollDelta(consumedY: Float, availableY: Float, chromeHidden: Boolean): Float =
    if (consumedY != 0f) consumedY
    else if (chromeHidden && availableY > 0f) availableY
    else 0f

/** Wait for actual list travel before collapsing. A reversal reveals chrome immediately. */
internal class HeaderScrollTravel {
    private var upwardTravel = 0f

    fun reset() {
        upwardTravel = 0f
    }

    fun delta(
        consumedY: Float,
        availableY: Float,
        headerOffset: Float,
        thresholdPx: Float,
        hasRoom: Boolean?,
    ): Float {
        val delta = chromeScrollDelta(consumedY, availableY, headerOffset < 0f)
        if (hasRoom == false) {
            reset()
            return 0f
        }
        if (thresholdPx <= 0f) return 0f
        if (delta > 0f) {
            reset()
            return delta
        }
        if (delta == 0f || headerOffset < 0f) return delta

        val distanceNeeded = (thresholdPx - upwardTravel).coerceAtLeast(0f)
        if (-delta <= distanceNeeded) {
            upwardTravel -= delta
            return 0f
        }
        reset()
        return delta + distanceNeeded
    }
}

/** The measured extent includes the padding already reserved for the active miniplayer. */
internal fun hasHeaderScrollRoom(contentSize: Int, viewportSize: Int, collapseDistance: Float): Boolean? =
    if (viewportSize <= 0 || viewportSize == Int.MAX_VALUE || contentSize == Int.MAX_VALUE || collapseDistance <= 0f) null
    else contentSize.toLong() - viewportSize >= collapseDistance
