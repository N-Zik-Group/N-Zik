package app.n_zik.android.feature.library.options

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.n_zik.android.core.resources.Drawable
import app.n_zik.android.R
import app.n_zik.android.core.resources.TextView

enum class PlaylistSortBy(
    @field:StringRes override val textId: Int,
    @field:DrawableRes override val iconId: Int
): TextView, Drawable {
    Name( R.string.library_sort_name, R.drawable.text ),

    SongCount( R.string.library_sort_songs_number, R.drawable.medical ),

    ListeningTime( R.string.library_sort_listening_time, R.drawable.trending ),

    PlayCount( R.string.library_sort_play_count, R.drawable.play ),

    DateAdded( R.string.library_sort_date_added, R.drawable.calendar ),

    OnDevice( R.string.library_on_device_title, R.drawable.folder ),

    Custom( R.string.library_sort_custom_order, R.drawable.position ),

    LastPlayed( R.string.library_sort_date_played, R.drawable.calendar );
}
