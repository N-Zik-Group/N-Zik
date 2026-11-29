package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import androidx.media3.common.MediaItem
import kotlinx.coroutines.flow.first

import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.artistEntryNames
import app.n_zik.android.core.database.storeAlbumSourceTracks
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.models.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.models.AutoParentalControl
import app.n_zik.android.playback.services.automotive.models.AutoSearchState
import app.n_zik.android.playback.services.automotive.models.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.mergePageValue
import app.n_zik.android.utils.asSong
import app.n_zik.android.utils.withPlaybackAlbum
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.albumPage

class AlbumDetailHandler : BrowseHandler {
    override fun handles(parentId: String): Boolean {
        if (!parentId.startsWith("${PlayerServiceModern.ALBUM}/")) return false
        val parts = parentId.split("/")
        return parts.size == 2
    }

    override suspend fun getChildren(
        parentId: String,
        context: Context,
        database: Database,
        downloadHelper: MyDownloadHelper,
        binder: PlayerServiceModern.Binder?
    ): List<MediaItem> {
        val parts = parentId.split("/")
        val albumId = parts[1]
        val owner = ProfileWorkOwner.capture(context) ?: return emptyList()
        fun ownsLibrary() = ProfileWorkOwner.isBound(context, owner) &&
            Database.FILE_NAME == Database.fileNameForProfile(owner.id)
        if (!ownsLibrary()) return emptyList()
        var onlineSongs: List<Song>? = null
        val storedAlbum = database.albumTable.findByIdDirect(albumId)
        var albumTitle = storedAlbum?.cleanTitle()
        suspend fun albumItems(songs: List<Song>, recordForSearch: Boolean = false): List<MediaItem> {
            val parentalControl = AutoParentalControl(context)
            val allowed = songs.withIndex().filter { (_, song) ->
                parentalControl.allowsTitle(song.title) &&
                    (!recordForSearch || database.findEditedAlbumLink(song.id, albumId) == null)
            }
            if (!ownsLibrary()) return emptyList()
            if (recordForSearch) {
                AutoSearchState.searchedSongs = (AutoSearchState.searchedSongs + allowed.map { it.value }).distinctBy { it.id }
            }
            return allowed.map { (index, song) ->
                val item = CancellableAutoMediaItemMapper.mapSongToMediaItem(song, parentId, loadArtwork = song.isLocal)
                    .withPlaybackAlbum(albumId, albumTitle)
                item.buildUpon()
                    .setMediaMetadata(item.mediaMetadata.buildUpon().setTrackNumber(index + 1).build())
                    .build()
            }
        }
        // Album detail keeps its original track numbers and does not apply dislike exclusions.

        if (!AutoAccessPolicy(context, database, downloadHelper, binder).online || albumId.startsWith("LOCAL_ALBUM_")) {
            val localSongs = database.songAlbumMapTable.allSongsOf(albumId).first()
            return albumItems(localSongs)
        }
        
        val cleanAlbumId = albumId.removePrefix(MODIFIED_PREFIX)
        
        val online = YtMusic.getAlbum(cleanAlbumId, true).getOrNull()
        if (!ownsLibrary()) return emptyList()
        if (online != null) {
            val onlineAlbum = online.album
            val authorsText = onlineAlbum.authors.artistEntryNames().joinToString(", ").takeIf(String::isNotBlank)
            albumTitle = storedAlbum?.takeIf { it.title?.startsWith(MODIFIED_PREFIX, true) == true }?.cleanTitle()
                ?: onlineAlbum.title ?: albumTitle
            onlineSongs = online.songs.map { it.asSong }
            
            database.asyncTransaction {
                transaction {
                    if (!ownsLibrary()) return@transaction
                    val current = albumTable.findByIdDirect(albumId)
                    if (current == null) {
                        albumTable.insertIgnore(
                            Album(
                                id = albumId,
                                title = onlineAlbum.title,
                                thumbnailUrl = onlineAlbum.thumbnail?.url,
                                year = onlineAlbum.year,
                                authorsText = authorsText,
                                shareUrl = online.url,
                                timestamp = System.currentTimeMillis(),
                            )
                        )
                    } else {
                        albumTable.updateMetadata(
                            id = albumId,
                            title = mergePageValue(current.title, onlineAlbum.title),
                            thumbnailUrl = mergePageValue(current.thumbnailUrl, onlineAlbum.thumbnail?.url),
                            year = mergePageValue(current.year, onlineAlbum.year),
                            authorsText = mergePageValue(current.authorsText, authorsText),
                            shareUrl = mergePageValue(current.shareUrl, online.url),
                            isYoutubeAlbum = current.isYoutubeAlbum,
                            position = current.position,
                            lastFetch = current.lastFetch,
                        )
                    }

                    storeAlbumSourceTracks(albumId, online)
                }
            }
        } else {
            val albumPage = Innertube.albumPage(browseId = cleanAlbumId)?.getOrNull()
            albumTitle = albumTitle?.takeIf(String::isNotBlank) ?: albumPage?.title
            onlineSongs = albumPage?.songsPage?.items?.toList()?.map { item -> item.asSong }
        }
        
        return if (!onlineSongs.isNullOrEmpty()) {
            albumItems(onlineSongs, recordForSearch = true)
        } else {
            val localSongs = database.songAlbumMapTable.allSongsOf(albumId).first()
            albumItems(localSongs)
        }
    }
}
