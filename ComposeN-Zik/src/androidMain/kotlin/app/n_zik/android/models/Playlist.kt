package app.n_zik.android.models

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.database.mappings.canBookmarkPlaylist

@Immutable
@Entity
data class Playlist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val browseId: String? = null,
    val isEditable: Boolean = true,
    @ColumnInfo(defaultValue = "0") val isYoutubePlaylist: Boolean = false,
    @ColumnInfo(defaultValue = "0") val isAutoSync: Boolean = false,
    @ColumnInfo(defaultValue = "-1") val position: Int = -1,
    val authorBrowseId: String? = null,
    val authorName: String? = null,
    val authorNameOverride: String? = null,
) {
    fun cleanName() = cleanPrefix( this.name )

    fun hasModifiedTitle() = name.dropLast(cleanName().length).contains(MODIFIED_PREFIX, ignoreCase = true)

    fun displayAuthorName() = authorNameOverride ?: authorName

    /**
     * Whether this playlist can be bookmarked, i.e. saved to the YouTube Music library.
     * Only playlists linked to a real YouTube Music playlist can: a purely local playlist
     * (no [browseId]) or a locally modified one has nothing on YouTube Music to save.
     */
    fun canBeBookmarked(): Boolean = canBookmarkPlaylist(this)
}
