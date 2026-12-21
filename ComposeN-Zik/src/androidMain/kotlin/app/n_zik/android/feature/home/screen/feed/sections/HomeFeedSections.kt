package app.n_zik.android.feature.home.screen.feed.sections

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import timber.log.Timber
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.library.playlists.menu.local.LocalPlaylistItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.library.songs.components.resolveSongDisplayMetadata
import app.n_zik.android.design.loading.ShimmerTransition
import app.n_zik.android.design.loading.rememberShimmerTransition
import app.n_zik.android.feature.home.screen.feed.content.ChipItemColored
import app.n_zik.android.feature.home.screen.feed.content.MoodCardPlaceholder
import app.n_zik.android.feature.home.screen.feed.content.MoodItemColored
import app.n_zik.android.feature.home.screen.loading.ProgressiveShelfItem
import app.n_zik.android.feature.home.screen.loading.ShelfPlaceholder
import app.n_zik.android.feature.home.screen.online.YtmShelfCard
import app.n_zik.android.feature.home.screen.online.YtmShelfCardPlaceholder
import app.n_zik.android.feature.home.screen.online.YtmShelfPlaceholderKind
import app.n_zik.android.feature.home.screen.online.ytmShelfCards
import app.n_zik.android.feature.home.screen.playback.moodTracks
import app.n_zik.android.feature.home.screen.playback.shortcutTracks
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.models.Song
import app.n_zik.android.data.models.library.toUiMood
import app.n_zik.android.design.items.PlaylistItem
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.SongItemPlaceholders
import app.n_zik.android.design.items.rememberSongRowArtistCredits
import app.n_zik.android.design.items.rememberSongRowMetadata
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.localHomeSection
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.HomePage

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun MyTopSection(
    showMyTopPlaylist: Boolean,
    myTopSongs: List<Song>,
    navController: NavController,
    endPaddingValues: PaddingValues,
    sectionTextModifier: Modifier,
    itemInHorizontalGridWidth: Dp,
    forcePlaceholder: Boolean = false,
) {
    val binder = LocalPlayerServiceBinder.current

    val songIds = remember(myTopSongs) { myTopSongs.map { it.id } }
    val storedRows by rememberSongRowMetadata(songIds)
    val linkedCredits by rememberSongRowArtistCredits(songIds)
    val likeStatesMap by remember(songIds) {
        LikeStateManager.getLikeStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val playlistStatesMap by remember(songIds) {
        PlaylistStateManager.getPlaylistStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    if (showMyTopPlaylist) {
        if (forcePlaceholder || myTopSongs.isNotEmpty()) {
            Timber.tag("HomeFeedSections").d("Local Section found: My Top (${myTopSongs.size} items)")
            Column {
                HomeSectionTitle(
                    title = stringResource(R.string.recommendations_personal_top_title),
                    historySection = localHomeSection("my_top"),
                    tracks = if (forcePlaceholder) null else { -> myTopSongs.map { it.asMediaItem.fromSurface(PlaybackSurface.Top) } },
                )

                LazyRow(contentPadding = endPaddingValues) {
                    if (forcePlaceholder) items(
                        myTopSongs.size.coerceAtLeast(5),
                        key = { "top_loading_$it" },
                        contentType = { "placeholder" },
                    ) {
                        ShelfPlaceholder { SongItemPlaceholders(count = 1, modifier = Modifier.width(itemInHorizontalGridWidth)) }
                    } else items(
                        items = myTopSongs.distinctBy { it.id },
                        key = { it.id },
                        contentType = { "song" }
                    ) { song ->
                        ProgressiveShelfItem(
                            song.id, modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                            placeholder = {
                                SongItemPlaceholders(count = 1, modifier = Modifier.width(itemInHorizontalGridWidth))
                            },
                        ) {
                            SongItem(
                                sourceMediaItem = { song.asMediaItem.fromSurface(PlaybackSurface.Top) },
                                song = resolveSongDisplayMetadata(song, storedRows[song.id]),
                                observeStoredMetadata = false,
                                artistCredits = linkedCredits[song.id].orEmpty(),
                                isLiked = likeStatesMap[song.id],
                                inPlaylist = playlistStatesMap[song.id],
                                navController = navController,
                                onClick = { binder?.startRadio(song.asMediaItem.fromSurface(PlaybackSurface.Top), true) },
                                modifier = Modifier.width(itemInHorizontalGridWidth),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun RewindSection(
    showRewind: Boolean,
    rewindPlaylists: List<PlaylistPreview>,
    navController: NavController,
    endPaddingValues: PaddingValues,
    sectionTextModifier: Modifier,
    playlistThumbnailSizePx: Int,
    playlistThumbnailSizeDp: Dp,
    disableScrollingText: Boolean,
    forcePlaceholder: Boolean = false,
) {
    val menuState = LocalMenuState.current
    if (showRewind) {
        if (forcePlaceholder || rewindPlaylists.isNotEmpty()) {
            Timber.tag("HomeFeedSections").d("Local Section found: Rewind (${rewindPlaylists.size} items)")
            Column {
                HomeSectionTitle(
                    title = stringResource(R.string.rewind_title),
                    historySection = localHomeSection("rewind"),
                    tracks = if (forcePlaceholder) null else { ->
                        shortcutTracks(rewindPlaylists.map {
                            HomeShortcut("playlist", it.playlist.id.toString(), it.playlist.cleanName())
                        })
                    },
                )

                if (forcePlaceholder) {
                    ShelfCardPlaceholders(emptyList(), YtmShelfPlaceholderKind.Playlist, playlistThumbnailSizeDp, endPaddingValues,
                        cardCount = rewindPlaylists.size)
                } else LazyRow(contentPadding = endPaddingValues) {
                    items(
                        items = rewindPlaylists.distinctBy { it.playlist.id },
                        key = { it.playlist.id },
                        contentType = { "rewindPlaylist" }
                    ) { preview ->
                        ProgressiveShelfItem(
                            preview.playlist.id, modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                            placeholder = {
                                YtmShelfCardPlaceholder(
                                    YtmShelfCard(YtmShelfPlaceholderKind.Playlist), playlistThumbnailSizeDp, playlistThumbnailSizeDp,
                                )
                            },
                        ) {
                            // Reuse the library card for the cover collage and origin badge.
                            PlaylistItem(
                                playlist = preview,
                                thumbnailSizePx = playlistThumbnailSizePx,
                                thumbnailSizeDp = playlistThumbnailSizeDp,
                                alternative = true,
                                modifier = Modifier
                                    .clip(uiRoundnessShape())
                                    .combinedClickable(
                                        onClick = {
                                            navController.navigate("${NavRoutes.localPlaylist.name}/${preview.playlist.id}")
                                        },
                                        onLongClick = {
                                            menuState.display {
                                                LocalPlaylistItemMenu(
                                                    navController = navController,
                                                    playlistPreview = preview
                                                ).MenuComponent()
                                            }
                                        }
                                    ),
                                isYoutubePlaylist = preview.playlist.isYoutubePlaylist,
                                isEditable = preview.playlist.isEditable,
                                disableScrollingText = disableScrollingText
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun rememberMoodSlots(count: Int, pending: Boolean, forced: Boolean): List<ShimmerTransition> {
    // Own each transition above lazy composition so returning cells never replay their entrance.
    val slots = List(maxOf(count, 8)) { index ->
        rememberShimmerTransition(forced || (pending && index >= count))
    }
    return slots.take(maxOf(count, slots.indexOfLast { it.placeholderVisible } + 1))
}

@Composable
private fun MoodGrid(
    slots: List<ShimmerTransition>,
    padding: PaddingValues,
    title: (Int) -> String?,
    content: @Composable (Int) -> Unit,
) {
    LazyHorizontalGrid(
        rows = GridCells.Fixed(4),
        flingBehavior = ScrollableDefaults.flingBehavior(),
        contentPadding = padding,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Dimensions.itemsVerticalPadding - moodCardInset)
            .height(Dimensions.itemsVerticalPadding * 4 * 8)
    ) {
        items(slots.size, key = { it }, contentType = { "mood" }) { index ->
            val slot = slots[index]
            Box {
                slot.SlotContent(Modifier) { content(index) }
                slot.Placeholder { MoodCardPlaceholder(title = title(index)) }
            }
        }
    }
}

@UnstableApi
@Composable
fun MoodsSection(
    homePageInit: HomePage?,
    onChipClick: (Innertube.Chip) -> Unit,
    gridsContentPadding: PaddingValues,
    displayedSectionTitles: MutableSet<String>,
    pendingItems: Boolean = false,
    forcePlaceholder: Boolean = false,
) {
    val chips = homePageInit?.chips.orEmpty()
    val slots = rememberMoodSlots(chips.size, pendingItems, forcePlaceholder)
    if (slots.isEmpty()) return
    displayedSectionTitles.add("Moods")
    Column {
        HomeSectionTitle(
            title = stringResource(R.string.recommendations_moods_title),
            historySection = localHomeSection("moods"),
            tracks = if (forcePlaceholder) null else { -> moodTracks(chips.map { it.toUiMood() }) },
            verticalPadding = 12.dp,
        )
        MoodGrid(slots, gridsContentPadding, { chips.getOrNull(it)?.title }) { index ->
            val chip = chips.getOrNull(index)
            if (chip != null) key(chip) {
                ChipItemColored(chip = chip, onClick = { onChipClick(chip) })
            }
        }
    }
}

@UnstableApi
@Composable
fun MoodsAndGenresSection(
    showMoodsAndGenres: Boolean,
    discoverPageInit: Innertube.DiscoverPage?,
    onMoodClick: (Innertube.Mood.Item) -> Unit,
    navController: NavController,
    gridsContentPadding: PaddingValues,
    displayedSectionTitles: MutableSet<String>,
    forcePlaceholder: Boolean = false,
) {
    if (!showMoodsAndGenres) return
    val moods = discoverPageInit?.moods.orEmpty()
    val slots = rememberMoodSlots(moods.size, pending = false, forced = forcePlaceholder)
    if (slots.isEmpty()) return
    displayedSectionTitles.add("Moods and genres")
    displayedSectionTitles.add("Moods & genres")
    Column {
        HomeSectionTitle(
            title = stringResource(R.string.recommendations_moods_and_genres_title),
            historySection = localHomeSection("moods_genres"),
            tracks = if (forcePlaceholder) null else { -> moodTracks(moods.map { it.toUiMood() }) },
            onClick = { navController.navigate(NavRoutes.moodsPage.name) },
            verticalPadding = 12.dp,
        )
        val sorted = moods.sortedBy { it.title }
        MoodGrid(slots, gridsContentPadding, { sorted.getOrNull(it)?.title }) { index ->
            val mood = sorted.getOrNull(index)
            if (mood != null) key(mood) {
                MoodItemColored(mood = mood, onClick = {
                    mood.endpoint.browseId?.let { onMoodClick(mood) }
                })
            }
        }
    }
}

@Composable
internal fun ShelfCardPlaceholders(
    entries: List<Innertube.Item>,
    fallback: YtmShelfPlaceholderKind,
    thumbnailSize: Dp,
    contentPadding: PaddingValues,
    cardCount: Int = entries.size,
) {
    val cards = if (entries.isNotEmpty()) ytmShelfCards(entries) else listOf(YtmShelfCard(fallback))
    LazyRow(contentPadding = contentPadding) {
        items(
            cardCount.takeIf { it > 0 } ?: 5,
            key = { "shelf_loading_$it" },
            contentType = { "placeholder" },
        ) { index ->
            ShelfPlaceholder {
                YtmShelfCardPlaceholder(cards[index % cards.size], thumbnailSize, thumbnailSize, item = entries.getOrNull(index))
            }
        }
    }
}
