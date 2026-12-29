package app.n_zik.android.feature.settings.components.appearance.preview.format

import kotlinx.serialization.json.JsonPrimitive

import app.n_zik.android.data.settings.DEFAULT_HOLD_TO_SPEED_UP_RATE
import app.n_zik.android.data.settings.DEFAULT_THUMBNAIL_SIZE_DP
import app.n_zik.android.data.settings.DEFAULT_VIDEO_SUBTITLE_SIZE
import app.n_zik.android.data.settings.SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT
import app.n_zik.android.data.settings.VinylSizeKey
import app.n_zik.android.data.settings.actionExpandedKey
import app.n_zik.android.data.settings.actionspacedevenlyKey
import app.n_zik.android.data.settings.albumCoverRotationKey
import app.n_zik.android.data.settings.animatedGradientKey
import app.n_zik.android.data.settings.autoHideLyricsButtonsKey
import app.n_zik.android.data.settings.autoHideVideoButtonsKey
import app.n_zik.android.data.settings.backgroundProgressKey
import app.n_zik.android.data.settings.blackBackgroundForVisThumbnailKey
import app.n_zik.android.data.settings.blackgradientKey
import app.n_zik.android.data.settings.blurStrengthKey
import app.n_zik.android.data.settings.bottomgradientKey
import app.n_zik.android.data.settings.buttonzoomoutKey
import app.n_zik.android.data.settings.carouselKey
import app.n_zik.android.data.settings.carouselSizeKey
import app.n_zik.android.data.settings.clickOnLyricsTextKey
import app.n_zik.android.data.settings.controlsExpandedKey
import app.n_zik.android.data.settings.coverThumbnailAnimationKey
import app.n_zik.android.data.settings.cropVideoThumbnailsKey
import app.n_zik.android.data.settings.currentVisualizerKey
import app.n_zik.android.data.settings.defaultLyricsCoverDimmingOpacity
import app.n_zik.android.data.settings.defaultVisualizerCoverDimmingOpacity
import app.n_zik.android.data.settings.disableClosingPlayerSwipingDownKey
import app.n_zik.android.data.settings.disablePlayerHorizontalSwipeKey
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.effectRotationDefault
import app.n_zik.android.data.settings.effectRotationKey
import app.n_zik.android.data.settings.expandedplayerKey
import app.n_zik.android.data.settings.expandedplayertoggleKey
import app.n_zik.android.data.settings.fadingedgeKey
import app.n_zik.android.data.settings.holdToSpeedUpKey
import app.n_zik.android.data.settings.holdToSpeedUpRateKey
import app.n_zik.android.data.settings.iconLikeTypeKey
import app.n_zik.android.data.settings.karaokeRespectAgentPositionKey
import app.n_zik.android.data.settings.keepPlayerMinimizedKey
import app.n_zik.android.data.settings.landscapeControlsKey
import app.n_zik.android.data.settings.lyricsAlignmentKey
import app.n_zik.android.data.settings.lyricsBackgroundKey
import app.n_zik.android.data.settings.lyricsColorKey
import app.n_zik.android.data.settings.lyricsCoverDimmingEnabledKey
import app.n_zik.android.data.settings.lyricsCoverDimmingOpacityKey
import app.n_zik.android.data.settings.lyricsCustomColorKey
import app.n_zik.android.data.settings.lyricsFontSizeKey
import app.n_zik.android.data.settings.lyricsHighlightKey
import app.n_zik.android.data.settings.lyricsIntervalIndicatorKey
import app.n_zik.android.data.settings.lyricsOutlineKey
import app.n_zik.android.data.settings.lyricsSizeAnimateKey
import app.n_zik.android.data.settings.lyricsSizeKey
import app.n_zik.android.data.settings.lyricsSizeLKey
import app.n_zik.android.data.settings.lyricsTypeKey
import app.n_zik.android.data.settings.m3eAlwaysShowShapesKey
import app.n_zik.android.data.settings.miniPlayerButtonOrderKey
import app.n_zik.android.data.settings.miniPlayerQualityKey
import app.n_zik.android.data.settings.miniPlayerTypeKey
import app.n_zik.android.data.settings.miniQueueExpandedKey
import app.n_zik.android.data.settings.noblurKey
import app.n_zik.android.data.settings.notificationPlayerFirstIconKey
import app.n_zik.android.data.settings.notificationPlayerSecondIconKey
import app.n_zik.android.data.settings.nowPlayingIndicatorKey
import app.n_zik.android.data.settings.options.DefaultPlaybackFadeDuration
import app.n_zik.android.data.settings.playbackFadeAudioDurationKey
import app.n_zik.android.data.settings.playerActionBarButtonOrderKey
import app.n_zik.android.data.settings.playerActionBarFollowsTimelineKey
import app.n_zik.android.data.settings.playerActionBarWidthKey
import app.n_zik.android.data.settings.playerBackdropKey
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.playerControlsColorsKey
import app.n_zik.android.data.settings.playerControlsTypeKey
import app.n_zik.android.data.settings.playerEnableLyricsPopupMessageKey
import app.n_zik.android.data.settings.playerInfoShowIconsKey
import app.n_zik.android.data.settings.playerInfoTypeKey
import app.n_zik.android.data.settings.playerMenuQualityKey
import app.n_zik.android.data.settings.playerOpeningModeKey
import app.n_zik.android.data.settings.playerPlayButtonTypeKey
import app.n_zik.android.data.settings.playerSwapControlsWithTimelineKey
import app.n_zik.android.data.settings.playerSwipeSensitivityKey
import app.n_zik.android.data.settings.playerTimelineQualityKey
import app.n_zik.android.data.settings.playerTimelineSizeKey
import app.n_zik.android.data.settings.playerTimelineTypeKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.playerVisualizerTypeKey
import app.n_zik.android.data.settings.playlistindicatorKey
import app.n_zik.android.data.settings.queueDurationExpandedKey
import app.n_zik.android.data.settings.queueTypeKey
import app.n_zik.android.data.settings.romanizationEnabledKey
import app.n_zik.android.data.settings.rotatingAlbumCoverKey
import app.n_zik.android.data.settings.shakeSensitivityThemeKey
import app.n_zik.android.data.settings.showBackgroundLyricsKey
import app.n_zik.android.data.settings.showButtonPlayerAddToPlaylistKey
import app.n_zik.android.data.settings.showButtonPlayerArrowKey
import app.n_zik.android.data.settings.showButtonPlayerDiscoverKey
import app.n_zik.android.data.settings.showButtonPlayerDownloadKey
import app.n_zik.android.data.settings.showButtonPlayerLoopKey
import app.n_zik.android.data.settings.showButtonPlayerLyricsKey
import app.n_zik.android.data.settings.showButtonPlayerMenuKey
import app.n_zik.android.data.settings.showButtonPlayerShuffleKey
import app.n_zik.android.data.settings.showButtonPlayerSleepTimerKey
import app.n_zik.android.data.settings.showButtonPlayerSmartShuffleKey
import app.n_zik.android.data.settings.showButtonPlayerStartRadioKey
import app.n_zik.android.data.settings.showButtonPlayerSystemEqualizerKey
import app.n_zik.android.data.settings.showButtonPlayerVideoDefault
import app.n_zik.android.data.settings.showButtonPlayerVideoKey
import app.n_zik.android.data.settings.showCoverThumbnailAnimationKey
import app.n_zik.android.data.settings.showDownloadButtonBackgroundPlayerKey
import app.n_zik.android.data.settings.showLikeButtonBackgroundPlayerKey
import app.n_zik.android.data.settings.showLyricsStateKey
import app.n_zik.android.data.settings.showMiniPlayerAddToPlaylistKey
import app.n_zik.android.data.settings.showMiniPlayerAudioOutputKey
import app.n_zik.android.data.settings.showMiniPlayerDiscoverKey
import app.n_zik.android.data.settings.showMiniPlayerDownloadKey
import app.n_zik.android.data.settings.showMiniPlayerLikeKey
import app.n_zik.android.data.settings.showMiniPlayerLyricsKey
import app.n_zik.android.data.settings.showMiniPlayerPlayPauseKey
import app.n_zik.android.data.settings.showMiniPlayerQueueKey
import app.n_zik.android.data.settings.showMiniPlayerRadioKey
import app.n_zik.android.data.settings.showMiniPlayerRepeatKey
import app.n_zik.android.data.settings.showMiniPlayerShareKey
import app.n_zik.android.data.settings.showMiniPlayerShuffleKey
import app.n_zik.android.data.settings.showMiniPlayerSkipBackKey
import app.n_zik.android.data.settings.showMiniPlayerSkipForwardKey
import app.n_zik.android.data.settings.showMiniPlayerSleepTimerKey
import app.n_zik.android.data.settings.showMiniPlayerSmartShuffleKey
import app.n_zik.android.data.settings.showMiniPlayerVideoKey
import app.n_zik.android.data.settings.showMiniPlayerVisualizerKey
import app.n_zik.android.data.settings.showNextSongsInPlayerKey
import app.n_zik.android.data.settings.showRemainingSongTimeKey
import app.n_zik.android.data.settings.showSecondLineKey
import app.n_zik.android.data.settings.showSkipTimeButtonsKey
import app.n_zik.android.data.settings.showTopActionsBarKey
import app.n_zik.android.data.settings.showTotalTimeQueueKey
import app.n_zik.android.data.settings.showVisualizerButtonsKey
import app.n_zik.android.data.settings.showVisualizerStateKey
import app.n_zik.android.data.settings.showalbumcoverKey
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.data.settings.showsongsKey
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.data.settings.showvisthumbnailKey
import app.n_zik.android.data.settings.statsExpandedKey
import app.n_zik.android.data.settings.statsfornerdsKey
import app.n_zik.android.data.settings.swipeAnimationsNoThumbnailKey
import app.n_zik.android.data.settings.swipeUpQueueKey
import app.n_zik.android.data.settings.tapqueueKey
import app.n_zik.android.data.settings.textoutlineKey
import app.n_zik.android.data.settings.thumbnailFadeExKey
import app.n_zik.android.data.settings.thumbnailFadeKey
import app.n_zik.android.data.settings.thumbnailRoundnessDpKey
import app.n_zik.android.data.settings.thumbnailSizeDpKey
import app.n_zik.android.data.settings.thumbnailSizeLDpKey
import app.n_zik.android.data.settings.thumbnailSpacingKey
import app.n_zik.android.data.settings.thumbnailSpacingLKey
import app.n_zik.android.data.settings.thumbnailTapEnabledKey
import app.n_zik.android.data.settings.thumbnailTypeKey
import app.n_zik.android.data.settings.thumbnailpauseKey
import app.n_zik.android.data.settings.timelineExpandedKey
import app.n_zik.android.data.settings.titleExpandedKey
import app.n_zik.android.data.settings.topPaddingKey
import app.n_zik.android.data.settings.transparentBackgroundPlayerActionBarKey
import app.n_zik.android.data.settings.transparentbarKey
import app.n_zik.android.data.settings.videoSubtitleBackgroundKey
import app.n_zik.android.data.settings.videoSubtitleSizeKey
import app.n_zik.android.data.settings.visualizerCoverDimmingOpacityKey
import app.n_zik.android.data.settings.visualizerCustomColorKey
import app.n_zik.android.data.settings.visualizerEnabledKey
import app.n_zik.android.data.settings.visualizerLineThicknessKey
import app.n_zik.android.data.settings.visualizerWhiteColorOptionKey
import app.n_zik.android.design.theme.options.AnimatedGradient
import app.n_zik.android.design.theme.options.CarouselSize
import app.n_zik.android.design.theme.options.IconLikeType
import app.n_zik.android.design.theme.options.MusicAnimationType
import app.n_zik.android.design.theme.options.ShakeSensitivityTheme
import app.n_zik.android.design.theme.options.SwipeAnimationNoThumbnail
import app.n_zik.android.design.theme.options.ThumbnailCoverType
import app.n_zik.android.design.theme.options.ThumbnailType
import app.n_zik.android.feature.library.options.SongsNumber
import app.n_zik.android.feature.lyrics.options.LyricsAlignment
import app.n_zik.android.feature.lyrics.options.LyricsBackground
import app.n_zik.android.feature.lyrics.options.LyricsColor
import app.n_zik.android.feature.lyrics.options.LyricsFontSize
import app.n_zik.android.feature.lyrics.options.LyricsHighlight
import app.n_zik.android.feature.lyrics.options.LyricsOutline
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.feature.player.components.actions.defaultPlayerActionBarTopSlots
import app.n_zik.android.feature.player.components.actions.emptyPlayerActionBarTopSlot
import app.n_zik.android.feature.player.components.actions.playerActionBarBottomAudioVideoKey
import app.n_zik.android.feature.player.components.actions.playerActionBarTopSlotsKey
import app.n_zik.android.feature.player.options.BackgroundProgress
import app.n_zik.android.feature.player.options.MiniPlayerButton
import app.n_zik.android.feature.player.options.MiniPlayerType
import app.n_zik.android.feature.player.options.NotificationButtons
import app.n_zik.android.feature.player.options.PlayerActionBarWidth
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerControlsColors
import app.n_zik.android.feature.player.options.PlayerControlsType
import app.n_zik.android.feature.player.options.PlayerInfoType
import app.n_zik.android.feature.player.options.PlayerOpeningMode
import app.n_zik.android.feature.player.options.PlayerPlayButtonType
import app.n_zik.android.feature.player.options.PlayerSwipeSensitivity
import app.n_zik.android.feature.player.options.PlayerTimelineSize
import app.n_zik.android.feature.player.options.PlayerTimelineType
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.options.PlayerVisualizerType
import app.n_zik.android.feature.player.options.QueueType
import app.n_zik.android.feature.settings.components.common.controls.videoSubtitleSizes
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.feature.settings.dialog.player.playerActionBarThemeIds
import app.n_zik.android.nextvisualizer.options.VisualizerWhiteColorOption

private val miniPlayerButtons by lazy { MiniPlayerButton.entries.map { wireName(it.name).replace('-', '_') }.toSet() }

internal fun ThemeFields.player(schemaVersion: Int) {

    playerPlaybackFields(schemaVersion)
    playerGestureFields()
    playerVisualFields(schemaVersion)
    playerQueueFields(schemaVersion)
    playerLyricFields(schemaVersion)
    miniPlayerFields(schemaVersion)
    playerLayoutFields()
    playerActionBarFields(schemaVersion)
    playerArtworkFields()
    playerButtonFields(schemaVersion)
}

internal fun validateSubtitleSize(plain: Map<String, *>) {
    val size = plain[videoSubtitleSizeKey] ?: return
    require(size is Int && size in videoSubtitleSizes) { "Unsupported subtitle size" }
}

private fun ThemeFields.acceptsV3Key(schemaVersion: Int, key: String): Boolean =
    schemaVersion >= ThemeAppearanceV3 && acceptsPortableKey(key)

private fun ThemeFields.playerPlaybackFields(schemaVersion: Int) {
    if (schemaVersion >= ThemeAppearanceV2) {
        optional("openingMode") { option<PlayerOpeningMode>("openingMode", playerOpeningModeKey, PlayerOpeningMode.Audio) }
        optional("holdToSpeedUp") { flag("holdToSpeedUp", holdToSpeedUpKey, false) }
        optional("holdToSpeedUpRate") { number("holdToSpeedUpRate", holdToSpeedUpRateKey, 1.1..4.0, DEFAULT_HOLD_TO_SPEED_UP_RATE) }
        if (this !is ExportThemeFields || hasPreference(m3eAlwaysShowShapesKey)) {
            optional("m3eAlwaysShowShapes") { flag("m3eAlwaysShowShapes", m3eAlwaysShowShapesKey, false) }
        }
    }
    if (schemaVersion >= ThemeAppearanceV3) {
        optional("showMiniPlayerQuality") { flag("showMiniPlayerQuality", miniPlayerQualityKey, true) }
        optional("showPlayerMenuQuality") { flag("showPlayerMenuQuality", playerMenuQualityKey, true) }
        optional("showPlayerQuality") { flag("showPlayerQuality", playerTimelineQualityKey, true) }
        optional("pauseResumeFade") {
            option("pauseResumeFade", playbackFadeAudioDurationKey, DefaultPlaybackFadeDuration)
        }
        for (key in listOf(autoHideVideoButtonsKey, autoHideLyricsButtonsKey)) {
            if (acceptsPortableKey(key)) optional(key) { flag(key, key, true) }
        }
    }
    if (acceptsV3Key(schemaVersion, videoSubtitleSizeKey)) {
        optional("videoSubtitleSize") { integer("videoSubtitleSize", videoSubtitleSizeKey, DEFAULT_VIDEO_SUBTITLE_SIZE) }
    }
    if (acceptsV3Key(schemaVersion, videoSubtitleBackgroundKey)) {
        optional("videoSubtitleBackground") { flag("videoSubtitleBackground", videoSubtitleBackgroundKey, true) }
    }
}

private fun ThemeFields.playerGestureFields() {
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
}

private fun ThemeFields.playerVisualFields(schemaVersion: Int) {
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
    if (acceptsV3Key(schemaVersion, visualizerCoverDimmingOpacityKey)) {
        optional("visualizerCoverDimmingOpacity") {
            number("visualizerCoverDimmingOpacity", visualizerCoverDimmingOpacityKey, 0.0..1.0, defaultVisualizerCoverDimmingOpacity)
        }
    }
    optional("showVisualizerButtons") { flag("showVisualizerButtons", showVisualizerButtonsKey, true) }
    optional("buttonzoomout") { flag("buttonzoomout", buttonzoomoutKey, true) }
    optional("thumbnailpause") { flag("thumbnailpause", thumbnailpauseKey, true) }
}

private fun ThemeFields.playerQueueFields(schemaVersion: Int) {
    optional("cropVideoThumbnails") { flag("cropVideoThumbnails", cropVideoThumbnailsKey, true) }
    optional("showsongs") { option<SongsNumber>("showsongs", showsongsKey, SongsNumber.`2`) }
    optional("showalbumcover") { flag("showalbumcover", showalbumcoverKey, true) }
    optional("tapqueue") { flag("tapqueue", tapqueueKey, true) }
    optional("swipeUpQueue") { flag("swipeUpQueue", swipeUpQueueKey, true) }
    val includeLegacyStats = schemaVersion < ThemeAppearanceV3 || this !is ExportThemeFields
    if (includeLegacyStats) optional(LEGACY_STATS_FIELD) { flag(LEGACY_STATS_FIELD, statsfornerdsKey, false) }
    optional("queueDurationExpanded") { flag("queueDurationExpanded", queueDurationExpandedKey, true) }
    optional("titleExpanded") { flag("titleExpanded", titleExpandedKey, true) }
    optional("timelineExpanded") { flag("timelineExpanded", timelineExpandedKey, true) }
    optional("controlsExpanded") { flag("controlsExpanded", controlsExpandedKey, true) }
    optional("miniQueueExpanded") { flag("miniQueueExpanded", miniQueueExpandedKey, true) }
    if (includeLegacyStats) optional(LEGACY_EXPANDED_STATS_FIELD) { flag(LEGACY_EXPANDED_STATS_FIELD, statsExpandedKey, true) }
    optional("actionExpanded") { flag("actionExpanded", actionExpandedKey, true) }
    optional("showCoverThumbnailAnimation") { flag("showCoverThumbnailAnimation", showCoverThumbnailAnimationKey, false) }
    optional("coverThumbnailAnimation") { option<ThumbnailCoverType>("coverThumbnailAnimation", coverThumbnailAnimationKey, ThumbnailCoverType.Vinyl) }
    optional("thumbnailSpacingL") { number("thumbnailSpacingL", thumbnailSpacingLKey, -100.0..100.0, 0f) }
    optional("vinylSize") { number("vinylSize", VinylSizeKey, 0.0..100.0, 50f) }
    optional("swipeAnimationsNoThumbnail") { option<SwipeAnimationNoThumbnail>("swipeAnimationsNoThumbnail", swipeAnimationsNoThumbnailKey, SwipeAnimationNoThumbnail.Sliding) }
    optional("rotatingAlbumCover") { flag("rotatingAlbumCover", rotatingAlbumCoverKey, false) }
    optional("albumCoverRotation") { flag("albumCoverRotation", albumCoverRotationKey, false) }
}

private fun ThemeFields.playerLyricFields(schemaVersion: Int) {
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
            if (acceptsV3Key(schemaVersion, lyricsCoverDimmingEnabledKey)) {
                optional("coverDimmingEnabled") { flag("coverDimmingEnabled", lyricsCoverDimmingEnabledKey, true) }
            }
            if (acceptsV3Key(schemaVersion, lyricsCoverDimmingOpacityKey)) {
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
}

private fun ThemeFields.miniPlayerFields(schemaVersion: Int) {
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
}

private fun ThemeFields.playerLayoutFields() {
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
}

private fun ThemeFields.playerActionBarFields(schemaVersion: Int) {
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
    if (acceptsV3Key(schemaVersion, actionspacedevenlyKey)) {
        optional("sparseBottomActionsSpacedEvenly") {
            flag("sparseBottomActionsSpacedEvenly", actionspacedevenlyKey, SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT)
        }
    }
    if (acceptsV3Key(schemaVersion, playerActionBarWidthKey)) {
        optional("actionBarWidth") {
            option<PlayerActionBarWidth>("actionBarWidth", playerActionBarWidthKey, PlayerActionBarWidth.Medium)
        }
    }
    if (acceptsV3Key(schemaVersion, playerActionBarFollowsTimelineKey)) {
        optional("actionBarWidthFollowsTimeline") {
            flag("actionBarWidthFollowsTimeline", playerActionBarFollowsTimelineKey, false)
        }
    }
}

private fun ThemeFields.playerArtworkFields() {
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
}

private fun ThemeFields.playerButtonFields(schemaVersion: Int) {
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
        if (acceptsV3Key(schemaVersion, playerActionBarBottomAudioVideoKey)) {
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
