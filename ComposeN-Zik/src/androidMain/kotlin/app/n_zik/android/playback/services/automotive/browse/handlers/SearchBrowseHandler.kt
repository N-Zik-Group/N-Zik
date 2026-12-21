package app.n_zik.android.playback.services.automotive.browse.handlers

import android.content.Context
import app.n_zik.android.playback.services.automotive.models.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.session.selection.AutoPlaybackRequestResolver
import app.n_zik.android.playback.services.automotive.browse.playlist.isUnmatchedPlaylistImport
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.search.searchPage
import app.n_zik.innertube.requests.search.searchPageContinuation
import app.n_zik.innertube.utils.from

import app.n_zik.android.core.media.asSong
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.data.database.mappings.podcastSourceBrowseId
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.browsableMediaItem
import app.n_zik.android.playback.services.automotive.models.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.models.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.isLocal

import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.playback.services.automotive.browse.search.AutoSearchWindowStore
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract

class SearchBrowseHandler(
    internal val windows: AutoSearchWindowStore = AutoSearchWindowStore(),
    private val online: (Context) -> Boolean = NetworkQualityHelper::isNetworkConnected,
    private val profile: (Context) -> String = ::getActiveProfile,
) : BrowseHandler {
    override fun handles(parentId: String): Boolean = parentId.startsWith("SEARCH_") ||
        parentId.startsWith("ID_SEARCH_") || AutoMediaIdContract.parseSearchContinuation(parentId) != null

    internal fun searchOwner(context: Context): String =
        "${profile(context)}/${Innertube.browseSessionGeneration.value}/${Innertube.searchSessionGeneration.value}"

    fun canonicalParent(parentId: String, context: Context): String? {
        val token = AutoMediaIdContract.parseSearchContinuation(parentId) ?: return parentId
        return windows.parentFor(token, searchOwner(context))
    }

    override suspend fun getChildren(
        parentId: String,
        context: Context,
        database: Database,
        downloadHelper: MyDownloadHelper,
        binder: PlayerServiceModern.Binder?,
    ): List<MediaItem> {
        val requestOwner = searchOwner(context)
        if (!online(context)) {
            windows.clear()
            if (parentId.substringBefore('/') != AutoSessionConstants.ID_SEARCH_SONGS) return emptyList()
            val query = parentId.substringAfter('/', "").trim()
            val access = AutoAccessPolicy(context, database, downloadHelper, binder)
            val matches = AutoPlaybackRequestResolver(context, database, access).libraryMatches(query)
                .filterNot { it.isUnmatchedPlaylistImport() }
            val rows = access.availableSongs(matches).map { song ->
                CancellableAutoMediaItemMapper.mapSongToMediaItem(
                    song, AutoSessionConstants.ID_SEARCH_SONGS, loadArtwork = song.isLocal,
                )
            }
            return if (!online(context) && requestOwner == searchOwner(context)) rows else emptyList()
        }
        val token = AutoMediaIdContract.parseSearchContinuation(parentId)
        val parent = if (token != null) windows.parentFor(token, requestOwner) ?: return emptyList() else parentId
        val separator = parent.indexOf('/')
        if (separator < 0) return emptyList()
        val category = parent.substring(0, separator)
        val query = parent.substring(separator + 1)
        if (query.isBlank()) return emptyList()
        val window = windows.load(parent, requestOwner,
            currentOwner = { searchOwner(context).takeIf { online(context) } }, token = token,
        ) { continuation -> loadBatch(category, query, continuation) } ?: return emptyList()
        return window.items + listOfNotNull(window.nextToken?.let {
            browsableMediaItem(
                AutoMediaIdContract.searchContinuation(it),
                context.getString(R.string.automotive_search_next_page,
                    context.getString(R.string.common_action_next), window.pageNumber + 1),
                null,
                drawableUri(context, R.drawable.library),
                MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, parent,
            )
        })
    }

    private suspend fun loadBatch(category: String, query: String, continuation: String?): AutoSearchWindowStore.Batch = when (category) {
        AutoSessionConstants.ID_SEARCH_SONGS -> {
            val page = if (continuation == null) {
                Innertube.searchPage<Innertube.SongItem>(query, Innertube.SearchFilter.Song.value) { Innertube.SongItem.from(it) }
            } else {
                Innertube.searchPageContinuation<Innertube.SongItem>(continuation) { Innertube.SongItem.from(it) }
            }
            val result = page?.getOrThrow() ?: error("Search batch unavailable")
            val items = result.items.orEmpty()
            AutoSearchWindowStore.Batch(items.map { it.asSong }.map { CancellableAutoMediaItemMapper.mapSongToMediaItem(it, category, loadArtwork = it.isLocal) }, result.continuation)
        }
        AutoSessionConstants.ID_SEARCH_VIDEOS -> {
            val page = if (continuation == null) {
                Innertube.searchPage<Innertube.VideoItem>(query, Innertube.SearchFilter.Video.value) { Innertube.VideoItem.from(it) }
            } else {
                Innertube.searchPageContinuation<Innertube.VideoItem>(continuation) { Innertube.VideoItem.from(it) }
            }
            val result = page?.getOrThrow() ?: error("Search batch unavailable")
            val items = result.items.orEmpty()
            AutoSearchWindowStore.Batch(items.map { it.asSong }.map { CancellableAutoMediaItemMapper.mapSongToMediaItem(it, category, loadArtwork = it.isLocal) }, result.continuation)
        }
        AutoSessionConstants.ID_SEARCH_ARTISTS -> {
            val page = if (continuation == null) {
                Innertube.searchPage<Innertube.ArtistItem>(query, Innertube.SearchFilter.Artist.value) { Innertube.ArtistItem.from(it) }
            } else {
                Innertube.searchPageContinuation<Innertube.ArtistItem>(continuation) { Innertube.ArtistItem.from(it) }
            }
            val result = page?.getOrThrow() ?: error("Search batch unavailable")
            val items = result.items.orEmpty()
            AutoSearchWindowStore.Batch(items.map { CancellableAutoMediaItemMapper.mapArtistToMediaItem(PlayerServiceModern.ARTIST, it.key ?: "", it.info?.name ?: "", it.thumbnail?.url, it.subscribersCountText, category) }, result.continuation)
        }
        AutoSessionConstants.ID_SEARCH_ALBUMS -> {
            val page = if (continuation == null) {
                Innertube.searchPage<Innertube.AlbumItem>(query, Innertube.SearchFilter.Album.value) { Innertube.AlbumItem.from(it) }
            } else {
                Innertube.searchPageContinuation<Innertube.AlbumItem>(continuation) { Innertube.AlbumItem.from(it) }
            }
            val result = page?.getOrThrow() ?: error("Search batch unavailable")
            val items = result.items.orEmpty()
            AutoSearchWindowStore.Batch(items.map { CancellableAutoMediaItemMapper.mapAlbumToMediaItem(PlayerServiceModern.ALBUM, it.key ?: "", it.info?.name ?: "", it.authors.artistEntryNames().joinToString(", "), it.thumbnail?.url, category) }, result.continuation)
        }
        AutoSessionConstants.ID_SEARCH_PLAYLISTS,
        AutoSessionConstants.ID_SEARCH_FEATURED,
        AutoSessionConstants.ID_SEARCH_PODCASTS -> {
            val filter = when (category) {
                AutoSessionConstants.ID_SEARCH_FEATURED -> Innertube.SearchFilter.FeaturedPlaylist
                AutoSessionConstants.ID_SEARCH_PODCASTS -> Innertube.SearchFilter.Podcast
                else -> Innertube.SearchFilter.CommunityPlaylist
            }
            val page = if (continuation == null) {
                Innertube.searchPage<Innertube.PlaylistItem>(query, filter.value) { Innertube.PlaylistItem.from(it) }
            } else {
                Innertube.searchPageContinuation<Innertube.PlaylistItem>(continuation) { Innertube.PlaylistItem.from(it) }
            }
            val result = page?.getOrThrow() ?: error("Search batch unavailable")
            AutoSearchWindowStore.Batch(result.items.orEmpty().mapNotNull(::autoSearchPlaylistRow), result.continuation)
        }
        else -> AutoSearchWindowStore.Batch(emptyList(), null)
    }
}

internal fun autoSearchCategories(context: Context, query: String, online: Boolean = true): List<MediaItem> {
    val labels = appTextResources()
    val songs =
        browsableMediaItem(
            "${AutoSessionConstants.ID_SEARCH_SONGS}/$query",
            labels.getString(R.string.library_songs_title),
            null,
            drawableUri(context, R.drawable.musical_notes),
            MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        )
    if (!online) return listOf(songs)
    return listOf(
        songs,
        browsableMediaItem(
            "${AutoSessionConstants.ID_SEARCH_ALBUMS}/$query",
            labels.getString(R.string.library_albums_title),
            null,
            drawableUri(context, R.drawable.album),
            MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS,
        ),
        browsableMediaItem(
            "${AutoSessionConstants.ID_SEARCH_ARTISTS}/$query",
            labels.getString(R.string.library_artists_title),
            null,
            drawableUri(context, R.drawable.people),
            MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS,
        ),
        browsableMediaItem(
            "${AutoSessionConstants.ID_SEARCH_VIDEOS}/$query",
            labels.getString(R.string.search_videos_title),
            null,
            drawableUri(context, R.drawable.video),
            MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        ),
        browsableMediaItem(
            "${AutoSessionConstants.ID_SEARCH_PLAYLISTS}/$query",
            labels.getString(R.string.library_playlists_title),
            null,
            drawableUri(context, R.drawable.library),
            MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
        ),
        browsableMediaItem(
            "${AutoSessionConstants.ID_SEARCH_FEATURED}/$query",
            labels.getString(R.string.search_featured_title),
            null,
            drawableUri(context, R.drawable.featured_playlist),
            MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        ),
        browsableMediaItem(
            "${AutoSessionConstants.ID_SEARCH_PODCASTS}/$query",
            labels.getString(R.string.podcast_title),
            null,
            drawableUri(context, R.drawable.podcast),
            MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        ),
    )
}

internal fun autoSearchPlaylistRow(item: Innertube.PlaylistItem): MediaItem? {
    val browseId = item.info?.endpoint?.browseId?.takeIf(String::isNotBlank) ?: return null
    val podcastId = podcastSourceBrowseId(browseId)
    return browsableMediaItem(
        "${PlayerServiceModern.PLAYLIST}/${podcastId ?: browseId}",
        item.info?.name.orEmpty(),
        item.channel?.name,
        item.thumbnail?.url?.toUri(),
        if (podcastId == null) MediaMetadata.MEDIA_TYPE_PLAYLIST else MediaMetadata.MEDIA_TYPE_PODCAST,
    )
}
