package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCategory

internal fun ThemeCategory.submissionLabel(): Int = when (this) {
    ThemeCategory.COLORS -> R.string.theme_store_group_colors
    ThemeCategory.PLAYER_AND_QUEUE -> R.string.theme_store_group_player_queue
    ThemeCategory.NAVIGATION -> R.string.theme_store_group_navigation
    ThemeCategory.GLASS -> R.string.theme_store_preview_glass
}

internal fun ThemeCategory.submissionIcon(): Int = when (this) {
    ThemeCategory.COLORS -> R.drawable.color_palette
    ThemeCategory.PLAYER_AND_QUEUE -> R.drawable.musical_notes
    ThemeCategory.NAVIGATION -> R.drawable.arrow_forward
    ThemeCategory.GLASS -> R.drawable.sparkles
}
