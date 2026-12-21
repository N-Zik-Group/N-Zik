package app.n_zik.android.core.utils.csv

import com.github.doyaaaaaken.kotlincsv.client.ICsvFileWriter
import app.n_zik.android.core.metadata.hasExplicitClearPrefix
import app.n_zik.android.models.Song
import app.n_zik.android.utils.formatting.durationTextToMillis

data class SongCSV(
    val songId: String,
    val playlistBrowseId: String,
    val playlistName: String,
    val title: String,
    val artists: String,
    val duration: String,
    val thumbnailUrl: String,
    val podcastBrowseId: String? = null,
) {
    constructor(
        song: Song,
        playlistBrowseId: String = "",
        playlistName: String = ""
    ): this(
        playlistBrowseId = playlistBrowseId,
        playlistName = playlistName,
        songId = song.id,
        title = if (song.title.hasExplicitClearPrefix()) song.cleanTitle() else song.title,
        artists = song.artistsText ?: "",
        duration = durationTextToMillis( song.durationText ?: "" ).div( 1000 ).toString(),
        thumbnailUrl = song.thumbnailUrl ?: "",
        podcastBrowseId = song.podcastBrowseId,
    )

    fun write( writer: ICsvFileWriter ) {
        writer.writeRow( playlistBrowseId, playlistName, songId, title, artists, duration, thumbnailUrl, podcastBrowseId.orEmpty() )
        writer.flush()      // Always flush after write to prevent overlapping
    }
}
