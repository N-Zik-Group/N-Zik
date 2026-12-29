package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import timber.log.Timber

import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.withPlaybackAlbum
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.data.database.queries.storeAlbumSourceTracks
import app.n_zik.android.data.database.writes.songsWithEditedAlbum
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.youtube.playlist.PlaylistContinuationStop
import app.n_zik.android.data.youtube.playlist.loadPlaylistTrackContinuations
import app.n_zik.android.data.youtube.playlist.withCurrentPlaylistBrowse
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.access.AutoParentalControl
import app.n_zik.android.playback.services.automotive.browse.cache.AutoCatalogueCheckpointStore
import app.n_zik.android.playback.services.automotive.browse.cache.AutoCatalogueScope
import app.n_zik.android.playback.services.automotive.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.selection.AutoSearchState
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.metadata.mergePageValue
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.browse.PlaylistBrowseRequest
import app.n_zik.innertube.requests.catalogue.AlbumPage
import app.n_zik.innertube.requests.catalogue.albumPage

class AlbumDetailHandler internal constructor(
    private val loadFallbackPage: suspend (String) -> Innertube.PlaylistOrAlbumPage? = { id ->
        Innertube.albumPage(browseId = id)?.getOrElse { error ->
            if (error is CancellationException) throw error
            null
        }
    },
) : BrowseHandler {
    private sealed interface OnlineAlbum {
        val resumable: Boolean

        data class Primary(val page: AlbumPage) : OnlineAlbum {
            override val resumable get() = page.trackCheckpoint != null
        }

        data class Fallback(
            val title: String?,
            val tracks: Innertube.ItemsPage<Innertube.SongItem>?,
            val completedTokens: Set<String>,
            override val resumable: Boolean,
            val browseRequest: PlaylistBrowseRequest? = null,
        ) : OnlineAlbum
    }

    private val onlineCheckpoints = AutoCatalogueCheckpointStore<OnlineAlbum>()

    override fun invalidateAccess() = onlineCheckpoints.clear()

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
        val access = AutoAccessPolicy(context, database, downloadHelper, binder)
        val browseGeneration = Innertube.browseSessionGeneration.value
        fun canLoad() = ownsLibrary() && access.online && Innertube.browseSessionGeneration.value == browseGeneration
        val storedAlbum = database.albumTable.findByIdDirect(albumId)
        var albumTitle = storedAlbum?.cleanTitle()
        val rows = AlbumRows(context, database, parentId, albumId, ::ownsLibrary, ::canLoad)

        if (!access.online || albumId.startsWith("LOCAL_ALBUM_")) {
            val localSongs = database.songAlbumMapTable.allSongsOf(albumId).first()
            return rows.map(albumTitle, localSongs)
        }

        val cleanAlbumId = albumId.removePrefix(MODIFIED_PREFIX)

        val source = onlineCheckpoints.load(
            AutoCatalogueScope(owner.id, browseGeneration), parentId, ::canLoad, { it.takeIf(OnlineAlbum::resumable) },
        ) { checkpoint ->
            loadOnlineAlbum(cleanAlbumId, checkpoint, ::canLoad)
        }
        currentCoroutineContext().ensureActive()
        if (!canLoad()) return emptyList()
        val onlineSongs = if (source is OnlineAlbum.Primary) {
            val online = source.page
            val onlineAlbum = online.album
            val authorsText = onlineAlbum.authors.artistEntryNames().joinToString(", ").takeIf(String::isNotBlank)
            albumTitle = storedAlbum?.takeIf { it.title?.startsWith(MODIFIED_PREFIX, true) == true }?.cleanTitle()
                ?: onlineAlbum.title ?: albumTitle
            saveOnlineAlbum(database, albumId, online, authorsText, browseGeneration, ::ownsLibrary)
            online.songs.map { it.asSong }
        } else {
            val fallback = source as? OnlineAlbum.Fallback
            albumTitle = albumTitle?.takeIf(String::isNotBlank) ?: fallback?.title
            fallback?.tracks?.items.orEmpty().map { it.asSong }
        }

        currentCoroutineContext().ensureActive()
        if (!canLoad()) return emptyList()
        return if (onlineSongs.isNotEmpty()) {
            rows.map(albumTitle, onlineSongs, recordForSearch = true)
        } else {
            val localSongs = database.songAlbumMapTable.allSongsOf(albumId).first()
            rows.map(albumTitle, localSongs)
        }
    }

    private class AlbumRows(
        private val context: Context,
        private val database: Database,
        private val parentId: String,
        private val albumId: String,
        private val ownsLibrary: () -> Boolean,
        private val canLoad: () -> Boolean,
    ) {
        // Preserve original track numbers even when parental controls hide some tracks.
        suspend fun map(albumTitle: String?, songs: List<Song>, recordForSearch: Boolean = false): List<MediaItem> {
            val parentalControl = AutoParentalControl(context)
            val visible = songs.withIndex().filter { parentalControl.allowsTitle(it.value.title) }
            val allowed =
                if (recordForSearch) {
                    val edited = database.songsWithEditedAlbum(visible.map { it.value.id }, albumId)
                    visible.filterNot { it.value.id in edited }
                } else {
                    visible
                }
            if (!ownsLibrary() || recordForSearch && !canLoad()) return emptyList()
            val rows = allowed.map { (index, song) ->
                val item = CancellableAutoMediaItemMapper.mapSongToMediaItem(song, parentId, loadArtwork = song.isLocal)
                    .withPlaybackAlbum(albumId, albumTitle)
                item.buildUpon()
                    .setMediaMetadata(item.mediaMetadata.buildUpon().setTrackNumber(index + 1).build())
                    .build()
            }
            if (!ownsLibrary() || recordForSearch && !canLoad()) return emptyList()
            if (recordForSearch) {
                AutoSearchState.searchedSongs = (AutoSearchState.searchedSongs + allowed.map { it.value }).distinctBy { it.id }
            }
            return rows
        }
    }

    private fun saveOnlineAlbum(
        database: Database,
        albumId: String,
        online: AlbumPage,
        authorsText: String?,
        browseGeneration: Long,
        ownsLibrary: () -> Boolean,
    ) {
        val onlineAlbum = online.album
        database.asyncTransaction {
            transaction {
                if (!ownsLibrary() || Innertube.browseSessionGeneration.value != browseGeneration) return@transaction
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
    }

    private suspend fun loadOnlineAlbum(
        albumId: String,
        checkpoint: OnlineAlbum?,
        canLoad: () -> Boolean,
    ): OnlineAlbum? {
        if (checkpoint is OnlineAlbum.Primary) {
            return YtMusic.resumeAlbumTracks(checkpoint.page, canContinue = canLoad)
                .map { OnlineAlbum.Primary(it) }.getOrElse { error ->
                    if (error is CancellationException) throw error
                    checkpoint
                }
        }

        val fallback = checkpoint as? OnlineAlbum.Fallback
        if (fallback == null) {
            val page = YtMusic.getAlbum(albumId, canContinue = canLoad).getOrElse { error ->
                if (error is CancellationException) throw error
                null
            }
            if (page != null) return OnlineAlbum.Primary(page)
        }

        val firstPage = if (fallback == null) withCurrentPlaylistBrowse(canLoad) { loadFallbackPage(albumId) } else null
        val firstTracks = fallback?.tracks ?: firstPage?.songsPage
            ?: return firstPage?.let { OnlineAlbum.Fallback(it.title, null, emptySet(), resumable = false) }
        val completedTokens = fallback?.completedTokens.orEmpty().toMutableSet()
        val browseRequest = fallback?.browseRequest ?: firstPage?.browseRequest
        var resumable = false
        val loaded = loadPlaylistTrackContinuations(
            firstPage = firstTracks,
            requestNextPage = { token ->
                withCurrentPlaylistBrowse(canLoad) { YtMusic.getPlaylistContinuation(token, browseRequest = browseRequest) }
            },
            completedTokens = completedTokens,
            onIncomplete = { stop ->
                resumable = stop == PlaylistContinuationStop.RequestFailed
                Timber.tag("AlbumDetailHandler").w("AA album continuation did not finish (%s)", stop)
            },
        )
        return OnlineAlbum.Fallback(fallback?.title ?: firstPage?.title, loaded, completedTokens, resumable, browseRequest)
    }
}
