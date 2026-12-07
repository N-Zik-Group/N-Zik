package app.n_zik.android.components.ui.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.core.navigation.ScaffoldBarVisibilityState

internal fun restoreBarsForPlayerLaunch(coroutineScope: CoroutineScope, bars: ScaffoldBarVisibilityState) {
    var topBarOffset by bars.topOffset
    var bottomBarOffset by bars.bottomOffset
    val offsetAnimationJob = bars.animationJob
    if (topBarOffset == 0f && bottomBarOffset == 0f) return
    bars.visible.value = true
    offsetAnimationJob.value?.cancel()
    offsetAnimationJob.value = coroutineScope.launch {
        // Match the player's auto-expansion delay.
        launch { Animatable(topBarOffset).animateTo(0f, tween(800, easing = FastOutSlowInEasing)) { topBarOffset = value } }
        launch { Animatable(bottomBarOffset).animateTo(0f, tween(800, easing = FastOutSlowInEasing)) { bottomBarOffset = value } }
    }
    Timber.tag("MainActivity").d("restoreHiddenBars: restoring hidden bars before player auto-launch")
}
