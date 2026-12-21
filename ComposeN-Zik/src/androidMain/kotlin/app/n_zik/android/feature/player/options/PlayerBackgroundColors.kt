package app.n_zik.android.feature.player.options

import androidx.annotation.StringRes
import app.n_zik.android.R
import app.n_zik.android.core.resources.TextView

enum class PlayerBackgroundColors(
    @field:StringRes override val textId: Int
): TextView {

    CoverColor( R.string.player_background_artwork_label ),

    ThemeColor( R.string.player_background_theme_label ),

    CoverColorGradient( R.string.player_background_artwork_gradient_label ),

    ThemeColorGradient( R.string.player_background_theme_gradient_label ),

    BlurredCoverColor( R.string.player_background_artwork_blurred_label ),

    ColorPalette( R.string.player_background_palette_label ),

    AnimatedGradient( R.string.player_background_animated_gradient_label );
}
