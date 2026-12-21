package app.n_zik.android.data.settings.options

import androidx.annotation.StringRes
import app.n_zik.android.R
import app.n_zik.android.core.resources.TextView

enum class ExoPlayerCacheLocation(
    @field:StringRes override val textId: Int
): TextView {

    System( R.string.cache_location_system ),
    Private( R.string.cache_location_private );
}
