package app.n_zik.android.design.theme.options

import androidx.annotation.StringRes
import app.n_zik.android.R
import app.n_zik.android.core.resources.TextView

enum class MusicAnimationType(
    @field:StringRes override val textId: Int
): TextView {

    Disabled( R.string.common_option_disabled ),

    Bars( R.string.visualizer_animation_bars ),

    CrazyBars( R.string.visualizer_animation_crazy_bars ),

    CrazyPoints( R.string.visualizer_animation_crazy_points ),

    Bubbles( R.string.visualizer_animation_bubbles );
}
