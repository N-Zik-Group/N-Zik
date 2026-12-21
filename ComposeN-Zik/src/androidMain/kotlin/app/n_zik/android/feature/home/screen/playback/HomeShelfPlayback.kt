package app.n_zik.android.feature.home.screen.playback

import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import timber.log.Timber
import app.n_zik.android.feature.library.playlists.components.loadCompletePodcastEpisodes
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.models.library.Mood
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.collections.DislikedExclusion
import app.n_zik.android.playback.services.automotive.browse.handlers.loadAutoHomeSongs
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.youtube.playlist.loadPlaylistTrackContinuations
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asPodcastMediaItem
import app.n_zik.android.core.media.historySourceType
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.catalogue.albumPage
import app.n_zik.innertube.requests.catalogue.browseCategory
import app.n_zik.innertube.requests.artist.completeInlineItems
import app.n_zik.innertube.requests.playlist.playlistPage

/** Resolve in display order, bounding network work even for a long artist chart. */
internal suspend fun <T> resolveShelf(
    cards: List<T>,
    load: suspend (T) -> List<MediaItem>,
): List<MediaItem> = coroutineScope {
    val result = linkedMapOf<String, MediaItem>()
    for (batch in cards.chunked(3)) {
        batch.map { card ->
            async {
                try {
                    load(card)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Timber.tag("HomePlayback").w("Unavailable card: %s", error.javaClass.simpleName)
                    emptyList()
                }
            }
        }.awaitAll().forEach { songs ->
            songs.forEach { if (it.mediaId.isNotBlank()) result.putIfAbsent(it.mediaId, it) }
        }
    }
    result.values.toList()
}

internal fun Innertube.ChartsPage.playbackCards(): List<Innertube.Item> =
    songs.orEmpty() + playlists.orEmpty() + artists.orEmpty()

internal suspend fun shelfTracks(items: List<Innertube.Item?>): List<MediaItem> =
    resolveShelf(items.filterNotNull()) { item ->
        when (item) {
            is Innertube.SongItem -> listOf(item.asMediaItem)
            is Innertube.VideoItem -> listOf(item.asMediaItem)
            else -> {
                val type = when (item) {
                    is Innertube.AlbumItem -> "album"
                    is Innertube.PlaylistItem -> "youtubePlaylist"
                    is Innertube.ArtistItem -> "artist"
                    else -> return@resolveShelf emptyList()
                }
                HomeShortcut(type, item.key, item.title.orEmpty(), item.thumbnail?.url).loadTracks()
            }
        }
    }

private suspend fun artistTracks(id: String): List<MediaItem> {
    val generation = Innertube.browseSessionGeneration.value
    val sections = YtMusic.getArtistPage(id).getOrThrow().sections
    val songs = sections.firstOrNull { section -> section.items.any { it is Innertube.SongItem } }
    if (songs == null) return sections.flatMap { it.items }.filterIsInstance<Innertube.VideoItem>().map { it.asMediaItem }
    return songs.completeInlineItems(canContinue = { generation == Innertube.browseSessionGeneration.value })
        .items.filterIsInstance<Innertube.SongItem>().map { it.asMediaItem }
}

private suspend fun collectionTracks(id: String, album: Boolean): List<MediaItem> {
    val result = if (album) Innertube.albumPage(id) else Innertube.playlistPage(
        browseId = if (id.startsWith("VL")) id else "VL$id",
    )
    val page = result?.getOrThrow() ?: return emptyList()
    val first = page.songsPage ?: return emptyList()
    val complete = loadPlaylistTrackContinuations(first, requestNextPage = { token ->
        YtMusic.getPlaylistContinuation(token, browseRequest = page.browseRequest)
    })
    check(complete.continuation == null)
    return complete.items.orEmpty().map { it.asMediaItem }
}

internal suspend fun moodTracks(moods: List<Mood>): List<MediaItem> {
    val cards = mutableListOf<Innertube.Item>()
    for (mood in moods) {
        val id = mood.browseId?.takeIf { it.isNotBlank() } ?: continue
        val page = Innertube.browseCategory(id, mood.params)?.getOrElse { error ->
            if (error is CancellationException) throw error
            Timber.tag("HomePlayback").w("Unavailable mood: %s", error.javaClass.simpleName)
            null
        } ?: continue
        cards.addAll(page.items.flatMap { it.items })
    }
    return shelfTracks(cards.distinctBy { it.key })
}

internal suspend fun shortcutTracks(
    pool: List<HomeShortcut>,
    binder: PlayerServiceModern.Binder? = null,
): List<MediaItem> = resolveShelf(pool) { it.loadTracks(binder) }

internal fun shortcutSongsParent(type: String): String? = when (type) {
    "favorites" -> AutoSessionConstants.ID_SONGS_FAVORITES
    "cached" -> AutoSessionConstants.ID_SONGS_CACHED
    "downloaded" -> AutoSessionConstants.ID_SONGS_DOWNLOADED
    "all" -> AutoSessionConstants.ID_SONGS_ALL
    "onDevice" -> AutoSessionConstants.ID_SONGS_ONDEVICE
    "top" -> AutoSessionConstants.ID_SONGS_TOP
    "history" -> AutoSessionConstants.ID_SONGS_HISTORY
    "disliked" -> AutoSessionConstants.ID_SONGS_DISLIKED
    else -> null
}

internal fun HomeShortcut.tagTracks(tracks: List<MediaItem>): List<MediaItem> =
    tracks.map { song ->
        if (type == "favorites") song.withHistorySource(type, null, null)
        else song.withHistorySource(type.historySourceType(), id, title, artwork)
    }

private suspend fun HomeShortcut.loadTracks(binder: PlayerServiceModern.Binder? = null): List<MediaItem> {
    val songs = when (type) {
        "favorites" -> Database.songTable.allFavorites().first().map { it.asMediaItem }
        "track", "episode" -> return listOfNotNull(Database.songTable.findByIdDirect(id)?.asMediaItem)
        "podcast" -> loadCompletePodcastEpisodes(id).map { it.asPodcastMediaItem(id) }
        "playlist", "rewindPlaylist" -> Database.songPlaylistMapTable.songsByPositionDirect(id.toLong()).map { it.asMediaItem }
        "artist" -> if (NetworkQualityHelper.isNetworkConnected(appContext())) artistTracks(id)
            else Database.songArtistMapTable.allSongsBy(id).first().map { it.asMediaItem }
        "album" -> if (NetworkQualityHelper.isNetworkConnected(appContext())) collectionTracks(id, true)
            else Database.songAlbumMapTable.allSongsOf(id).first().map { it.asMediaItem }
        "youtubePlaylist" -> collectionTracks(id, false)
        else -> {
            // Navigation-only tiles and explicitly disliked songs never enter Play All.
            if (type == "disliked") return emptyList()
            val parent = shortcutSongsParent(type) ?: return emptyList()
            val context = appContext()
            return loadAutoHomeSongs(
                context, Database, MyDownloadHelper, binder, parent,
                DislikedExclusion.excludedSongIds(context, Database),
            ).map { it.asMediaItem }
        }
    }
    return tagTracks(songs)
}
