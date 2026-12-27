package app.n_zik.android.feature.settings.components.common.navigation

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

internal suspend fun ScrollState.scrollToSettingsCard(containerTop: () -> Float, cardTop: () -> Float) {
    val offset = snapshotFlow { cardTop() - containerTop() + value }.first { it.isFinite() }
    animateScrollTo(offset.roundToInt().coerceAtLeast(0))
}
