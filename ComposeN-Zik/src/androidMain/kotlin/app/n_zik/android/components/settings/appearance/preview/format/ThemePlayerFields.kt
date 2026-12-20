package app.n_zik.android.components.settings.appearance.preview.format

import enums.VisualizerWhiteColorOption
import kotlinx.serialization.json.JsonPrimitive

import app.n_zik.android.components.dialog.settings.player.playerActionBarThemeIds
import app.n_zik.android.components.settings.common.controls.videoSubtitleSizes
import app.n_zik.android.components.settings.ui.ToolbarAction
import app.n_zik.android.core.settings.DEFAULT_THUMBNAIL_SIZE_DP
import app.n_zik.android.enums.AnimatedGradient
import app.n_zik.android.enums.BackgroundProgress
import app.n_zik.android.enums.CarouselSize
import app.n_zik.android.enums.IconLikeType
import app.n_zik.android.enums.MiniPlayerButton
import app.n_zik.android.enums.MiniPlayerType
import app.n_zik.android.enums.MusicAnimationType
import app.n_zik.android.enums.NotificationButtons
import app.n_zik.android.enums.PlayerActionBarWidth
import app.n_zik.android.enums.PlayerBackgroundColors
import app.n_zik.android.enums.PlayerControlsColors
import app.n_zik.android.enums.PlayerControlsType
import app.n_zik.android.enums.PlayerInfoType
import app.n_zik.android.enums.PlayerOpeningMode
import app.n_zik.android.enums.PlayerPlayButtonType
import app.n_zik.android.enums.PlayerSwipeSensitivity
import app.n_zik.android.enums.PlayerTimelineSize
import app.n_zik.android.enums.PlayerTimelineType
import app.n_zik.android.enums.PlayerType
import app.n_zik.android.enums.PlayerVisualizerType
import app.n_zik.android.enums.QueueType
import app.n_zik.android.enums.ShakeSensitivityTheme
import app.n_zik.android.enums.SongsNumber
import app.n_zik.android.enums.SwipeAnimationNoThumbnail
import app.n_zik.android.enums.ThumbnailCoverType
import app.n_zik.android.enums.ThumbnailType
import app.n_zik.android.enums.lyrics.LyricsAlignment
import app.n_zik.android.enums.lyrics.LyricsBackground
import app.n_zik.android.enums.lyrics.LyricsColor
import app.n_zik.android.enums.lyrics.LyricsFontSize
import app.n_zik.android.enums.lyrics.LyricsHighlight
import app.n_zik.android.enums.lyrics.LyricsOutline
import app.n_zik.android.enums.lyrics.LyricsType
import app.n_zik.android.themed.n_zik.screen.player.defaultPlayerActionBarTopSlots
import app.n_zik.android.themed.n_zik.screen.player.emptyPlayerActionBarTopSlot
import app.n_zik.android.themed.n_zik.screen.player.playerActionBarBottomAudioVideoKey
import app.n_zik.android.themed.n_zik.screen.player.playerActionBarTopSlotsKey
import app.n_zik.android.utils.DEFAULT_HOLD_TO_SPEED_UP_RATE
import app.n_zik.android.utils.DEFAULT_VIDEO_SUBTITLE_SIZE
import app.n_zik.android.utils.SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT
import app.n_zik.android.utils.VinylSizeKey
import app.n_zik.android.utils.actionExpandedKey
import app.n_zik.android.utils.actionspacedevenlyKey
import app.n_zik.android.utils.albumCoverRotationKey
import app.n_zik.android.utils.animatedGradientKey
import app.n_zik.android.utils.autoHideLyricsButtonsKey
import app.n_zik.android.utils.autoHideVideoButtonsKey
import app.n_zik.android.utils.backgroundProgressKey
import app.n_zik.android.utils.blackBackgroundForVisThumbnailKey
import app.n_zik.android.utils.blackgradientKey
import app.n_zik.android.utils.blurStrengthKey
import app.n_zik.android.utils.bottomgradientKey
import app.n_zik.android.utils.buttonzoomoutKey
import app.n_zik.android.utils.carouselKey
import app.n_zik.android.utils.carouselSizeKey
import app.n_zik.android.utils.clickOnLyricsTextKey
import app.n_zik.android.utils.controlsExpandedKey
import app.n_zik.android.utils.coverThumbnailAnimationKey
import app.n_zik.android.utils.cropVideoThumbnailsKey
import app.n_zik.android.utils.currentVisualizerKey
import app.n_zik.android.utils.defaultLyricsCoverDimmingOpacity
import app.n_zik.android.utils.defaultVisualizerCoverDimmingOpacity
import app.n_zik.android.utils.disableClosingPlayerSwipingDownKey
import app.n_zik.android.utils.disablePlayerHorizontalSwipeKey
import app.n_zik.android.utils.disableScrollingTextKey
import app.n_zik.android.utils.effectRotationDefault
import app.n_zik.android.utils.effectRotationKey
import app.n_zik.android.utils.expandedplayerKey
import app.n_zik.android.utils.expandedplayertoggleKey
import app.n_zik.android.utils.fadingedgeKey
import app.n_zik.android.utils.holdToSpeedUpKey
import app.n_zik.android.utils.holdToSpeedUpRateKey
import app.n_zik.android.utils.iconLikeTypeKey
import app.n_zik.android.utils.karaokeRespectAgentPositionKey
import app.n_zik.android.utils.keepPlayerMinimizedKey
import app.n_zik.android.utils.landscapeControlsKey
import app.n_zik.android.utils.lyricsAlignmentKey
import app.n_zik.android.utils.lyricsBackgroundKey
import app.n_zik.android.utils.lyricsColorKey
import app.n_zik.android.utils.lyricsCoverDimmingEnabledKey
import app.n_zik.android.utils.lyricsCoverDimmingOpacityKey
import app.n_zik.android.utils.lyricsCustomColorKey
import app.n_zik.android.utils.lyricsFontSizeKey
import app.n_zik.android.utils.lyricsHighlightKey
import app.n_zik.android.utils.lyricsIntervalIndicatorKey
import app.n_zik.android.utils.lyricsOutlineKey
import app.n_zik.android.utils.lyricsSizeAnimateKey
import app.n_zik.android.utils.lyricsSizeKey
import app.n_zik.android.utils.lyricsSizeLKey
import app.n_zik.android.utils.lyricsTypeKey
import app.n_zik.android.utils.m3eAlwaysShowShapesKey
import app.n_zik.android.utils.miniPlayerButtonOrderKey
import app.n_zik.android.utils.miniPlayerTypeKey
import app.n_zik.android.utils.miniQueueExpandedKey
import app.n_zik.android.utils.noblurKey
import app.n_zik.android.utils.notificationPlayerFirstIconKey
import app.n_zik.android.utils.notificationPlayerSecondIconKey
import app.n_zik.android.utils.nowPlayingIndicatorKey
import app.n_zik.android.utils.playerActionBarButtonOrderKey
import app.n_zik.android.utils.playerActionBarFollowsTimelineKey
import app.n_zik.android.utils.playerActionBarWidthKey
import app.n_zik.android.utils.playerBackdropKey
import app.n_zik.android.utils.playerBackgroundColorsKey
import app.n_zik.android.utils.playerControlsColorsKey
import app.n_zik.android.utils.playerControlsTypeKey
import app.n_zik.android.utils.playerEnableLyricsPopupMessageKey
import app.n_zik.android.utils.playerInfoShowIconsKey
import app.n_zik.android.utils.playerInfoTypeKey
import app.n_zik.android.utils.playerOpeningModeKey
import app.n_zik.android.utils.playerPlayButtonTypeKey
import app.n_zik.android.utils.playerSwapControlsWithTimelineKey
import app.n_zik.android.utils.playerSwipeSensitivityKey
import app.n_zik.android.utils.playerTimelineSizeKey
import app.n_zik.android.utils.playerTimelineTypeKey
import app.n_zik.android.utils.playerTypeKey
import app.n_zik.android.utils.playerVisualizerTypeKey
import app.n_zik.android.utils.playlistindicatorKey
import app.n_zik.android.utils.queueDurationExpandedKey
import app.n_zik.android.utils.queueTypeKey
import app.n_zik.android.utils.romanizationEnabledKey
import app.n_zik.android.utils.rotatingAlbumCoverKey
import app.n_zik.android.utils.shakeSensitivityThemeKey
import app.n_zik.android.utils.showBackgroundLyricsKey
import app.n_zik.android.utils.showButtonPlayerAddToPlaylistKey
import app.n_zik.android.utils.showButtonPlayerArrowKey
import app.n_zik.android.utils.showButtonPlayerDiscoverKey
import app.n_zik.android.utils.showButtonPlayerDownloadKey
import app.n_zik.android.utils.showButtonPlayerLoopKey
import app.n_zik.android.utils.showButtonPlayerLyricsKey
import app.n_zik.android.utils.showButtonPlayerMenuKey
import app.n_zik.android.utils.showButtonPlayerShuffleKey
import app.n_zik.android.utils.showButtonPlayerSleepTimerKey
import app.n_zik.android.utils.showButtonPlayerSmartShuffleKey
import app.n_zik.android.utils.showButtonPlayerStartRadioKey
import app.n_zik.android.utils.showButtonPlayerSystemEqualizerKey
import app.n_zik.android.utils.showButtonPlayerVideoDefault
import app.n_zik.android.utils.showButtonPlayerVideoKey
import app.n_zik.android.utils.showCoverThumbnailAnimationKey
import app.n_zik.android.utils.showDownloadButtonBackgroundPlayerKey
import app.n_zik.android.utils.showLikeButtonBackgroundPlayerKey
import app.n_zik.android.utils.showLyricsStateKey
import app.n_zik.android.utils.showMiniPlayerAddToPlaylistKey
import app.n_zik.android.utils.showMiniPlayerAudioOutputKey
import app.n_zik.android.utils.showMiniPlayerDiscoverKey
import app.n_zik.android.utils.showMiniPlayerDownloadKey
import app.n_zik.android.utils.showMiniPlayerLikeKey
import app.n_zik.android.utils.showMiniPlayerLyricsKey
import app.n_zik.android.utils.showMiniPlayerPlayPauseKey
import app.n_zik.android.utils.showMiniPlayerQueueKey
import app.n_zik.android.utils.showMiniPlayerRadioKey
import app.n_zik.android.utils.showMiniPlayerRepeatKey
import app.n_zik.android.utils.showMiniPlayerShareKey
import app.n_zik.android.utils.showMiniPlayerShuffleKey
import app.n_zik.android.utils.showMiniPlayerSkipBackKey
import app.n_zik.android.utils.showMiniPlayerSkipForwardKey
import app.n_zik.android.utils.showMiniPlayerSleepTimerKey
import app.n_zik.android.utils.showMiniPlayerSmartShuffleKey
import app.n_zik.android.utils.showMiniPlayerVideoKey
import app.n_zik.android.utils.showMiniPlayerVisualizerKey
import app.n_zik.android.utils.showNextSongsInPlayerKey
import app.n_zik.android.utils.showRemainingSongTimeKey
import app.n_zik.android.utils.showSecondLineKey
import app.n_zik.android.utils.showSkipTimeButtonsKey
import app.n_zik.android.utils.showTopActionsBarKey
import app.n_zik.android.utils.showTotalTimeQueueKey
import app.n_zik.android.utils.showVisualizerButtonsKey
import app.n_zik.android.utils.showVisualizerStateKey
import app.n_zik.android.utils.showalbumcoverKey
import app.n_zik.android.utils.showlyricsthumbnailKey
import app.n_zik.android.utils.showsongsKey
import app.n_zik.android.utils.showthumbnailKey
import app.n_zik.android.utils.showvisthumbnailKey
import app.n_zik.android.utils.statsExpandedKey
import app.n_zik.android.utils.statsfornerdsKey
import app.n_zik.android.utils.swipeAnimationsNoThumbnailKey
import app.n_zik.android.utils.swipeUpQueueKey
import app.n_zik.android.utils.tapqueueKey
import app.n_zik.android.utils.textoutlineKey
import app.n_zik.android.utils.thumbnailFadeExKey
import app.n_zik.android.utils.thumbnailFadeKey
import app.n_zik.android.utils.thumbnailRoundnessDpKey
import app.n_zik.android.utils.thumbnailSizeDpKey
import app.n_zik.android.utils.thumbnailSizeLDpKey
import app.n_zik.android.utils.thumbnailSpacingKey
import app.n_zik.android.utils.thumbnailSpacingLKey
import app.n_zik.android.utils.thumbnailTapEnabledKey
import app.n_zik.android.utils.thumbnailTypeKey
import app.n_zik.android.utils.thumbnailpauseKey
import app.n_zik.android.utils.timelineExpandedKey
import app.n_zik.android.utils.titleExpandedKey
import app.n_zik.android.utils.topPaddingKey
import app.n_zik.android.utils.transparentBackgroundPlayerActionBarKey
import app.n_zik.android.utils.transparentbarKey
import app.n_zik.android.utils.videoSubtitleBackgroundKey
import app.n_zik.android.utils.videoSubtitleSizeKey
import app.n_zik.android.utils.visualizerCoverDimmingOpacityKey
import app.n_zik.android.utils.visualizerCustomColorKey
import app.n_zik.android.utils.visualizerEnabledKey
import app.n_zik.android.utils.visualizerLineThicknessKey
import app.n_zik.android.utils.visualizerWhiteColorOptionKey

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
