package app.n_zik.android.design.theme.options

import androidx.annotation.StringRes
import app.n_zik.android.R
import app.n_zik.android.core.resources.TextView

enum class TransitionEffect(
    @field:StringRes override val textId: Int
): TextView {

    SlideVertical( R.string.settings_transition_slide_vertical ),

    SlideHorizontal( R.string.settings_transition_slide_horizontal ),

    Scale( R.string.settings_transition_scale ),

    Fade( R.string.settings_transition_fade ),

    Expand( R.string.settings_transition_expand ),

    None( R.string.common_option_none );
}
