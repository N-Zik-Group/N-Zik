package app.n_zik.android.feature.library.songs.dialog.metadata

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.renamedSongTitle

internal suspend fun persistMetadataLibraryOverrides(
    request: MetadataSaveRequest,
    isCurrentTarget: () -> Boolean,
) {
    val newTitle = metadataLibraryValue(request.fields, "TITLE")
    val newArtist = metadataLibraryValue(request.fields, "ARTIST")
    if (newTitle != null || newArtist != null) {
        Database.transaction {
            if (!isCurrentTarget()) return@transaction
            val songId = request.song.id
            songTable.insertIgnore(request.song)
            if (newTitle != null) {
                val currentTitle = songTable.findByIdDirect(songId)?.title ?: request.song.title
                songTable.updateTitle(songId, renamedSongTitle(currentTitle, newTitle))
            }
            if (newArtist != null) songTable.updateArtists(songId, "$MODIFIED_PREFIX$newArtist")
        }
    }
}
