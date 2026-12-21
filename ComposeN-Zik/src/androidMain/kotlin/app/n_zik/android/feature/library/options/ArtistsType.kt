package app.n_zik.android.feature.library.options

import androidx.annotation.StringRes
import app.n_zik.android.R
import app.n_zik.android.core.resources.TextView

enum class ArtistsType(
    @field:StringRes override val textId: Int
): TextView {

    Favorites( R.string.library_favorites_title ),
    Library( R.string.library_title ),
    Disliked( R.string.library_disliked_title ),
    OnDevice( R.string.library_on_device_title ),
    History( R.string.library_history_title );
}
