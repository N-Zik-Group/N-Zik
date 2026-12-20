package app.n_zik.android.components.tab.playback

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.glass.toolbar.GlassToolbarLoading
import app.n_zik.android.components.tab.toolbar.Descriptive
import app.n_zik.android.components.tab.toolbar.DynamicColor
import app.n_zik.android.components.tab.toolbar.MenuIcon
import app.n_zik.android.components.ui.loading.InlineCircularLoader
import app.n_zik.android.core.runtime.appTextResources
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.ui.styling.colorPalette

internal fun showSmartShuffleResult(addedCount: Int) {
    if (addedCount > 0) {
        Toaster.s(appTextResources().getQuantityString(R.plurals.recommendations_smart_shuffle_added, addedCount, addedCount))
    } else {
        Toaster.e(R.string.recommendations_smart_shuffle_add_failed)
    }
}

class SmartShuffle private constructor(
    private val isRecommendationEnabled: () -> Boolean,
    private val isRecommendationsLoading: () -> Boolean,
    private val onToggleRecommendation: () -> Unit,
    private val isActionAvailable: () -> Boolean
): MenuIcon, Descriptive, DynamicColor {

    override var isFirstColor: Boolean
        get() = isRecommendationEnabled()
        set(value) {}

    override val menuToggleState: Boolean get() = isRecommendationEnabled()
    override val isEnabled: Boolean get() = isActionAvailable() && !isRecommendationsLoading()

    companion object {
        @Composable
        operator fun invoke(
            isRecommendationEnabled: () -> Boolean,
            isRecommendationsLoading: () -> Boolean,
            onToggleRecommendation: () -> Unit,
            isActionAvailable: () -> Boolean = { true },
        ): SmartShuffle = SmartShuffle(
            isRecommendationEnabled,
            isRecommendationsLoading,
            onToggleRecommendation,
            isActionAvailable,
        )
    }

    override val iconId: Int = R.drawable.smart_shuffle
    override val messageId: Int = R.string.recommendations_action_smart_shuffle
    override val menuIconTitle: String
        @Composable
        get() = stringResource(R.string.recommendations_action_smart_shuffle)

    override fun onShortClick() {
        if (isEnabled) onToggleRecommendation()
    }

    @Composable
    override fun ToolBarButton() {
        if (!isRecommendationsLoading()) {
            super<MenuIcon>.ToolBarButton()
            return
        }
        if (GlassToolbarLoading()) return
        Box(
            modifier = Modifier.size(48.dp),
            contentAlignment = Alignment.Center
        ) {
            InlineCircularLoader(
                modifier = Modifier.size(24.dp),
                color = colorPalette().text,
            )
        }
    }
} 

