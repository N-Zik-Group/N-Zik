package app.n_zik.android.feature.library.options

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.n_zik.android.R
import app.n_zik.android.core.resources.TextView
import app.n_zik.android.core.resources.Drawable

enum class HistorySortOrder(
    @field:StringRes override val textId: Int,
    @field:DrawableRes override val iconId: Int
): TextView, Drawable {
    DATE(R.string.library_sort_history_date, R.drawable.time),
    ALPHABETICAL(R.string.library_sort_history_alphabetical, R.drawable.text),
    ARTIST(R.string.artist_title, R.drawable.artist),
    OnDevice(R.string.library_on_device_title, R.drawable.folder)
}
