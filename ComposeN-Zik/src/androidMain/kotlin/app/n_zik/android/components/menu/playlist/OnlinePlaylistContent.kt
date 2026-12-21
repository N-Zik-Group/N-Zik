package app.n_zik.android.components.menu.playlist

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import timber.log.Timber
import app.n_zik.android.components.menu.player.playerMenuMediaItem
import app.n_zik.android.components.menu.state.menuAllowsTrack
import app.n_zik.android.components.menu.state.menuSongRows
import app.n_zik.android.components.menu.state.overlayMenuSongs
import app.n_zik.android.components.playlist.PodcastContinuationFailure
import app.n_zik.android.components.playlist.PodcastPageCheckpoint
import app.n_zik.android.components.playlist.loadCompletePodcastPage
import app.n_zik.android.components.settings.accounts.isYouTubeSyncEnabled
import app.n_zik.android.core.database.isPodcastBrowseId
import app.n_zik.android.core.metadata.MODIFIED_PREFIX
import app.n_zik.android.models.Song
import app.n_zik.android.ui.screens.playlist.loading.MIX_CONTINUATION_BATCH_SIZE
import app.n_zik.android.ui.screens.playlist.loading.PlaylistContinuationStop
import app.n_zik.android.ui.screens.playlist.loading.PublicPlaylistProgress
import app.n_zik.android.ui.screens.playlist.loading.hasCompleteTracks
import app.n_zik.android.ui.screens.playlist.loading.isYouTubeMix
import app.n_zik.android.ui.screens.playlist.loading.loadPlaylistContinuations
import app.n_zik.android.ui.screens.playlist.loading.loadPlaylistFirstPage
import app.n_zik.android.ui.screens.playlist.loading.loadPublicPlaylistFallback
import app.n_zik.android.ui.screens.playlist.loading.shouldTryPublicFallback
import app.n_zik.android.ui.screens.playlist.loading.withCurrentPlaylistBrowse
import app.n_zik.android.utils.ExternalUris
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.media.asPodcastMediaItem
import app.n_zik.android.utils.media.asSong
import app.n_zik.android.core.sync.canPushToYTM
import app.n_zik.android.utils.network.isNetworkConnected
import app.n_zik.android.utils.playlist.shouldPushPlaylistChanges
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.syncPushPlaylistKey
import app.n_zik.android.utils.media.withHistorySource
import app.n_zik.android.utils.media.withPodcastSourceFallback
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.NavigationEndpoint
import app.n_zik.innertube.requests.PlaylistPage

internal data class OnlinePlaylistContent(
    val title: String?,
    val author: String?,
    val thumbnailUrl: String?,
    val songs: List<Song>?,
    val channel: Innertube.Info<NavigationEndpoint.Endpoint.Browse>? = null,
    val availableSongs: List<Song>? = songs,
    val sourceItems: Map<String, MediaItem> = emptyMap(),
    val sourceSongs: Map<String, Innertube.SongItem> = emptyMap(),
    val songsRatingUnknownIds: Set<String> = emptySet(),
    val checkpoint: OnlinePlaylistCheckpoint? = null,
) {
    @androidx.annotation.OptIn(UnstableApi::class)
    fun getSourceItem(songId: String): MediaItem? = sourceItems[songId] ?: sourceSongs[songId]?.asMediaItem
}

internal sealed interface OnlinePlaylistCheckpoint {
    data class Podcast(val page: PodcastPageCheckpoint) : OnlinePlaylistCheckpoint
    data class Playlist(
        val primary: PlaylistPage,
        val completedTokens: Set<String>,
        val web: PublicPlaylistProgress?,
    ) : OnlinePlaylistCheckpoint
}

internal fun onlinePlaylistShareUrl(browseId: String): String? {
    val sourceId = browseId.removePrefix(MODIFIED_PREFIX)
    if (isPodcastBrowseId(sourceId)) return ExternalUris.youtubeMusicPodcast(sourceId)
    return "https://music.youtube.com/playlist?list=${sourceId.removePrefix("VL")}"
}

/** Uses the browse API for podcasts, retaining their exact opaque identity. */
@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun loadOnlinePlaylistContent(
    browseId: String,
    fetchAllowed: () -> Boolean = { true },
    checkpoint: OnlinePlaylistCheckpoint? = null,
    podcastLoader: suspend (String) -> OnlinePlaylistContent? = { id ->
        try {
            val page = loadCompletePodcastPage(
                id,
                requestAllowed = fetchAllowed,
                checkpoint = (checkpoint as? OnlinePlaylistCheckpoint.Podcast)?.page,
            )
            val items = page.listEpisode.map { it.asPodcastMediaItem(id) }
            OnlinePlaylistContent(
                title = page.title,
                author = page.author,
                channel = page.owner,
                thumbnailUrl = page.thumbnail.firstOrNull()?.url,
                songs = items.map { it.asSong },
                sourceItems = items.associateBy(MediaItem::mediaId),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: PodcastContinuationFailure) {
            Timber.tag("PodcastContent").e(error, "Unable to load complete podcast episodes")
            val items = error.availableEpisodes.map { it.asPodcastMediaItem(id) }
            OnlinePlaylistContent(
                title = error.partialPage?.title,
                author = error.partialPage?.author,
                thumbnailUrl = error.partialPage?.thumbnail?.firstOrNull()?.url,
                songs = null,
                channel = error.partialPage?.owner,
                availableSongs = items.map { it.asSong },
                sourceItems = items.associateBy(MediaItem::mediaId),
                checkpoint = error.checkpoint?.let { OnlinePlaylistCheckpoint.Podcast(it) },
            )
        } catch (error: Exception) {
            Timber.tag("PodcastContent").e(error, "Unable to load complete podcast episodes")
            null
        }
    },
    playlistLoader: suspend (String) -> OnlinePlaylistContent? = { id ->
        loadOnlinePlaylistTracks(id, fetchAllowed, checkpoint as? OnlinePlaylistCheckpoint.Playlist)
    },
): OnlinePlaylistContent? {
    if (!fetchAllowed()) return null
    return if (isPodcastBrowseId(browseId)) podcastLoader(browseId) else playlistLoader(browseId)
}

private suspend fun loadOnlinePlaylistTracks(
    browseId: String,
    fetchAllowed: () -> Boolean,
    checkpoint: OnlinePlaylistCheckpoint.Playlist?,
): OnlinePlaylistContent? {
    val firstPage = checkpoint?.primary
        ?: withCurrentPlaylistBrowse(fetchAllowed) { loadPlaylistFirstPage(browseId) }.getOrElse { error ->
            if (error is CancellationException) throw error
            null
        }
        ?: return null
    val completed = checkpoint?.completedTokens.orEmpty().toMutableSet()
    var stop: PlaylistContinuationStop? = null
    val primary = if (firstPage.songsContinuation == null) firstPage else loadPlaylistContinuations(
        firstPage,
        maxPages = if (isYouTubeMix(browseId)) MIX_CONTINUATION_BATCH_SIZE else null,
        completedTokens = completed,
        onIncomplete = { stop = it },
        requestAllowed = fetchAllowed,
    )
    var web = checkpoint?.web
    val page = if (!primary.shouldTryPublicFallback) primary else loadPublicPlaylistFallback(
        browseId = browseId,
        primary = primary,
        saved = web,
        requestAllowed = fetchAllowed,
        onProgress = { web = it },
        onIncomplete = { stop = it },
    )
    val resume = if (stop == PlaylistContinuationStop.RequestFailed) {
        OnlinePlaylistCheckpoint.Playlist(primary, completed.toSet(), web)
    } else null
    return page.toOnlinePlaylistMenuContent(sourceComplete = stop == null && page.hasCompleteTracks)
        .copy(checkpoint = resume)
}

/** Keep visible songs available for Add without treating an interrupted page as a complete collection. */
internal fun PlaylistPage.toOnlinePlaylistMenuContent(sourceComplete: Boolean = hasCompleteTracks): OnlinePlaylistContent {
    val available = songs.map { it.asSong }
    return OnlinePlaylistContent(
        title = playlist.title,
        author = playlist.channel?.name,
        thumbnailUrl = playlist.thumbnail?.url,
        songs = available.takeIf { sourceComplete },
        channel = playlist.channel,
        availableSongs = available,
        sourceSongs = songs.associateBy(Innertube.SongItem::key),
        songsRatingUnknownIds = songsRatingUnknownIds,
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun onlinePlaylistMenuMediaItem(song: Song, content: OnlinePlaylistContent?, podcastFallback: String?): MediaItem =
    content?.getSourceItem(song.id)?.let { playerMenuMediaItem(it, song) }
        ?: song.asMediaItem.withPodcastSourceFallback(podcastFallback)

internal fun MediaItem.fromOnlinePlaylist(browseId: String, title: String?, thumbnail: String?): MediaItem {
    val id = browseId.removePrefix(MODIFIED_PREFIX)
    return withHistorySource(if (isPodcastBrowseId(id)) "podcast" else "youtubePlaylist", id, title, thumbnail)
}

internal suspend fun loadParentallyAllowedPlaylistShuffleSongs(
    candidates: List<Song>,
    query: (List<String>) -> Flow<List<Song>>,
): List<Song> {
    val sourceSongs = candidates.filter { menuAllowsTrack(it.title, parentalControlEnabled = true) }
    val savedSongs = menuSongRows(sourceSongs.map(Song::id), query).first()
    return overlayMenuSongs(sourceSongs, savedSongs).orEmpty()
        .filter { menuAllowsTrack(it.title, parentalControlEnabled = true) }
}

internal fun canPushPlaylistBookmark(context: Context): Boolean =
    shouldPushPlaylistChanges(
        isYouTubeSyncEnabled(), canPushToYTM(), context.preferences.getBoolean(syncPushPlaylistKey, false),
    ) && isNetworkConnected(context)
