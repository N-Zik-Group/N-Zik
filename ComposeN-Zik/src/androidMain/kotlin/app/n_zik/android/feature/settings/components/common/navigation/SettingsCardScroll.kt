package app.n_zik.android.feature.settings.components.common.navigation

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

internal suspend fun ScrollState.scrollToSettingsCard(containerTop: () -> Float, cardTop: () -> Float) {
    val offset = snapshotFlow {
        val card = cardTop()
        val container = containerTop()
        if (card < 0f || container < 0f) -1f else card - container + value
    }.first { it >= 0f }
    animateScrollTo(offset.roundToInt())
}
