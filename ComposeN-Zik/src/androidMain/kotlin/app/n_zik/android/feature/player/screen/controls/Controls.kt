package app.n_zik.android.feature.player.screen.controls

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.PlayerTrackLinks
import app.n_zik.android.core.media.alignInfosToDisplayOrder
import app.n_zik.android.core.media.isExplicit
import app.n_zik.android.core.media.localTrackTag
import app.n_zik.android.core.media.playerTrackName
import app.n_zik.android.core.media.resolvePlayerTrackName
import app.n_zik.android.core.media.resolveTrackArtistName
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.isDownloadedSong
import app.n_zik.android.data.models.ui.toUiMedia
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.playerControlsTypeKey
import app.n_zik.android.data.settings.playerInfoTypeKey
import app.n_zik.android.data.settings.playerPlayButtonTypeKey
import app.n_zik.android.data.settings.playerSwapControlsWithTimelineKey
import app.n_zik.android.data.settings.playerTimelineSizeKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.data.settings.transparentBackgroundPlayerActionBarKey
import app.n_zik.android.design.state.saveable.TolerantBoolStateSaver
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.feature.player.components.information.PlayerInformationGlassBlock
import app.n_zik.android.feature.player.components.information.PlayerInformationGlassRegion
import app.n_zik.android.feature.player.components.information.PlayerInformationVerticalPadding
import app.n_zik.android.feature.player.components.information.playerInfoAwareContentSize
import app.n_zik.android.feature.player.components.layout.playerPortraitHasInformationSurface
import app.n_zik.android.feature.player.components.timeline.GetSeekBar
import app.n_zik.android.feature.player.options.PlayerControlsType
import app.n_zik.android.feature.player.options.PlayerInfoType
import app.n_zik.android.feature.player.options.PlayerPlayButtonType
import app.n_zik.android.feature.player.options.PlayerTimelineSize
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.screen.components.controls.InfoAlbumAndArtistEssential
import app.n_zik.android.feature.player.screen.components.controls.InfoAlbumAndArtistModern
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.session.SessionMetadataFallbacks.playbackArtistTag
import app.n_zik.android.playback.services.session.SessionMetadataFallbacks.playbackTitleTag
import app.n_zik.android.playback.utils.isSmartShuffleRecommendation

@Composable
@UnstableApi
private fun playerSong(mediaId: String): Song? {
    val preview = LocalThemePreview.current
    return key(mediaId, preview) {
        val songId = mediaId.substringAfterLast('/')
        remember {
            if (preview != null) flowOf(ThemePreviewDemo.songs.firstOrNull { it.id == songId })
            else Database.songTable.findById(songId).distinctUntilChanged()
        }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA).value
    }
}

@ExperimentalAnimationApi
@ExperimentalFoundationApi
@UnstableApi
@ExperimentalTextApi
@Composable
internal fun Controls(
    navController: NavController,
    onCollapse: () -> Unit,
    onBlurScaleChange: (Float) -> Unit,
    expandedplayer: Boolean,
    titleExpanded: Boolean,
    timelineExpanded: Boolean,
    controlsExpanded: Boolean,
    isShowingLyrics: Boolean,
    mediaItem: MediaItem,
    links: PlayerTrackLinks,
    shouldBePlaying: Boolean,
    isBuffering: Boolean,
    position: () -> Long,
    duration: () -> Long,
    dynamicColorPalette: ColorPalette,
    modifier: Modifier = Modifier
) {
    val preview = LocalThemePreview.current
    val binder = LocalPlayerServiceBinder.current
    val player = preview?.player ?: binder?.player ?: return

    val mediaId = mediaItem.mediaId
    val currentSong = playerSong(mediaId)
    val metadata = mediaItem.mediaMetadata
    val unknownTitle = stringResource(R.string.metadata_unknown_title)
    val unknownArtist = stringResource(R.string.metadata_unknown_artist)
    val local = mediaItem.isLocal
    val knownTitle = resolvePlayerTrackName(metadata.playbackTitleTag, currentSong?.title, isLocal = local)
    val title = knownTitle ?: unknownTitle
    val artistLinks = if (local) links.artists.filter { localTrackTag(it.name) != null } else links.artists
    val knownArtist = resolveTrackArtistName(metadata.playbackArtistTag, currentSong?.artistsText, artistLinks, isLocal = local)
    val artist = knownArtist ?: unknownArtist
    val artistIds = remember(artistLinks, knownArtist) { alignInfosToDisplayOrder(artistLinks, knownArtist) }
    val albumId = links.albumId
    val albumTitle = playerTrackName(metadata.albumTitle?.toString(), isLocal = local)
    val media = mediaItem.toUiMedia(duration()).copy(title = title, artist = artist)
    val isExplicit = mediaItem.isExplicit
    val recommended = mediaItem.isSmartShuffleRecommendation

    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    // Issue #881 (gh-881): tolerant saver (spec M5).
    var isDownloaded by rememberSaveable(saver = TolerantBoolStateSaver("controls.isDownloaded")) {
        mutableStateOf(false)
    }

    isDownloaded = preview == null && isDownloadedSong(mediaId)

    val playerTimelineSize by rememberPreference(
        playerTimelineSizeKey,
        PlayerTimelineSize.Biggest
    )

    val playerInfoType by rememberPreference(playerInfoTypeKey, PlayerInfoType.Modern)
    val landscape = isLandscape
    val timelineInset = playerTimelineSize.size.dp
    val landscapeInset = if (landscape) timelineInset else null

    // Weight belongs to the panel child so the lower toolbar retains its own
    // measured space with both the native and Glass presentation.
    PlayerInformationGlassBlock(modifier = if (landscape) modifier else Modifier) {
        val timeline: @Composable () -> Unit = {
            PlayerInformationGlassRegion("timeline", vertical = true, horizontalContentInset = 10.dp, landscapeTimelineInset = landscapeInset) {
                GetSeekBar(
                    position = position,
                    duration = duration,
                    media = media,
                    mediaId = mediaId,
                    shouldBePlaying = shouldBePlaying)
            }
        }
        val information: @Composable () -> Unit = {
            if (playerInfoType == PlayerInfoType.Modern)
                PlayerInformationGlassRegion("info", horizontalContentInset = 10.dp, landscapeTimelineInset = landscapeInset) {
                    InfoAlbumAndArtistModern(
                        player = player,
                        navController = navController,
                        media = media,
                        title = knownTitle,
                        albumId = albumId,
                        mediaId = mediaId,
                        likedAt = currentSong?.likedAt,
                        onCollapse = onCollapse,
                        disableScrollingText = disableScrollingText,
                        artist = knownArtist,
                        artistIds = artistIds,
                        isExplicit = isExplicit,
                        isRecommended = recommended,
                        albumTitle = albumTitle,
                        albumPending = links.albumPending,
                        artistsPending = links.artistsPending,
                    )
                }

            if (playerInfoType == PlayerInfoType.Essential)
                PlayerInformationGlassRegion("info", vertical = true, horizontalContentInset = 10.dp, landscapeTimelineInset = landscapeInset) {
                    InfoAlbumAndArtistEssential(
                        player = player,
                        navController = navController,
                        title = title,
                        albumId = albumId,
                        mediaId = mediaId,
                        likedAt = currentSong?.likedAt,
                        onCollapse = onCollapse,
                        disableScrollingText = disableScrollingText,
                        artist = artist,
                        artistIds = artistIds,
                        isExplicit = isExplicit,
                        isRecommended = recommended,
                    )
                }
        }
        val transport: @Composable () -> Unit = {
            GetControls(
                timelineHorizontalInset = timelineInset,
                dynamicColorPalette = dynamicColorPalette,
                binder = binder,
                player = player,
                shouldBePlaying = shouldBePlaying,
                isBuffering = isBuffering,
                likedAt = currentSong?.likedAt,
                onBlurScaleChange = onBlurScaleChange
            )
        }

        Box(Modifier.playerInfoAwareContentSize(modernInfo = playerInfoType == PlayerInfoType.Modern)) {
            if (!landscape) {
                PortraitControls(modifier, timelineInset, expandedplayer, isShowingLyrics, titleExpanded,
                    timelineExpanded, controlsExpanded, information, timeline, transport)
            }
        }
        if (landscape) LandscapeControls(timelineInset, expandedplayer, information, timeline, transport)
    }
}

@Composable
private fun LandscapeControls(
    timelineInset: Dp,
    expandedPlayer: Boolean,
    information: @Composable () -> Unit,
    timeline: @Composable () -> Unit,
    transport: @Composable () -> Unit,
) {
    val playerSwapControlsWithTimeline by rememberPreference(
        playerSwapControlsWithTimelineKey,
        false
    )
    val showthumbnail by rememberPreference(showthumbnailKey, true)
    val playerType by rememberPreference(playerTypeKey, PlayerType.Essential)
    val expanded = playerType == PlayerType.Modern || (expandedPlayer && !showthumbnail)
    Column(
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Bottom,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = timelineInset)
    ) {
        information()
        PlayerLandscapeTimelineLayout(expanded, { playerSwapControlsWithTimeline }, timeline, transport)
    }
}

@Composable
private fun PortraitControls(
    modifier: Modifier,
    timelineInset: Dp,
    expandedPlayer: Boolean,
    isShowingLyrics: Boolean,
    titleExpanded: Boolean,
    timelineExpanded: Boolean,
    controlsExpanded: Boolean,
    information: @Composable () -> Unit,
    timeline: @Composable () -> Unit,
    transport: @Composable () -> Unit,
) {
    val playerSwapControlsWithTimeline by rememberPreference(
        playerSwapControlsWithTimelineKey,
        false
    )
    val showlyricsthumbnail by rememberPreference(showlyricsthumbnailKey, true)
    if ((expandedPlayer || isShowingLyrics) && !showlyricsthumbnail) {
        val transparentBackgroundActionBarPlayer by rememberPreference(
            transparentBackgroundPlayerActionBarKey,
            true
        )
        val playerControlsType by rememberPreference(playerControlsTypeKey, PlayerControlsType.Essential)
        val playerPlayButtonType by rememberPreference(playerPlayButtonTypeKey, PlayerPlayButtonType.CircularRibbed)
        CompactPortraitControls(
            timelineInset, playerSwapControlsWithTimeline,
            showTitle = !isShowingLyrics || titleExpanded,
            showTimeline = !isShowingLyrics || timelineExpanded,
            showControls = !isShowingLyrics || controlsExpanded,
            playButton = playerPlayButtonType,
            extraSpace = playerControlsType == PlayerControlsType.Modern || !transparentBackgroundActionBarPlayer,
            information = information,
            timeline = timeline,
            transport = transport,
        )
    } else {
        PlayerPortraitTransportStack(modifier, timelineInset, playerSwapControlsWithTimeline, information, timeline, transport)
    }
}

@Composable
private fun CompactPortraitControls(
    timelineInset: Dp,
    swapped: Boolean,
    showTitle: Boolean,
    showTimeline: Boolean,
    showControls: Boolean,
    playButton: PlayerPlayButtonType,
    extraSpace: Boolean,
    information: @Composable () -> Unit,
    timeline: @Composable () -> Unit,
    transport: @Composable () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Bottom,
        modifier = Modifier.padding(horizontal = timelineInset),
    ) {
        if (showTitle) {
            information()
            Spacer(Modifier.height(10.dp))
        }
        val timelineGap = if (playButton != PlayerPlayButtonType.Disabled) 10.dp else 5.dp
        if (swapped) {
            if (showControls) {
                transport()
                Spacer(Modifier.height(if (showTimeline) timelineGap else 5.dp))
            }
            if (showTimeline) {
                timeline()
                Spacer(Modifier.height(if (showControls) 5.dp else timelineGap))
            }
        } else {
            if (showTimeline) {
                timeline()
                Spacer(Modifier.height(timelineGap))
            }
            if (showControls) {
                transport()
                Spacer(Modifier.height(5.dp))
            }
        }
        if (extraSpace && playButton != PlayerPlayButtonType.Disabled) Spacer(Modifier.height(10.dp))
    }
}

@Composable
internal fun PlayerPortraitTransportStack(
    modifier: Modifier,
    timelineInset: Dp,
    swapped: Boolean,
    information: @Composable () -> Unit,
    timeline: @Composable () -> Unit,
    transport: @Composable () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.Start,
        modifier = modifier.fillMaxWidth().padding(horizontal = timelineInset),
    ) {
        information()
        Spacer(Modifier.height(25.dp))
        if (swapped) {
            transport()
            Spacer(Modifier.weight(0.5f))
            timeline()
            Spacer(Modifier.weight(0.4f))
        } else {
            timeline()
            // The Glass plate extends below the timeline. Weighted gaps collapse during
            // natural measurement, so reserve that edge before the cover takes any surplus.
            if (playerPortraitHasInformationSurface()) {
                Spacer(Modifier.height(PlayerInformationVerticalPadding))
            }
            Spacer(Modifier.weight(0.4f))
            transport()
            Spacer(Modifier.weight(0.5f))
        }
    }
}
