package app.n_zik.android.components.settings.appearance.preview.format

import enums.VisualizerWhiteColorOption
import kotlinx.serialization.json.JsonPrimitive

import app.n_zik.android.components.dialog.settings.player.playerActionBarThemeIds
import app.n_zik.android.components.settings.common.controls.videoSubtitleSizes
import app.n_zik.android.components.settings.ui.ToolbarAction
import app.n_zik.android.core.settings.DEFAULT_THUMBNAIL_SIZE_DP
import app.n_zik.android.enums.appearance.AnimatedGradient
import app.n_zik.android.enums.player.BackgroundProgress
import app.n_zik.android.enums.appearance.CarouselSize
import app.n_zik.android.enums.appearance.IconLikeType
import app.n_zik.android.enums.player.MiniPlayerButton
import app.n_zik.android.enums.player.MiniPlayerType
import app.n_zik.android.enums.appearance.MusicAnimationType
import app.n_zik.android.enums.player.NotificationButtons
import app.n_zik.android.enums.player.PlayerActionBarWidth
import app.n_zik.android.enums.player.PlayerBackgroundColors
import app.n_zik.android.enums.player.PlayerControlsColors
import app.n_zik.android.enums.player.PlayerControlsType
import app.n_zik.android.enums.player.PlayerInfoType
import app.n_zik.android.enums.player.PlayerOpeningMode
import app.n_zik.android.enums.player.PlayerPlayButtonType
import app.n_zik.android.enums.player.PlayerSwipeSensitivity
import app.n_zik.android.enums.player.PlayerTimelineSize
import app.n_zik.android.enums.player.PlayerTimelineType
import app.n_zik.android.enums.player.PlayerType
import app.n_zik.android.enums.player.PlayerVisualizerType
import app.n_zik.android.enums.player.QueueType
import app.n_zik.android.enums.appearance.ShakeSensitivityTheme
import app.n_zik.android.enums.library.SongsNumber
import app.n_zik.android.enums.appearance.SwipeAnimationNoThumbnail
import app.n_zik.android.enums.appearance.ThumbnailCoverType
import app.n_zik.android.enums.appearance.ThumbnailType
import app.n_zik.android.enums.lyrics.LyricsAlignment
import app.n_zik.android.enums.lyrics.LyricsBackground
import app.n_zik.android.enums.lyrics.LyricsColor
import app.n_zik.android.enums.lyrics.LyricsFontSize
import app.n_zik.android.enums.lyrics.LyricsHighlight
import app.n_zik.android.enums.lyrics.LyricsOutline
import app.n_zik.android.enums.lyrics.LyricsType
import app.n_zik.android.components.player.actions.defaultPlayerActionBarTopSlots
import app.n_zik.android.components.player.actions.emptyPlayerActionBarTopSlot
import app.n_zik.android.components.player.actions.playerActionBarBottomAudioVideoKey
import app.n_zik.android.components.player.actions.playerActionBarTopSlotsKey
import app.n_zik.android.core.settings.DEFAULT_HOLD_TO_SPEED_UP_RATE
import app.n_zik.android.core.settings.DEFAULT_VIDEO_SUBTITLE_SIZE
import app.n_zik.android.core.settings.SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT
import app.n_zik.android.core.settings.VinylSizeKey
import app.n_zik.android.core.settings.actionExpandedKey
import app.n_zik.android.core.settings.actionspacedevenlyKey
import app.n_zik.android.core.settings.albumCoverRotationKey
import app.n_zik.android.core.settings.animatedGradientKey
import app.n_zik.android.core.settings.autoHideLyricsButtonsKey
import app.n_zik.android.core.settings.autoHideVideoButtonsKey
import app.n_zik.android.core.settings.backgroundProgressKey
import app.n_zik.android.core.settings.blackBackgroundForVisThumbnailKey
import app.n_zik.android.core.settings.blackgradientKey
import app.n_zik.android.core.settings.blurStrengthKey
import app.n_zik.android.core.settings.bottomgradientKey
import app.n_zik.android.core.settings.buttonzoomoutKey
import app.n_zik.android.core.settings.carouselKey
import app.n_zik.android.core.settings.carouselSizeKey
import app.n_zik.android.core.settings.clickOnLyricsTextKey
import app.n_zik.android.core.settings.controlsExpandedKey
import app.n_zik.android.core.settings.coverThumbnailAnimationKey
import app.n_zik.android.core.settings.cropVideoThumbnailsKey
import app.n_zik.android.core.settings.currentVisualizerKey
import app.n_zik.android.core.settings.defaultLyricsCoverDimmingOpacity
import app.n_zik.android.core.settings.defaultVisualizerCoverDimmingOpacity
import app.n_zik.android.core.settings.disableClosingPlayerSwipingDownKey
import app.n_zik.android.core.settings.disablePlayerHorizontalSwipeKey
import app.n_zik.android.core.settings.disableScrollingTextKey
import app.n_zik.android.core.settings.effectRotationDefault
import app.n_zik.android.core.settings.effectRotationKey
import app.n_zik.android.core.settings.expandedplayerKey
import app.n_zik.android.core.settings.expandedplayertoggleKey
import app.n_zik.android.core.settings.fadingedgeKey
import app.n_zik.android.core.settings.holdToSpeedUpKey
import app.n_zik.android.core.settings.holdToSpeedUpRateKey
import app.n_zik.android.core.settings.iconLikeTypeKey
import app.n_zik.android.core.settings.karaokeRespectAgentPositionKey
import app.n_zik.android.core.settings.keepPlayerMinimizedKey
import app.n_zik.android.core.settings.landscapeControlsKey
import app.n_zik.android.core.settings.lyricsAlignmentKey
import app.n_zik.android.core.settings.lyricsBackgroundKey
import app.n_zik.android.core.settings.lyricsColorKey
import app.n_zik.android.core.settings.lyricsCoverDimmingEnabledKey
import app.n_zik.android.core.settings.lyricsCoverDimmingOpacityKey
import app.n_zik.android.core.settings.lyricsCustomColorKey
import app.n_zik.android.core.settings.lyricsFontSizeKey
import app.n_zik.android.core.settings.lyricsHighlightKey
import app.n_zik.android.core.settings.lyricsIntervalIndicatorKey
import app.n_zik.android.core.settings.lyricsOutlineKey
import app.n_zik.android.core.settings.lyricsSizeAnimateKey
import app.n_zik.android.core.settings.lyricsSizeKey
import app.n_zik.android.core.settings.lyricsSizeLKey
import app.n_zik.android.core.settings.lyricsTypeKey
import app.n_zik.android.core.settings.m3eAlwaysShowShapesKey
import app.n_zik.android.core.settings.miniPlayerButtonOrderKey
import app.n_zik.android.core.settings.miniPlayerTypeKey
import app.n_zik.android.core.settings.miniQueueExpandedKey
import app.n_zik.android.core.settings.noblurKey
import app.n_zik.android.core.settings.notificationPlayerFirstIconKey
import app.n_zik.android.core.settings.notificationPlayerSecondIconKey
import app.n_zik.android.core.settings.nowPlayingIndicatorKey
import app.n_zik.android.core.settings.playerActionBarButtonOrderKey
import app.n_zik.android.core.settings.playerActionBarFollowsTimelineKey
import app.n_zik.android.core.settings.playerActionBarWidthKey
import app.n_zik.android.core.settings.playerBackdropKey
import app.n_zik.android.core.settings.playerBackgroundColorsKey
import app.n_zik.android.core.settings.playerControlsColorsKey
import app.n_zik.android.core.settings.playerControlsTypeKey
import app.n_zik.android.core.settings.playerEnableLyricsPopupMessageKey
import app.n_zik.android.core.settings.playerInfoShowIconsKey
import app.n_zik.android.core.settings.playerInfoTypeKey
import app.n_zik.android.core.settings.playerOpeningModeKey
import app.n_zik.android.core.settings.playerPlayButtonTypeKey
import app.n_zik.android.core.settings.playerSwapControlsWithTimelineKey
import app.n_zik.android.core.settings.playerSwipeSensitivityKey
import app.n_zik.android.core.settings.playerTimelineSizeKey
import app.n_zik.android.core.settings.playerTimelineTypeKey
import app.n_zik.android.core.settings.playerTypeKey
import app.n_zik.android.core.settings.playerVisualizerTypeKey
import app.n_zik.android.core.settings.playlistindicatorKey
import app.n_zik.android.core.settings.queueDurationExpandedKey
import app.n_zik.android.core.settings.queueTypeKey
import app.n_zik.android.core.settings.romanizationEnabledKey
import app.n_zik.android.core.settings.rotatingAlbumCoverKey
import app.n_zik.android.core.settings.shakeSensitivityThemeKey
import app.n_zik.android.core.settings.showBackgroundLyricsKey
import app.n_zik.android.core.settings.showButtonPlayerAddToPlaylistKey
import app.n_zik.android.core.settings.showButtonPlayerArrowKey
import app.n_zik.android.core.settings.showButtonPlayerDiscoverKey
import app.n_zik.android.core.settings.showButtonPlayerDownloadKey
import app.n_zik.android.core.settings.showButtonPlayerLoopKey
import app.n_zik.android.core.settings.showButtonPlayerLyricsKey
import app.n_zik.android.core.settings.showButtonPlayerMenuKey
import app.n_zik.android.core.settings.showButtonPlayerShuffleKey
import app.n_zik.android.core.settings.showButtonPlayerSleepTimerKey
import app.n_zik.android.core.settings.showButtonPlayerSmartShuffleKey
import app.n_zik.android.core.settings.showButtonPlayerStartRadioKey
import app.n_zik.android.core.settings.showButtonPlayerSystemEqualizerKey
import app.n_zik.android.core.settings.showButtonPlayerVideoDefault
import app.n_zik.android.core.settings.showButtonPlayerVideoKey
import app.n_zik.android.core.settings.showCoverThumbnailAnimationKey
import app.n_zik.android.core.settings.showDownloadButtonBackgroundPlayerKey
import app.n_zik.android.core.settings.showLikeButtonBackgroundPlayerKey
import app.n_zik.android.core.settings.showLyricsStateKey
import app.n_zik.android.core.settings.showMiniPlayerAddToPlaylistKey
import app.n_zik.android.core.settings.showMiniPlayerAudioOutputKey
import app.n_zik.android.core.settings.showMiniPlayerDiscoverKey
import app.n_zik.android.core.settings.showMiniPlayerDownloadKey
import app.n_zik.android.core.settings.showMiniPlayerLikeKey
import app.n_zik.android.core.settings.showMiniPlayerLyricsKey
import app.n_zik.android.core.settings.showMiniPlayerPlayPauseKey
import app.n_zik.android.core.settings.showMiniPlayerQueueKey
import app.n_zik.android.core.settings.showMiniPlayerRadioKey
import app.n_zik.android.core.settings.showMiniPlayerRepeatKey
import app.n_zik.android.core.settings.showMiniPlayerShareKey
import app.n_zik.android.core.settings.showMiniPlayerShuffleKey
import app.n_zik.android.core.settings.showMiniPlayerSkipBackKey
import app.n_zik.android.core.settings.showMiniPlayerSkipForwardKey
import app.n_zik.android.core.settings.showMiniPlayerSleepTimerKey
import app.n_zik.android.core.settings.showMiniPlayerSmartShuffleKey
import app.n_zik.android.core.settings.showMiniPlayerVideoKey
import app.n_zik.android.core.settings.showMiniPlayerVisualizerKey
import app.n_zik.android.core.settings.showNextSongsInPlayerKey
import app.n_zik.android.core.settings.showRemainingSongTimeKey
import app.n_zik.android.core.settings.showSecondLineKey
import app.n_zik.android.core.settings.showSkipTimeButtonsKey
import app.n_zik.android.core.settings.showTopActionsBarKey
import app.n_zik.android.core.settings.showTotalTimeQueueKey
import app.n_zik.android.core.settings.showVisualizerButtonsKey
import app.n_zik.android.core.settings.showVisualizerStateKey
import app.n_zik.android.core.settings.showalbumcoverKey
import app.n_zik.android.core.settings.showlyricsthumbnailKey
import app.n_zik.android.core.settings.showsongsKey
import app.n_zik.android.core.settings.showthumbnailKey
import app.n_zik.android.core.settings.showvisthumbnailKey
import app.n_zik.android.core.settings.statsExpandedKey
import app.n_zik.android.core.settings.statsfornerdsKey
import app.n_zik.android.core.settings.swipeAnimationsNoThumbnailKey
import app.n_zik.android.core.settings.swipeUpQueueKey
import app.n_zik.android.core.settings.tapqueueKey
import app.n_zik.android.core.settings.textoutlineKey
import app.n_zik.android.core.settings.thumbnailFadeExKey
import app.n_zik.android.core.settings.thumbnailFadeKey
import app.n_zik.android.core.settings.thumbnailRoundnessDpKey
import app.n_zik.android.core.settings.thumbnailSizeDpKey
import app.n_zik.android.core.settings.thumbnailSizeLDpKey
import app.n_zik.android.core.settings.thumbnailSpacingKey
import app.n_zik.android.core.settings.thumbnailSpacingLKey
import app.n_zik.android.core.settings.thumbnailTapEnabledKey
import app.n_zik.android.core.settings.thumbnailTypeKey
import app.n_zik.android.core.settings.thumbnailpauseKey
import app.n_zik.android.core.settings.timelineExpandedKey
import app.n_zik.android.core.settings.titleExpandedKey
import app.n_zik.android.core.settings.topPaddingKey
import app.n_zik.android.core.settings.transparentBackgroundPlayerActionBarKey
import app.n_zik.android.core.settings.transparentbarKey
import app.n_zik.android.core.settings.videoSubtitleBackgroundKey
import app.n_zik.android.core.settings.videoSubtitleSizeKey
import app.n_zik.android.core.settings.visualizerCoverDimmingOpacityKey
import app.n_zik.android.core.settings.visualizerCustomColorKey
import app.n_zik.android.core.settings.visualizerEnabledKey
import app.n_zik.android.core.settings.visualizerLineThicknessKey
import app.n_zik.android.core.settings.visualizerWhiteColorOptionKey

private val miniPlayerButtons by lazy { MiniPlayerButton.entries.map { wireName(it.name).replace('-', '_') }.toSet() }

internal fun ThemeFields.player(schemaVersion: Int) {
    if (schemaVersion >= ThemeAppearanceV2) {
        optional("openingMode") { option<PlayerOpeningMode>("openingMode", playerOpeningModeKey, PlayerOpeningMode.Audio) }
        optional("holdToSpeedUp") { flag("holdToSpeedUp", holdToSpeedUpKey, false) }
        optional("holdToSpeedUpRate") { number("holdToSpeedUpRate", holdToSpeedUpRateKey, 1.1..4.0, DEFAULT_HOLD_TO_SPEED_UP_RATE) }
        if (this !is ExportThemeFields || hasPreference(m3eAlwaysShowShapesKey)) {
            optional("m3eAlwaysShowShapes") { flag("m3eAlwaysShowShapes", m3eAlwaysShowShapesKey, false) }
        }
    }
    if (schemaVersion >= ThemeAppearanceV3) {
        for (key in listOf(autoHideVideoButtonsKey, autoHideLyricsButtonsKey)) {
            if (acceptsPortableKey(key)) optional(key) { flag(key, key, true) }
        }
    }
    if (schemaVersion >= ThemeAppearanceV3 && acceptsPortableKey(videoSubtitleSizeKey)) {
        optional("videoSubtitleSize") { integer("videoSubtitleSize", videoSubtitleSizeKey, DEFAULT_VIDEO_SUBTITLE_SIZE) }
    }
    if (schemaVersion >= ThemeAppearanceV3 && acceptsPortableKey(videoSubtitleBackgroundKey)) {
        optional("videoSubtitleBackground") { flag("videoSubtitleBackground", videoSubtitleBackgroundKey, true) }
    }
    optional("coverBackdrop") { number("coverBackdrop", playerBackdropKey, 0.0..100.0, 0f) }
    optional("nowPlayingIndicator") {
        option<MusicAnimationType>("nowPlayingIndicator", nowPlayingIndicatorKey, MusicAnimationType.Bubbles)
    }
    optional("playlistIndicator") { flag("playlistIndicator", playlistindicatorKey, false) }
    optional("visualizerPreset") { integer("visualizerPreset", currentVisualizerKey, 0) }
    optional("disableCloseOnSwipeDown") { flag("disableCloseOnSwipeDown", disableClosingPlayerSwipingDownKey, false) }
    optional("keepPlayerMinimized") { flag("keepPlayerMinimized", keepPlayerMinimizedKey, true) }
    optional("rememberLyrics") { flag("rememberLyrics", showLyricsStateKey, false) }
    optional("rememberVisualizer") { flag("rememberVisualizer", showVisualizerStateKey, false) }
    optional("disableHorizontalSwipe") { flag("disableHorizontalSwipe", disablePlayerHorizontalSwipeKey, false) }
    optional("clickLyricsText") { flag("clickLyricsText", clickOnLyricsTextKey, true) }
    optional("showLyricsPopup") { flag("showLyricsPopup", playerEnableLyricsPopupMessageKey, true) }
    optional("swipeSensitivity") { option<PlayerSwipeSensitivity>("swipeSensitivity", playerSwipeSensitivityKey, PlayerSwipeSensitivity.Medium) }
    optional("shakeSensitivity") { option<ShakeSensitivityTheme>("shakeSensitivity", shakeSensitivityThemeKey, ShakeSensitivityTheme.Disabled) }
    optional("notificationFirstAction") { option<NotificationButtons>("notificationFirstAction", notificationPlayerFirstIconKey, NotificationButtons.Download) }
    optional("notificationSecondAction") { option<NotificationButtons>("notificationSecondAction", notificationPlayerSecondIconKey, NotificationButtons.Favorites) }
    optional("blackgradient") { flag("blackgradient", blackgradientKey, false) }
    optional("textoutline") { flag("textoutline", textoutlineKey, false) }
    optional("effectRotation") { flag("effectRotation", effectRotationKey, effectRotationDefault) }
    optional("disableScrollingText") { flag("disableScrollingText", disableScrollingTextKey, false) }
    optional("showLikeButtonBackgroundPlayer") { flag("showLikeButtonBackgroundPlayer", showLikeButtonBackgroundPlayerKey, true) }
    optional("showDownloadButtonBackgroundPlayer") { flag("showDownloadButtonBackgroundPlayer", showDownloadButtonBackgroundPlayerKey, true) }
    optional("visualizerWhiteColorOption") { option<VisualizerWhiteColorOption>("visualizerWhiteColorOption", visualizerWhiteColorOptionKey, VisualizerWhiteColorOption.White) }
    optional("visualizerCustomColor") { integer("visualizerCustomColor", visualizerCustomColorKey, -1) }
    optional("playerVisualizerType") { option<PlayerVisualizerType>("playerVisualizerType", playerVisualizerTypeKey, PlayerVisualizerType.Disabled) }
    optional("visualizerLineThickness") { number("visualizerLineThickness", visualizerLineThicknessKey, 0.0..100.0, 6f) }
    optional("thumbnailTapEnabled") { flag("thumbnailTapEnabled", thumbnailTapEnabledKey, true) }
    optional("showButtonPlayerSystemEqualizer") { flag("showButtonPlayerSystemEqualizer", showButtonPlayerSystemEqualizerKey, false) }
    optional("backgroundProgress") {
        option(
            "backgroundProgress", backgroundProgressKey, BackgroundProgress.MiniPlayer,
            excluded = if (schemaVersion < ThemeAppearanceV3) setOf(BackgroundProgress.MiniPlayerLine) else emptySet(),
        )
    }
    optional("showSkipTimeButtons") { flag("showSkipTimeButtons", showSkipTimeButtonsKey, true) }
    optional("playerControlsColors") { option<PlayerControlsColors>("playerControlsColors", playerControlsColorsKey, PlayerControlsColors.Monochrome) }
    optional("iconLikeType") { option<IconLikeType>("iconLikeType", iconLikeTypeKey, IconLikeType.Essential) }
    optional("playerSwapControlsWithTimeline") { flag("playerSwapControlsWithTimeline", playerSwapControlsWithTimelineKey, false) }
    optional("showvisthumbnail") { flag("showvisthumbnail", showvisthumbnailKey, true) }
    optional("blackBackgroundForVisThumbnail") { flag("blackBackgroundForVisThumbnail", blackBackgroundForVisThumbnailKey, true) }
    if (schemaVersion >= ThemeAppearanceV3 && acceptsPortableKey(visualizerCoverDimmingOpacityKey)) {
        optional("visualizerCoverDimmingOpacity") {
            number("visualizerCoverDimmingOpacity", visualizerCoverDimmingOpacityKey, 0.0..1.0, defaultVisualizerCoverDimmingOpacity)
        }
    }
    optional("showVisualizerButtons") { flag("showVisualizerButtons", showVisualizerButtonsKey, true) }
    optional("buttonzoomout") { flag("buttonzoomout", buttonzoomoutKey, true) }
    optional("thumbnailpause") { flag("thumbnailpause", thumbnailpauseKey, true) }
    optional("cropVideoThumbnails") { flag("cropVideoThumbnails", cropVideoThumbnailsKey, true) }
    optional("showsongs") { option<SongsNumber>("showsongs", showsongsKey, SongsNumber.`2`) }
    optional("showalbumcover") { flag("showalbumcover", showalbumcoverKey, true) }
    optional("tapqueue") { flag("tapqueue", tapqueueKey, true) }
    optional("swipeUpQueue") { flag("swipeUpQueue", swipeUpQueueKey, true) }
    optional("statsfornerds") { flag("statsfornerds", statsfornerdsKey, false) }
    optional("queueDurationExpanded") { flag("queueDurationExpanded", queueDurationExpandedKey, true) }
    optional("titleExpanded") { flag("titleExpanded", titleExpandedKey, true) }
    optional("timelineExpanded") { flag("timelineExpanded", timelineExpandedKey, true) }
    optional("controlsExpanded") { flag("controlsExpanded", controlsExpandedKey, true) }
    optional("miniQueueExpanded") { flag("miniQueueExpanded", miniQueueExpandedKey, true) }
    optional("statsExpanded") { flag("statsExpanded", statsExpandedKey, true) }
    optional("actionExpanded") { flag("actionExpanded", actionExpandedKey, true) }
    optional("showCoverThumbnailAnimation") { flag("showCoverThumbnailAnimation", showCoverThumbnailAnimationKey, false) }
    optional("coverThumbnailAnimation") { option<ThumbnailCoverType>("coverThumbnailAnimation", coverThumbnailAnimationKey, ThumbnailCoverType.Vinyl) }
    optional("thumbnailSpacingL") { number("thumbnailSpacingL", thumbnailSpacingLKey, -100.0..100.0, 0f) }
    optional("vinylSize") { number("vinylSize", VinylSizeKey, 0.0..100.0, 50f) }
    optional("swipeAnimationsNoThumbnail") { option<SwipeAnimationNoThumbnail>("swipeAnimationsNoThumbnail", swipeAnimationsNoThumbnailKey, SwipeAnimationNoThumbnail.Sliding) }
    optional("rotatingAlbumCover") { flag("rotatingAlbumCover", rotatingAlbumCoverKey, false) }
    optional("albumCoverRotation") { flag("albumCoverRotation", albumCoverRotationKey, false) }
    optional("lyrics") {
        group("lyrics") {
            option<LyricsColor>("color", lyricsColorKey, LyricsColor.White)
            integer("customColor", lyricsCustomColorKey, -1)
            option<LyricsFontSize>("fontSize", lyricsFontSizeKey, LyricsFontSize.DEFAULT)
            number("size", lyricsSizeKey, 18.0..100.0, 20f)
            number("sizeLandscape", lyricsSizeLKey, 18.0..100.0, 20f)
            option<LyricsOutline>("outline", lyricsOutlineKey, LyricsOutline.None)
            option<LyricsAlignment>("alignment", lyricsAlignmentKey, LyricsAlignment.Center)
            option<LyricsHighlight>("highlight", lyricsHighlightKey, LyricsHighlight.None)
            option<LyricsBackground>("background", lyricsBackgroundKey, LyricsBackground.Black)
            option<LyricsType>("mode", lyricsTypeKey, LyricsType.Auto)
            flag("animateSize", lyricsSizeAnimateKey, false)
            flag("showBackground", showBackgroundLyricsKey, false)
            if (schemaVersion >= ThemeAppearanceV3 && acceptsPortableKey(lyricsCoverDimmingEnabledKey)) {
                optional("coverDimmingEnabled") { flag("coverDimmingEnabled", lyricsCoverDimmingEnabledKey, true) }
            }
            if (schemaVersion >= ThemeAppearanceV3 && acceptsPortableKey(lyricsCoverDimmingOpacityKey)) {
                optional("coverDimmingOpacity") {
                    number("coverDimmingOpacity", lyricsCoverDimmingOpacityKey, 0.0..1.0, defaultLyricsCoverDimmingOpacity)
                }
            }
            flag("showIntervalIndicator", lyricsIntervalIndicatorKey, true)
            optional("landscapeControls") { flag("landscapeControls", landscapeControlsKey, true) }
            optional("romanization") { flag("romanization", romanizationEnabledKey, true) }
            optional("secondLine") { flag("secondLine", showSecondLineKey, false) }
            optional("karaokeRespectAgentPosition") { flag("karaokeRespectAgentPosition", karaokeRespectAgentPositionKey, true) }
        }
    }
    optional("miniPlayer") {
        group("miniPlayer") {
            option<MiniPlayerType>("type", miniPlayerTypeKey, MiniPlayerType.Essential)
            order("buttonOrder", miniPlayerButtonOrderKey, if (schemaVersion >= ThemeAppearanceV3) miniPlayerButtons
                else miniPlayerButtons - "smart_shuffle")
            group("visibleButtons") {
                flag("playPause", showMiniPlayerPlayPauseKey, true)
                flag("skipBack", showMiniPlayerSkipBackKey, true)
                flag("skipForward", showMiniPlayerSkipForwardKey, true)
                flag("shuffle", showMiniPlayerShuffleKey, false)
                if (schemaVersion >= ThemeAppearanceV3) {
                    optional("smartShuffle") { flag("smartShuffle", showMiniPlayerSmartShuffleKey, false) }
                }
                flag("repeat", showMiniPlayerRepeatKey, false)
                flag("like", showMiniPlayerLikeKey, false)
                flag("addToPlaylist", showMiniPlayerAddToPlaylistKey, false)
                flag("download", showMiniPlayerDownloadKey, false)
                flag("share", showMiniPlayerShareKey, false)
                flag("radio", showMiniPlayerRadioKey, false)
                flag("audioOutput", showMiniPlayerAudioOutputKey, true)
                flag("sleepTimer", showMiniPlayerSleepTimerKey, false)
                flag("lyrics", showMiniPlayerLyricsKey, false)
                flag("visualizer", showMiniPlayerVisualizerKey, false)
                flag("queue", showMiniPlayerQueueKey, false)
                if (schemaVersion == 1) flag("video", showMiniPlayerVideoKey, false)
                flag("discover", showMiniPlayerDiscoverKey, false)
            }
        }
    }
    option<PlayerType>("playerStyle", playerTypeKey, PlayerType.Essential)
    option<QueueType>("queueStyle", queueTypeKey, QueueType.Modern)
    option<ThumbnailType>("coverStyle", thumbnailTypeKey, ThumbnailType.Modern)
    option<PlayerInfoType>("headerStyle", playerInfoTypeKey, PlayerInfoType.Modern)
    option<PlayerControlsType>("controlsStyle", playerControlsTypeKey, PlayerControlsType.Essential)
    option<PlayerBackgroundColors>("background", playerBackgroundColorsKey, PlayerBackgroundColors.AnimatedGradient)
    option<PlayerTimelineType>("timeline", playerTimelineTypeKey, PlayerTimelineType.Wavy)
    flag("showQueueDuration", showTotalTimeQueueKey, true)
    flag("showCover", showthumbnailKey, true)
    flag("transparentPlayerBar", transparentbarKey, true)
    flag("showLyricsOnCover", showlyricsthumbnailKey, true)
    flag("expandedPlayer", expandedplayerKey, false)
    option<PlayerPlayButtonType>("playButtonStyle", playerPlayButtonTypeKey, PlayerPlayButtonType.CircularRibbed)
    flag("bottomGradient", bottomgradientKey, false)
    flag("visualizerEnabled", visualizerEnabledKey, false)
    number("coverSize", thumbnailSizeDpKey, 0.0..100.0, DEFAULT_THUMBNAIL_SIZE_DP)
    optional("coverSizeLandscape") {
        number("coverSizeLandscape", thumbnailSizeLDpKey, 0.0..100.0, DEFAULT_THUMBNAIL_SIZE_DP, allowDefault = true)
    }
    option<PlayerTimelineSize>("timelineSize", playerTimelineSizeKey, PlayerTimelineSize.Biggest)
    flag("showExpandPlayerButton", expandedplayertoggleKey, false)
    flag("showNextSongs", showNextSongsInPlayerKey, false)
    flag("showRemainingSongTime", showRemainingSongTimeKey, true)
    number("coverRoundnessDp", thumbnailRoundnessDpKey, 0.0..48.0, 12f)
    if (schemaVersion < ThemeAppearanceV3) flag("showTopActionsBar", showTopActionsBarKey, true)
    flag("transparentActionBar", transparentBackgroundPlayerActionBarKey, true)
    when (this) {
        is ExportThemeFields -> if (schemaVersion < ThemeAppearanceV3) {
            values[LEGACY_ACTION_SPACING_FIELD] = JsonPrimitive(true)
        }
        is ImportThemeFields -> if (schemaVersion < ThemeAppearanceV3 || has(LEGACY_ACTION_SPACING_FIELD)) {
            readBoolean(LEGACY_ACTION_SPACING_FIELD)
        }
    }
    if (schemaVersion >= ThemeAppearanceV3 && acceptsPortableKey(actionspacedevenlyKey)) {
        optional("sparseBottomActionsSpacedEvenly") {
            flag("sparseBottomActionsSpacedEvenly", actionspacedevenlyKey, SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT)
        }
    }
    if (schemaVersion >= ThemeAppearanceV3 && acceptsPortableKey(playerActionBarWidthKey)) {
        optional("actionBarWidth") {
            option<PlayerActionBarWidth>("actionBarWidth", playerActionBarWidthKey, PlayerActionBarWidth.Medium)
        }
    }
    if (schemaVersion >= ThemeAppearanceV3 && acceptsPortableKey(playerActionBarFollowsTimelineKey)) {
        optional("actionBarWidthFollowsTimeline") {
            flag("actionBarWidthFollowsTimeline", playerActionBarFollowsTimelineKey, false)
        }
    }
    flag("noBlur", noblurKey, true)
    flag("coverFadingEdge", fadingedgeKey, false)
    flag("carousel", carouselKey, true)
    option<CarouselSize>("carouselSize", carouselSizeKey, CarouselSize.Biggest)
    flag("topPadding", topPaddingKey, true)
    option<AnimatedGradient>("animatedGradient", animatedGradientKey, AnimatedGradient.M3EMorphingCover)
    number("blurStrength", blurStrengthKey, 0.0..100.0, 25f)
    number("expandedCoverFade", thumbnailFadeExKey, 0.0..100.0, 5f)
    number("coverFade", thumbnailFadeKey, 0.0..100.0, 5f)
    number("coverSpacing", thumbnailSpacingKey, -100.0..100.0, 0f)
    flag("showHeaderIcons", playerInfoShowIconsKey, true)
    val actionOrderField = if (schemaVersion >= ThemeAppearanceV3) "bottomActionOrder" else "actionBarOrder"
    val legacyActionIds = playerActionBarThemeIds() - ToolbarAction.AUDIO_VIDEO.id - "smart_shuffle"
    val actionIds = if (schemaVersion >= ThemeAppearanceV3) playerActionBarThemeIds() else legacyActionIds
    optional(actionOrderField) { order(actionOrderField, playerActionBarButtonOrderKey, actionIds) }
    if (schemaVersion >= ThemeAppearanceV3) {
        order(
            "topActionSlots",
            playerActionBarTopSlotsKey,
            playerActionBarThemeIds() + defaultPlayerActionBarTopSlots + emptyPlayerActionBarTopSlot,
            repeats = mapOf(emptyPlayerActionBarTopSlot to defaultPlayerActionBarTopSlots.size),
        )
    }
    group("actionButtons") {
        if (schemaVersion >= ThemeAppearanceV3 && acceptsPortableKey(playerActionBarBottomAudioVideoKey)) {
            optional("audioVideo") { flag("audioVideo", playerActionBarBottomAudioVideoKey, false) }
        }
        flag("addToPlaylist", showButtonPlayerAddToPlaylistKey, true)
        flag("arrow", showButtonPlayerArrowKey, true)
        flag("download", showButtonPlayerDownloadKey, true)
        flag("loop", showButtonPlayerLoopKey, false)
        flag("lyrics", showButtonPlayerLyricsKey, true)
        flag("shuffle", showButtonPlayerShuffleKey, true)
        if (schemaVersion >= ThemeAppearanceV3) {
            optional("smartShuffle") { flag("smartShuffle", showButtonPlayerSmartShuffleKey, false) }
        }
        flag("sleepTimer", showButtonPlayerSleepTimerKey, false)
        flag("menu", showButtonPlayerMenuKey, false)
        flag("startRadio", showButtonPlayerStartRadioKey, false)
        flag("discover", showButtonPlayerDiscoverKey, false)
        if (schemaVersion == 1) flag("video", showButtonPlayerVideoKey, showButtonPlayerVideoDefault)
    }
}

internal fun validateSubtitleSize(plain: Map<String, *>) {
    val size = plain[videoSubtitleSizeKey] ?: return
    require(size is Int && size in videoSubtitleSizes) { "Unsupported subtitle size" }
}
