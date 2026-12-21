package app.n_zik.android.data.database.queries

import app.n_zik.android.data.database.Database
import app.n_zik.android.models.SongAlbumMap
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.isUserEditedPlaybackAlbumId
import app.n_zik.innertube.requests.catalogue.AlbumPage

/** Saves fetched tracks inside the caller's album transaction. */
internal suspend fun Database.storeAlbumSourceTracks(albumId: String, page: AlbumPage) {
    if (albumId.startsWith("LOCAL_ALBUM_")) return
    page.songs.filter { it.key.isNotBlank() }.forEach { insertIgnore(it.asMediaItem) }
    storeAlbumSourceMembership(albumId, page.songs.map { it.key }, page.songsComplete)
}

/** Updates links after the caller has stored the tracks with its own metadata policy. */
internal suspend fun Database.storeAlbumSourceMembership(albumId: String, songIds: List<String>, complete: Boolean) {
    if (albumId.startsWith("LOCAL_ALBUM_")) return
    val replaceOrder = complete && songIds.isNotEmpty() && songIds.none(String::isBlank) && !isUserEditedPlaybackAlbumId(albumId)
    val mappings = mutableListOf<SongAlbumMap>()
    songIds.forEachIndexed { position, id ->
        if (id.isNotBlank() && findEditedAlbumLink(id, albumId) == null) {
            if (replaceOrder) mappings += SongAlbumMap(id, albumId, position)
            else songAlbumMapTable.map(id, albumId)
        }
    }
    if (replaceOrder) {
        val sourceIds = mappings.mapTo(hashSetOf(), SongAlbumMap::songId)
        songAlbumMapTable.allSongsOfDirect(albumId).forEach { stored ->
            if (!stored.isLocal && stored.id !in sourceIds) songAlbumMapTable.deletePairDirect(stored.id, albumId)
        }
        songAlbumMapTable.upsert(mappings)
    }
}
