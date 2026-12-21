package app.n_zik.android.design.theme.options

import androidx.annotation.StringRes
import app.n_zik.android.R
import app.n_zik.android.core.resources.TextView

enum class ThumbnailType(
    @field:StringRes override val textId: Int
): TextView {

    Essential( R.string.player_controls_style_essential ),
    Modern( R.string.player_controls_style_modern );
}
