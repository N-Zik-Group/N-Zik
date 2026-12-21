package app.n_zik.android.feature.library.options

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.n_zik.android.core.resources.Drawable
import app.n_zik.android.R
import app.n_zik.android.core.resources.TextView

enum class ArtistSortBy(
    @field:StringRes override val textId: Int,
    @field:DrawableRes override val iconId: Int
): TextView, Drawable {

    Name( R.string.library_sort_name, R.drawable.text ),

    PlayCount( R.string.library_sort_play_count, R.drawable.play ),

    ListeningTime( R.string.library_sort_listening_time, R.drawable.trending ),

    DateAdded( R.string.library_sort_date_added, R.drawable.time ),

    OnDevice( R.string.library_on_device_title, R.drawable.folder ),

    Custom( R.string.library_sort_custom_order, R.drawable.position ),

    LastPlayed( R.string.library_sort_date_played, R.drawable.calendar );
}
