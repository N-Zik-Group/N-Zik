package app.n_zik.android.components.ui.screens.home.quickpicks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

import app.n_zik.android.utils.localHomeSection
import app.n_zik.android.utils.PlaybackSurface
import app.n_zik.android.utils.fromSurface
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.models.toUiMood
import app.n_zik.android.components.SongItem
import app.n_zik.android.components.menu.playlist.LocalPlaylistItemMenu
import app.n_zik.android.components.rememberSongRowArtistCredits
import app.n_zik.android.components.rememberSongRowMetadata
import app.n_zik.android.components.song.resolveSongDisplayMetadata
import app.n_zik.android.core.database.LikeStateManager
import app.n_zik.android.core.database.PlaylistStateManager
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.models.PlaylistPreview
import app.n_zik.android.models.Song
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.ui.components.ShimmerHost
import app.n_zik.android.ui.items.PlaylistItem
import app.n_zik.android.ui.items.SongItemPlaceholders
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.HomePage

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
                    if (forcePlaceholder) items(myTopSongs.size.coerceAtLeast(5)) {
                        SongItemPlaceholders(count = 1, modifier = Modifier.width(itemInHorizontalGridWidth))
                    } else items(
                        items = myTopSongs.distinctBy { it.id },
                        key = { it.id },
                        contentType = { "song" }
                    ) { song ->
                        ProgressiveShelfItem(
                            song.id, modifier = Modifier.animateItem(),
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
            } // Column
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
                            preview.playlist.id, modifier = Modifier.animateItem(),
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
            } // Column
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
    if (forcePlaceholder || homePageInit?.chips != null) {
        val chips = homePageInit?.chips.orEmpty()
        if (forcePlaceholder || chips.isNotEmpty()) {
            displayedSectionTitles.add("Moods")
            Column {
                HomeSectionTitle(
                    title = stringResource(R.string.recommendations_moods_title),
                    historySection = localHomeSection("moods"),
                    tracks = if (forcePlaceholder) null else { -> moodTracks(chips.map { it.toUiMood() }) },
                    verticalPadding = 12.dp,
                )

                LazyHorizontalGrid(
                    rows = GridCells.Fixed(4),
                    flingBehavior = ScrollableDefaults.flingBehavior(),
                    contentPadding = gridsContentPadding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Dimensions.itemsVerticalPadding - moodCardInset)
                        .height(Dimensions.itemsVerticalPadding * 4 * 8)
                ) {
                    if (forcePlaceholder) items(chips.size.takeIf { it > 0 } ?: 8) { index ->
                        MoodCardPlaceholder(title = chips.getOrNull(index)?.title)
                    } else items(chips, key = { it.hashCode() }, contentType = { "chip" }) { chip ->
                        ChipItemColored(chip = chip, onClick = { onChipClick(chip) }, modifier = Modifier.animateItem())
                    }
                    if (!forcePlaceholder) items(pendingShelfSlots(chips.size, 8, pendingItems)) {
                        MoodCardPlaceholder()
                    }
                }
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
    if (showMoodsAndGenres) {
        val moods = discoverPageInit?.moods.orEmpty()
        if (forcePlaceholder || moods.isNotEmpty()) {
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

                val moodAngGenresLazyGridState = rememberLazyGridState()
                LazyHorizontalGrid(
                    state = moodAngGenresLazyGridState,
                    rows = GridCells.Fixed(4),
                    flingBehavior = ScrollableDefaults.flingBehavior(),
                    contentPadding = gridsContentPadding,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Dimensions.itemsVerticalPadding - moodCardInset)
                        .height(Dimensions.itemsVerticalPadding * 4 * 8)
                ) {
                    if (forcePlaceholder) items(moods.size.takeIf { it > 0 } ?: 8) { index ->
                        MoodCardPlaceholder(title = moods.getOrNull(index)?.title)
                    } else items(
                        items = moods.sortedBy { it.title },
                        key = { it.endpoint.params ?: it.title },
                        contentType = { "mood" }
                    ) {
                        MoodItemColored(
                            mood = it,
                            onClick = { it.endpoint.browseId?.let { _ -> onMoodClick(it) } },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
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
        items(cardCount.takeIf { it > 0 } ?: 5, contentType = { "placeholder" }) { index ->
            ShimmerHost {
                YtmShelfCardPlaceholder(cards[index % cards.size], thumbnailSize, thumbnailSize, item = entries.getOrNull(index))
            }
        }
    }
}
