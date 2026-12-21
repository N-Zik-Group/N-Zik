package app.n_zik.android.feature.player.screen.controls

import app.n_zik.android.playback.utils.isSmartShuffleRecommendation
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.feature.player.components.information.PlayerInformationGlassBlock
import app.n_zik.android.feature.player.components.information.PlayerInformationGlassRegion
import app.n_zik.android.design.state.saveable.TolerantBoolStateSaver
import app.n_zik.android.core.media.PlayerTrackLinks
import app.n_zik.android.core.media.alignInfosToDisplayOrder
import app.n_zik.android.core.media.resolveTrackArtistName
import app.n_zik.android.playback.services.session.SessionMetadataFallbacks.playbackArtistTag
import app.n_zik.android.playback.services.session.SessionMetadataFallbacks.playbackTitleTag
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.core.media.localTrackTag
import app.n_zik.android.core.media.playerTrackName
import app.n_zik.android.core.media.resolvePlayerTrackName

import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import app.n_zik.android.feature.player.components.information.playerInfoAwareContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.data.database.Database
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.player.options.PlayerControlsType
import app.n_zik.android.feature.player.options.PlayerInfoType
import app.n_zik.android.feature.player.options.PlayerPlayButtonType
import app.n_zik.android.feature.player.options.PlayerTimelineSize
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.data.models.ui.toUiMedia
import app.n_zik.android.feature.player.screen.components.controls.InfoAlbumAndArtistEssential
import app.n_zik.android.feature.player.screen.components.controls.InfoAlbumAndArtistModern
import app.n_zik.android.feature.player.components.timeline.GetSeekBar
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.downloads.utils.isDownloadedSong
import app.n_zik.android.core.media.isExplicit
import app.n_zik.android.core.configuration.isLandscape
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
import app.n_zik.android.core.coroutines.NzikDispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import app.n_zik.android.design.styling.ColorPalette

@ExperimentalAnimationApi
@ExperimentalFoundationApi
@UnstableApi
@ExperimentalTextApi
@SuppressLint("SuspiciousIndentation")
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
    val currentSong = key(mediaId, preview) {
        val songId = mediaId.substringAfterLast('/')
        remember {
            if (preview != null) kotlinx.coroutines.flow.flowOf(ThemePreviewDemo.songs.firstOrNull { it.id == songId })
            else Database.songTable.findById(songId).distinctUntilChanged()
        }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA).value
    }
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

    var disableScrollingText by rememberPreference(disableScrollingTextKey, false)


    // Issue #881 (gh-881): tolerant saver (spec M5).
    var isDownloaded by rememberSaveable(saver = TolerantBoolStateSaver("controls.isDownloaded")) {
        mutableStateOf(false)
    }

    isDownloaded = preview == null && isDownloadedSong(mediaId)

    var playerTimelineSize by rememberPreference(
        playerTimelineSizeKey,
        PlayerTimelineSize.Biggest
    )

    val playerInfoType by rememberPreference(playerInfoTypeKey, PlayerInfoType.Modern)
    var playerSwapControlsWithTimeline by rememberPreference(
        playerSwapControlsWithTimelineKey,
        false
    )
    var showlyricsthumbnail by rememberPreference(showlyricsthumbnailKey, true)
    var transparentBackgroundActionBarPlayer by rememberPreference(
        transparentBackgroundPlayerActionBarKey,
        true
    )
    var playerControlsType by rememberPreference(playerControlsTypeKey, PlayerControlsType.Essential)
    var playerPlayButtonType by rememberPreference(playerPlayButtonTypeKey, PlayerPlayButtonType.CircularRibbed)
    var showthumbnail by rememberPreference(showthumbnailKey, true)
    var playerType by rememberPreference(playerTypeKey, PlayerType.Essential)
    val timelineInset = playerTimelineSize.size.dp
    val expandedlandscape = (isLandscape && playerType == PlayerType.Modern) || (expandedplayer && !showthumbnail)

    // Weight belongs to the panel child so the lower toolbar retains its own
    // measured space with both the native and Glass presentation.
    PlayerInformationGlassBlock(modifier = if (isLandscape) modifier else Modifier) {
    Box(
        modifier = Modifier
            .playerInfoAwareContentSize(modernInfo = playerInfoType == PlayerInfoType.Modern)
    ) {
        if ((!isLandscape) and ((expandedplayer || isShowingLyrics) && !showlyricsthumbnail))
            Column(
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.Bottom,
                modifier = Modifier
                    .padding(horizontal = playerTimelineSize.size.dp)
            ) {
                if (!isShowingLyrics || titleExpanded) {
                    if (playerInfoType == PlayerInfoType.Modern)
                        PlayerInformationGlassRegion("info", horizontalContentInset = 10.dp) {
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
                        PlayerInformationGlassRegion("info", vertical = true, horizontalContentInset = 10.dp) {
                            InfoAlbumAndArtistEssential(
                                player = player,
                                navController = navController,
                                media = media,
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
                    Spacer(
                        modifier = Modifier
                            .height(10.dp)
                    )
                }
                val showTimeline = !isShowingLyrics || timelineExpanded
                val showControls = !isShowingLyrics || controlsExpanded
                val timelineGap = if (playerPlayButtonType != PlayerPlayButtonType.Disabled) 10.dp else 5.dp
                val timeline: @Composable () -> Unit = {
                    PlayerInformationGlassRegion("timeline", vertical = true, horizontalContentInset = 10.dp) {
                        GetSeekBar(
                            position = position,
                            duration = duration,
                            media = media,
                            mediaId = mediaId,
                            shouldBePlaying = shouldBePlaying,
                            isBuffering = isBuffering
                        )
                    }
                }
                val transport: @Composable () -> Unit = {
                    GetControls(
                        timelineHorizontalInset = playerTimelineSize.size.dp,
                        dynamicColorPalette = dynamicColorPalette,
                        binder = binder,
                        player = player,
                        position = position,
                        shouldBePlaying = shouldBePlaying,
                        isBuffering = isBuffering,
                        likedAt = currentSong?.likedAt,
                        mediaId = mediaId,
                        onBlurScaleChange = onBlurScaleChange
                    )
                }
                if (playerSwapControlsWithTimeline) {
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
                if (((playerControlsType == PlayerControlsType.Modern) || (!transparentBackgroundActionBarPlayer)) && (playerPlayButtonType != PlayerPlayButtonType.Disabled)) {
                    Spacer(
                        modifier = Modifier
                            .height(10.dp)
                    )
                }
            }
        else if (!isLandscape)
            Column(
                horizontalAlignment = Alignment.Start,
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = playerTimelineSize.size.dp)
                    //.fillMaxHeight(0.40f)
            ) {

                if (playerInfoType == PlayerInfoType.Modern)
                    PlayerInformationGlassRegion("info", horizontalContentInset = 10.dp) {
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
                    PlayerInformationGlassRegion("info", vertical = true, horizontalContentInset = 10.dp) {
                        InfoAlbumAndArtistEssential(
                            player = player,
                            navController = navController,
                            media = media,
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

                Spacer(
                    modifier = Modifier
                        .height(25.dp)
                )

                if (!playerSwapControlsWithTimeline) {
                PlayerInformationGlassRegion("timeline", vertical = true, horizontalContentInset = 10.dp) {
                    GetSeekBar(
                        position = position,
                        duration = duration,
                        media = media,
                        mediaId = mediaId,
                        shouldBePlaying = shouldBePlaying,
                        isBuffering = isBuffering
                    )
                }
                    Spacer(
                        modifier = Modifier
                            .weight(0.4f)
                    )
                    GetControls(
                        timelineHorizontalInset = playerTimelineSize.size.dp,
                        dynamicColorPalette = dynamicColorPalette,
                        binder = binder,
                        player = player,
                        position = position,
                        shouldBePlaying = shouldBePlaying,
                        isBuffering = isBuffering,
                        likedAt = currentSong?.likedAt,
                        mediaId = mediaId,
                        onBlurScaleChange = onBlurScaleChange
                    )
                    Spacer(
                        modifier = Modifier
                            .weight(0.5f)
                    )
                } else {
                    GetControls(
                        timelineHorizontalInset = playerTimelineSize.size.dp,
                        dynamicColorPalette = dynamicColorPalette,
                        binder = binder,
                        player = player,
                        position = position,
                        shouldBePlaying = shouldBePlaying,
                        isBuffering = isBuffering,
                        likedAt = currentSong?.likedAt,
                        mediaId = mediaId,
                        onBlurScaleChange = onBlurScaleChange
                    )
                    Spacer(
                        modifier = Modifier
                            .weight(0.5f)
                    )
                PlayerInformationGlassRegion("timeline", vertical = true, horizontalContentInset = 10.dp) {
                    GetSeekBar(
                        position = position,
                        duration = duration,
                        media = media,
                        mediaId = mediaId,
                        shouldBePlaying = shouldBePlaying,
                        isBuffering = isBuffering
                    )
                }
                    Spacer(
                        modifier = Modifier
                            .weight(0.4f)
                    )
                }

            }

    }
    if (isLandscape)
        Column(
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.Bottom,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = timelineInset)
        ) {

            if (playerInfoType == PlayerInfoType.Modern)
                PlayerInformationGlassRegion("info", horizontalContentInset = 10.dp, landscapeTimelineInset = timelineInset) {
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
                PlayerInformationGlassRegion("info", vertical = true, horizontalContentInset = 10.dp, landscapeTimelineInset = timelineInset) {
                    InfoAlbumAndArtistEssential(
                        player = player,
                        navController = navController,
                        media = media,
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

            PlayerLandscapeTimelineLayout(
                expandedLandscape = expandedlandscape,
                swapControlsWithTimeline = { playerSwapControlsWithTimeline },
                timeline = {
                    PlayerInformationGlassRegion("timeline", vertical = true, horizontalContentInset = 10.dp, landscapeTimelineInset = timelineInset) {
                        GetSeekBar(
                            position = position,
                            duration = duration,
                            media = media,
                            mediaId = mediaId,
                            shouldBePlaying = shouldBePlaying,
                            isBuffering = isBuffering
                        )
                    }
                },
                transport = {
                    GetControls(
                        timelineHorizontalInset = playerTimelineSize.size.dp,
                        dynamicColorPalette = dynamicColorPalette,
                        binder = binder,
                        player = player,
                        position = position,
                        shouldBePlaying = shouldBePlaying, isBuffering = isBuffering,
                        likedAt = currentSong?.likedAt,
                        mediaId = mediaId,
                        onBlurScaleChange = onBlurScaleChange
                    )
                },
            )
        }
    }
}
