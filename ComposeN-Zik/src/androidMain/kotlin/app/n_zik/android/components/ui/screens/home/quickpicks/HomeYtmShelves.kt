package app.n_zik.android.components.ui.screens.home.quickpicks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.navigation.NavController

import app.n_zik.android.R
import app.n_zik.innertube.requests.HomePage

internal data class YtmShelf(
    val title: Int,
    val terms: List<String>,
    val excludedTerm: String? = null,
    val placeholder: YtmShelfPlaceholderKind = YtmShelfPlaceholderKind.Album,
    val metadataLines: Int = if (placeholder == YtmShelfPlaceholderKind.Video) 1 else 0,
) {
    fun matchesTitle(title: String): Boolean =
        terms.any { title.contains(it, ignoreCase = true) } &&
            excludedTerm?.let { title.contains(it, ignoreCase = true) } != true
}

internal val youtubeShelves = mapOf(
    "playlists_might_like" to YtmShelf(
        R.string.recommendations_playlists_title, listOf("Playlist you might like"),
        placeholder = YtmShelfPlaceholderKind.Playlist,
    ),
    "fresh_finds_old_favorites" to YtmShelf(
        R.string.recommendations_fresh_finds_old_favorites_title, listOf("Fresh finds", "Old favorites"),
    ),
    "mixed_for_you" to YtmShelf(R.string.recommendations_mixed_for_you_title, listOf("Mixed for you")),
    "forgotten_favorites" to YtmShelf(R.string.recommendations_forgotten_favorites_title, listOf("Forgotten favorites")),
    "your_daily_discover" to YtmShelf(R.string.recommendations_daily_discover_title, listOf("Your daily discover")),
    "fresh_new_music" to YtmShelf(
        R.string.recommendations_fresh_new_music_title, listOf("Fresh new music"),
        placeholder = YtmShelfPlaceholderKind.Playlist,
    ),
    "new_releases" to YtmShelf(
        R.string.recommendations_new_releases_title, listOf("New release"),
        excludedTerm = "Fresh new music",
        metadataLines = 1,
    ),
    "albums_for_you" to YtmShelf(R.string.recommendations_albums_for_you_title, listOf("Albums for you")),
    "todays_biggest_hits" to YtmShelf(R.string.recommendations_todays_biggest_hits_title, listOf("Today's biggest hits")),
    "all_hits" to YtmShelf(R.string.recommendations_all_hits_title, listOf("All hits")),
    "featured_playlists" to YtmShelf(
        R.string.recommendations_featured_playlists_title, listOf("Featured playlists"),
        placeholder = YtmShelfPlaceholderKind.Playlist,
    ),
    "trending_community_playlists" to YtmShelf(
        R.string.recommendations_trending_community_playlists_title, listOf("Trending community playlists"),
        placeholder = YtmShelfPlaceholderKind.Playlist,
    ),
    "from_the_community" to YtmShelf(
        R.string.recommendations_community_title, listOf("From the community"),
        placeholder = YtmShelfPlaceholderKind.Playlist,
    ),
    "trending_songs_for_you" to YtmShelf(
        R.string.recommendations_trending_songs_title, listOf("Trending songs for you"),
        placeholder = YtmShelfPlaceholderKind.Song,
    ),
    "top_music_videos" to YtmShelf(
        R.string.recommendations_top_music_videos_title, listOf("Top music videos"),
        placeholder = YtmShelfPlaceholderKind.Video,
    ),
    "cover_and_remixes" to YtmShelf(
        R.string.recommendations_covers_and_remixes_title, listOf("Cover", "remix"),
    ),
    "trending_in_shorts" to YtmShelf(
        R.string.recommendations_trending_shorts_title, listOf("Trending in Shorts"),
        placeholder = YtmShelfPlaceholderKind.Video,
    ),
    "music_videos_for_you" to YtmShelf(
        R.string.recommendations_music_videos_title, listOf("Music videos for you"),
        placeholder = YtmShelfPlaceholderKind.Video,
    ),
    "live_performances" to YtmShelf(
        R.string.recommendations_live_performances_title, listOf("Live performances"),
        placeholder = YtmShelfPlaceholderKind.Video,
    ),
)

private val dedicatedBrowseIds = setOf("FEmusic_new_releases_albums", "FEmusic_charts", "FEmusic_moods_and_genres")
private val dedicatedTitles = listOf(
    "Quick picks", "Charts", "New albums", "Related albums", "Similar artists", "Moods", "Genre",
)

internal fun HomePage?.homeShelvesPending(refreshing: Boolean, hasResult: Boolean): Boolean =
    !hasResult && (this == null || refreshing && !isComplete)

internal fun HomePage.availableShelves(): HomePage = copy(
    sections = sections.mapNotNull { section ->
        val items = section.items.filterNotNull().filter { !it.shelfKey().isNullOrBlank() }.distinctBy { it.key }
        if (items.isEmpty()) null else section.copy(items = items)
    },
)

internal fun HomePage.genericShelves(): HomePage = copy(
    sections = sections.filterNot { section ->
        section.endpoint?.browseId in dedicatedBrowseIds ||
            dedicatedTitles.any { section.title.contains(it, ignoreCase = true) } ||
            youtubeShelves.values.any { it.matchesTitle(section.title) }
    },
)

internal fun pendingGenericShelfCount(received: Int, pending: Boolean): Int =
    if (pending) (4 - received).coerceAtLeast(0) else 0

internal class HomeYtmShelves(
    private val sections: List<HomePage.Section>,
    private val showShelf: Map<String, () -> Boolean>,
    private val homePending: Boolean,
    private val forceShimmer: Boolean,
    private val railWidth: Dp,
    private val albumThumbnailSizePx: Int,
    private val albumThumbnailSizeDp: Dp,
    private val songThumbnailSizePx: Int,
    private val songThumbnailSizeDp: Dp,
    private val playlistThumbnailSizePx: Int,
    private val playlistThumbnailSizeDp: Dp,
    private val disableScrollingText: () -> Boolean,
    private val endPaddingValues: PaddingValues,
    private val navController: NavController,
    private val onAlbumClick: (String) -> Unit,
    private val onArtistClick: (String) -> Unit,
    private val onPlaylistClick: (String) -> Unit,
    private val displayedSectionTitles: MutableSet<String>,
) {
    fun addItem(scope: LazyListScope, sectionId: String) {
        val shelf = youtubeShelves[sectionId] ?: return
        val isEnabled = showShelf.getValue(sectionId)
        scope.item(key = sectionId, contentType = "ytm_shelf") {
            val available = sections.any { shelf.matchesTitle(it.title) }
            AnimatedVisibility(
                visible = isEnabled() && (forceShimmer || homePending || available),
                modifier = Modifier.animateItem(),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                YtmSectionByTitle(
                    ytmSections = sections,
                    titlePredicate = shelf::matchesTitle,
                    titleOverride = stringResource(shelf.title),
                    sectionId = sectionId,
                    itemInHorizontalGridWidth = railWidth,
                    albumThumbnailSizePx = albumThumbnailSizePx,
                    albumThumbnailSizeDp = albumThumbnailSizeDp,
                    songThumbnailSizePx = songThumbnailSizePx,
                    songThumbnailSizeDp = songThumbnailSizeDp,
                    playlistThumbnailSizePx = playlistThumbnailSizePx,
                    playlistThumbnailSizeDp = playlistThumbnailSizeDp,
                    disableScrollingText = disableScrollingText(),
                    endPaddingValues = endPaddingValues,
                    navController = navController,
                    onAlbumClick = onAlbumClick,
                    onArtistClick = onArtistClick,
                    onPlaylistClick = onPlaylistClick,
                    displayedSectionTitles = displayedSectionTitles,
                    isLoading = homePending,
                    showTitle = true,
                    emptyPlaceholderKind = shelf.placeholder,
                    emptyMetadataLines = shelf.metadataLines,
                    forcePlaceholder = forceShimmer,
                )
            }
        }
    }
}
