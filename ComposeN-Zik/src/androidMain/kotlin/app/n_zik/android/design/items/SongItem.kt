package app.n_zik.android.design.items

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.distinctUntilChanged

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.localTrackTag
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.metadata.hasExplicitClearPrefix
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.playlistindicatorKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.design.feedback.selectionCheckbox
import app.n_zik.android.design.glass.queue.GlassSongRowSurface
import app.n_zik.android.design.icons.getDislikedIcon
import app.n_zik.android.design.icons.getLikedIcon
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.design.menu.entries.MenuMetadataText
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.favoritesOverlay
import app.n_zik.android.design.styling.medium
import app.n_zik.android.design.styling.secondary
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.theme.options.LibraryDisplay
import app.n_zik.android.feature.library.songs.components.rememberSongDisplayMetadata
import app.n_zik.android.feature.library.songs.components.songArtistDisplayLabel
import app.n_zik.android.feature.library.songs.menu.SongItemMenu
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.currentMediaItemIdAsState
import app.n_zik.android.playback.services.isLocal

@Composable
fun SongText(
    text: String,
    style: TextStyle,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    modifier: Modifier = Modifier,
    animateChanges: Boolean = false,
) {
    if (animateChanges) {
        MenuMetadataText(text, style, modifier, overflow = overflow)
    } else {
        BasicText(text, modifier, style, overflow = overflow, maxLines = 1)
    }
}

/** A long press opens the song menu unless [onLongClick] overrides it. */
@UnstableApi
@ExperimentalFoundationApi
@Composable
fun SongItem(
    song: Song,
    itemSelector: ItemSelector<Song>? = null,
    navController: NavController? = null,
    isRecommended: Boolean = false,
    isLiked: Boolean? = null,
    inPlaylist: Boolean? = null,
    modifier: Modifier = Modifier,
    backgroundColor: Color = colorPalette().background0,
    showThumbnail: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    trailingContent: @Composable (RowScope.() -> Unit)? = null,
    thumbnailOverlay: @Composable BoxScope.() -> Unit = {},
    observeLikeState: Boolean = isLiked == null,
    observeStoredMetadata: Boolean = true,
    playbackAlbumId: String? = null,
    playbackAlbumTitle: String? = null,
    podcastBrowseId: String? = null,
    sourceMediaItem: (() -> MediaItem)? = null,
    artistTextOverride: String? = null,
    artistCredits: List<Info>? = null,
    animateMetadataChanges: Boolean = false,
    onMenuDestinationOpened: (() -> Unit)? = null,
    belowArtist: (@Composable () -> Unit)? = null,
    playbackExplicit: Boolean = false,
    fallbackIfAbsent: Boolean = false,
    display: LibraryDisplay = LibraryDisplay.STANDARD,
    onClick: () -> Unit = {}
) {
    val preview = LocalThemePreview.current
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
    val hapticFeedback = LocalHapticFeedback.current

    val colorPalette = colorPalette()
    val playerGeneration by binder?.playerUpdateTrigger?.collectAsStateWithLifecycle(0)
        ?: remember { mutableStateOf(0) }
    // Crossfade swaps the player without replacing the binder. Reset the remembered ID too.
    val player = remember(binder, playerGeneration, preview) { preview?.player ?: binder?.player }
    val currentMediaId by player?.currentMediaItemIdAsState(player) ?: remember { mutableStateOf<String?>(null) }
    val isPlaying = currentMediaId == song.id
    val rowShape = uiRoundnessShape()
    val artwork = songArtwork(display, showThumbnail)
    val clipShape = rowShape.withMediaArtwork(artwork)

    val displaySong = rememberDisplayedSong(song, preview != null, observeStoredMetadata)
    val displayArtist = songRowArtist(
        song, displaySong, artistTextOverride, artistCredits, observeStoredMetadata, sourceMediaItem,
    )

    val menu = if (preview == null && navController != null && onLongClick == null) {
        SongItemMenu(
            navController, displaySong, playbackAlbumId, playbackAlbumTitle, podcastBrowseId, sourceMediaItem,
            onMenuDestinationOpened = onMenuDestinationOpened,
        )
    } else null
    GlassSongRowSurface(backgroundColor, if (isPlaying) colorPalette.favoritesOverlay else null,
        rowShape, modifier = modifier.fillMaxWidth()) { rowBackground ->
        LibrarySongLayout(
            display = display,
            modifier = Modifier.fillMaxWidth()
                .clip(clipShape)
                .then(rowBackground)
                .clip(clipShape)
                .combinedClickable(
                    interactionSource = null,
                    indication = mediaPressIndication(rowShape, artwork),
                    onClick = onClick,
                    onLongClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick?.invoke()
                        menu?.openMenu()
                    },
                ),
            artwork = {
                if (showThumbnail) SongRowThumbnail(displaySong, fallbackIfAbsent)
                if (isPlaying) NowPlayingSongIndicator(mediaId = displaySong.id, player = player)
                thumbnailOverlay()
                SongLikeBadge(displaySong, preview == null && observeLikeState, isLiked)
            },
            details = { contentWidth ->
                Column(
                    horizontalAlignment = if (display.isGrid) Alignment.CenterHorizontally else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = contentWidth,
                ) {
                    SongMetadataLine(stacked = display.isGrid, leading = true, text = { width ->
                        val title = songRowLabel(displaySong.title, displaySong.isLocal)
                        val safeTitle = title ?: stringResource(R.string.metadata_unknown_title)
                        SongText(
                            text = cleanPrefix(safeTitle),
                            animateChanges = animateMetadataChanges,
                            style = typography().xs.semiBold,
                            modifier = width.conditional(!disableScrollingText) {
                                basicMarquee(iterations = Int.MAX_VALUE)
                            }
                        )
                    }) {
                        SongRowIndicators(displaySong, isRecommended, navController, preview != null, inPlaylist, playbackExplicit)
                    }
                    SongMetadataLine(stacked = display.isGrid, text = { width ->
                        val artistsText = songRowLabel(displayArtist, displaySong.isLocal)
                        val safeArtists = artistsText ?: stringResource(R.string.metadata_unknown_artist)
                        SongText(
                            text = safeArtists,
                            animateChanges = animateMetadataChanges,
                            style = typography().xs.semiBold.secondary,
                            overflow = TextOverflow.Clip,
                            modifier = width.conditional(!disableScrollingText) {
                                basicMarquee(iterations = Int.MAX_VALUE)
                            }
                        )
                    }) {
                        SongDurationAndSource(song, displaySong, display, animateMetadataChanges, colorPalette, context)
                    }
                    belowArtist?.invoke()
                }
            },
            controls = {
                SongSelectionControl(itemSelector, song)

                trailingContent?.invoke(this)
            },
        )
    }
}

@Composable
private fun rememberDisplayedSong(song: Song, previewing: Boolean, observeStoredMetadata: Boolean): Song {
    if (previewing || !observeStoredMetadata) return song
    val storedSongs = remember(song.id) { Database.songTable.findById(song.id).distinctUntilChanged() }
    return rememberSongDisplayMetadata(song, storedSongs)
}

@Composable
private fun songRowArtist(
    song: Song,
    displaySong: Song,
    artistTextOverride: String?,
    artistCredits: List<Info>?,
    observeStoredMetadata: Boolean,
    sourceMediaItem: (() -> MediaItem)?,
): String {
    val storedCredits = if (artistTextOverride == null && artistCredits == null && observeStoredMetadata) {
        val ids = remember(song.id) { listOf(song.id) }
        rememberSongRowArtistCredits(ids).value[song.id].orEmpty()
    } else artistCredits.orEmpty()
    return artistTextOverride ?: songArtistDisplayLabel(displaySong, storedCredits, sourceMediaItem?.invoke())
}

@Composable
private fun songArtwork(display: LibraryDisplay, showThumbnail: Boolean): MediaArtwork? {
    if (!showThumbnail) return null
    val side = if (display.isGrid) 8.dp else 16.dp
    return MediaArtwork(thumbnailShape(), display.artworkSize, display.isGrid, side = side)
}

@Composable
private fun SongRowThumbnail(displaySong: Song, fallbackIfAbsent: Boolean) {
    val isCustomImage = displaySong.thumbnailUrl?.let {
        it.startsWith("file://") || it.contains("app_covers") || it.startsWith(MODIFIED_PREFIX)
    } == true

    ImageCacheFactory.Thumbnail(
        thumbnailUrl = displaySong.thumbnailUrl,
        fallbackIfAbsent = fallbackIfAbsent,
        contentScale = if (isCustomImage) ContentScale.Crop else ContentScale.FillHeight
    )
}

@Composable
private fun BoxScope.SongLikeBadge(displaySong: Song, observeLikeState: Boolean, isLiked: Boolean?) {
    val likeState = if (observeLikeState) {
        remember(displaySong.id) {
            Database.songTable.likeState(displaySong.id).distinctUntilChanged()
        }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA).value
    } else isLiked

    if (likeState != null)
        HeaderIconButton(
            onClick = {},
            icon = if (likeState) getLikedIcon() else getDislikedIcon(),
            color = if (!likeState) colorPalette().red else colorPalette().favoritesIcon,
            iconSize = 12.dp,
            placementModifier = Modifier
                .align(Alignment.BottomStart)
                .absoluteOffset(x = (-8).dp)
        )
}

private fun songRowLabel(text: String, local: Boolean): String? =
    if (local) localTrackTag(text) else text.takeUnless { it.isBlank() || it == "null" }

@ExperimentalFoundationApi
@Composable
private fun SongRowIndicators(
    displaySong: Song,
    isRecommended: Boolean,
    navController: NavController?,
    previewing: Boolean,
    inPlaylist: Boolean?,
    playbackExplicit: Boolean,
) {
    if (isRecommended)
        object : SongIndicator {
            override val iconId: Int = R.drawable.smart_shuffle
        }.ToolBarButton()

    val showInPlaylistIndicator by rememberPreference(playlistindicatorKey, false)
    val isInPlaylistScreen = navController != null && NavRoutes.localPlaylist.isHere(navController)
    if (!previewing && showInPlaylistIndicator && !isInPlaylistScreen) {
        val isExistedInAPlaylist by if (inPlaylist != null) {
            remember(inPlaylist) { mutableStateOf(inPlaylist) }
        } else {
            remember(displaySong.id) {
                Database.songPlaylistMapTable.isMapped(displaySong.id)
            }.collectAsStateWithLifecycle(initialValue = false, context = NzikDispatchers.DATA)
        }

        if (isExistedInAPlaylist)
            object : SongIndicator {
                override val iconId: Int = R.drawable.playlist
            }.ToolBarButton()
    }

    if (showsExplicitBadge(displaySong.title, playbackExplicit))
        object : SongIndicator {
            override val iconId: Int = R.drawable.explicit
        }.ToolBarButton()
}

@UnstableApi
@Composable
private fun RowScope.SongDurationAndSource(
    song: Song,
    displaySong: Song,
    display: LibraryDisplay,
    animateMetadataChanges: Boolean,
    colorPalette: ColorPalette,
    context: Context,
) {
    SongText(
        text = displaySong.durationText ?: "--:--",
        animateChanges = animateMetadataChanges,
        style = typography().xxs.secondary.medium,
        modifier = if (display.isGrid) Modifier else Modifier.padding(top = 4.dp, start = 5.dp),
    )

    Spacer(if (display.isGrid) Modifier.weight(1f) else Modifier.padding(horizontal = 4.dp))

    if (song.isLocal) {
        Icon(
            painter = painterResource(R.drawable.folder),
            contentDescription = stringResource(R.string.library_on_device_title),
            tint = colorPalette.textSecondary,
            modifier = Modifier.size(20.dp),
        )
    } else {
        SongRowDownloadIndicator(song.id) {
            MyDownloadHelper.handleDownload(context, displaySong, true)
        }
    }
}

@Composable
private fun SongSelectionControl(itemSelector: ItemSelector<Song>?, song: Song) {
    if (itemSelector?.isActive == true) {
        val checked = itemSelector.isSelected(song, Song::id)
        Icon(
            painter = painterResource(if (checked) R.drawable.checked_filled else R.drawable.unchecked_outline),
            contentDescription = stringResource(R.string.common_action_select),
            tint = if (checked) colorPalette().accent else colorPalette().text,
            modifier = Modifier
                .selectionCheckbox(checked) {
                    if (itemSelector.isActive) itemSelector.toggle(song, Song::id)
                }
                .size(48.dp)
                .padding(14.dp),
        )
    }
}

internal fun showsExplicitBadge(title: String, playbackExplicit: Boolean): Boolean =
    !title.hasExplicitClearPrefix() && (playbackExplicit || title.hasExplicitPrefix())
