package app.n_zik.android.ui.screens.podcast

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.media3.common.MediaItem
import androidx.navigation.NavController
import app.n_zik.android.components.podcast.PodcastEmptyEpisodes
import app.n_zik.android.components.song.resolveSongDisplayMetadata
import app.n_zik.android.components.tab.controls.ItemSelector
import app.n_zik.android.components.ui.loading.LazyShimmer
import app.n_zik.android.components.ui.loading.ShimmerRows
import app.n_zik.android.components.ui.swipe.SwipeablePlaylistItem
import app.n_zik.android.core.database.collectionFavoriteSongId
import app.n_zik.android.models.Info
import app.n_zik.android.models.Song
import app.n_zik.android.ui.items.FullSongListPlaceholderCount
import app.n_zik.android.ui.items.SongItem
import app.n_zik.android.ui.items.SongItemPlaceholder
import app.n_zik.android.utils.media.asPodcastMediaItem
import app.n_zik.android.utils.media.asSong
import app.n_zik.innertube.Innertube

@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.podcastEpisodeRows(
    rowFade: ShimmerRows,
    rowModifier: Modifier,
    showEmptyEpisodes: Boolean,
    showLoadingEpisodes: Boolean,
    showShimmer: Boolean,
    visibleEpisodes: List<Triple<String, Int, Innertube.Podcast.EpisodeItem>>,
    browseId: String,
    storedEpisode: (String) -> Song?,
    creditsFor: (String) -> List<Info>,
    navController: NavController,
    itemSelector: ItemSelector<Song>,
    onPlayNext: (MediaItem) -> Unit,
    onDownload: (MediaItem) -> Unit,
    onEnqueue: (MediaItem) -> Unit,
    onShowMenu: (Song, MediaItem) -> Unit,
    onPlayEpisode: (Int) -> Unit,
) {
    if (showEmptyEpisodes) {
        item(key = "empty-episodes", contentType = "empty-episodes") {
            Box(rowModifier) { PodcastEmptyEpisodes() }
        }
    }

    if (showLoadingEpisodes) {
        items(FullSongListPlaceholderCount, key = { "episode-loading-$it" }) {
            LazyShimmer(rowFade) { SongItemPlaceholder() }
        }
    }
    itemsIndexed(
        items = visibleEpisodes,
        key = { _, (key, _, _) -> if (showShimmer) "episode-preview:$key" else key },
    ) { _, (_, sourceIndex, song) ->
        if (showShimmer) {
            LazyShimmer(rowFade) { SongItemPlaceholder(title = song.title, artist = song.author) }
            return@itemsIndexed
        }
        val episodeMedia = remember(song, browseId) { song.asPodcastMediaItem(browseId) }

        SwipeablePlaylistItem(
            mediaItem = episodeMedia,
            modifier = Modifier.animateItem(fadeInSpec = null).then(rowModifier),
            onPlayNext = {
                onPlayNext(episodeMedia)
            },
            onDownload = {
                onDownload(episodeMedia)
            },
            onEnqueue = {
                onEnqueue(episodeMedia)
            }
        ) {
            val episode = resolveSongDisplayMetadata(
                episodeMedia.asSong, storedEpisode(collectionFavoriteSongId(song.videoId)),
            )
            SongItem(
                song = episode,
                observeStoredMetadata = false,
                artistCredits = creditsFor(episode.id),
                sourceMediaItem = { episodeMedia },
                itemSelector = itemSelector,
                navController = navController,
                onLongClick = { onShowMenu(episode, episodeMedia) },
                onClick = {
                    if (itemSelector.isActive) {
                        itemSelector.toggle(episode, Song::id)
                    } else {
                        onPlayEpisode(sourceIndex)
                    }
                },
            )
        }
    }
}
