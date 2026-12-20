package app.n_zik.android.components.dialog.song.metadata

import app.n_zik.android.core.database.Database
import app.n_zik.android.core.metadata.MODIFIED_PREFIX
import app.n_zik.android.core.metadata.renamedSongTitle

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
