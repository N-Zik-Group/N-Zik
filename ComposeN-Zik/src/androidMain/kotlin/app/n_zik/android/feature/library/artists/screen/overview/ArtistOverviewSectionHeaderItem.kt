package app.n_zik.android.feature.library.artists.screen.overview

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.util.fastAll
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import app.n_zik.android.R
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.design.collection.CollectionRetryStatus
import app.n_zik.android.feature.library.artists.screen.playback.ArtistPlaybackSource
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.artist.ArtistSection

internal fun ArtistSection.playableOverviewItems(visibleItems: List<Innertube.Item>): List<Innertube.Item> {
    val visibleVideoIds = visibleItems.filterIsInstance<Innertube.VideoItem>().mapTo(hashSetOf()) { it.key }
    return items.filter { it !is Innertube.VideoItem || it.key in visibleVideoIds }
}

@UnstableApi
internal fun LazyListScope.artistOverviewSectionHeaderItem(
    source: ArtistPlaybackSource,
    section: ArtistSection,
    sectionSongs: List<Song>,
    sectionItems: List<Innertube.Item>,
    query: String,
    itemSelector: ItemSelector<Song>,
    sectionTextModifier: Modifier,
    binder: PlayerServiceModern.Binder?,
    sectionLoadingId: () -> String?,
    scope: CoroutineScope,
    mixForShuffle: (List<MediaItem>) -> List<MediaItem>,
    navController: NavController,
    onSectionLoadingIdChange: (String?) -> Unit,
    onRetryInlineSection: () -> Unit,
) {
    val matchingSongs = if (query.isNotBlank() || itemSelector.isActive) {
        itemSelector.actionTargets(sectionSongs, Song::id, Song::id, selectionOrder = true)
    } else null
    val playableItems = sectionPlaybackItems(itemSelector, query, section, sectionItems)
    item(key = "artist-section:${section.title}") {
        val context = LocalContext.current
        val sectionId = section.title
        val canPlaySection = !matchingSongs.isNullOrEmpty() || playableItems.any {
            it !is Innertube.ArtistItem
        }
        val browseId = section.moreEndpoint?.browseId?.takeIf { query.isBlank() }
        ArtistOverviewSectionHeader(
            title = section.title,
            modifier = sectionTextModifier.fillMaxWidth().animateItem(),
            canPlaySection = canPlaySection,
            isSectionLoading = canPlaySection && sectionLoadingId() == sectionId,
            playbackEnabled = binder != null,
            onShuffle = {
                launchArtistSectionPlayback(scope, source, section, matchingSongs, playableItems, binder, context, mixForShuffle) {
                    onSectionLoadingIdChange(if (it) sectionId else null)
                }
            },
            onPlay = {
                launchArtistSectionPlayback(scope, source, section, matchingSongs, playableItems, binder, context) {
                    onSectionLoadingIdChange(if (it) sectionId else null)
                }
            },
            onMore = browseId?.let { id ->
                { openArtistSection(section, id, navController, source) }
            },
        )
        if (query.isBlank() && section.continuation != null && section.moreEndpoint?.browseId.isNullOrBlank()) {
            CollectionRetryStatus(
                message = stringResource(R.string.common_load_failed),
                onRetry = onRetryInlineSection.takeIf { section.canResumeInlineItems },
            )
        }
    }
}

private fun sectionPlaybackItems(
    itemSelector: ItemSelector<Song>,
    query: String,
    section: ArtistSection,
    sectionItems: List<Innertube.Item>,
): List<Innertube.Item> = when {
    itemSelector.isActive -> emptyList()
    query.isBlank() -> section.playableOverviewItems(sectionItems)
    else -> sectionItems
}

private fun openArtistSection(
    section: ArtistSection,
    browseId: String,
    navController: NavController,
    source: ArtistPlaybackSource,
) {
    val params = section.moreEndpoint?.params?.takeIf(String::isNotBlank)
    val path = params?.let { value -> "$browseId?params=${Uri.encode(value)}" } ?: browseId
    val route: NavRoutes = if (section.items.fastAll { it is Innertube.SongItem })
        NavRoutes.playlist
    else if (section.items.fastAll { it is Innertube.AlbumItem })
        NavRoutes.artistAlbums
    else if (section.items.fastAll { it is Innertube.VideoItem })
        NavRoutes.artistVideos
    else if (section.items.fastAll { it is Innertube.PlaylistItem })
        NavRoutes.artistPlaylists
    else
        return

    if (route == NavRoutes.artistVideos) {
        navController.currentBackStackEntry?.savedStateHandle
            ?.set(ArtistPlaybackSource.VIDEO_ORIGIN, source.videoOrigin(browseId))
    }
    route.navigateHere(navController, path)
}
