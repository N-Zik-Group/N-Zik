package app.n_zik.android.components.player.lyrics

import java.util.Locale
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.with
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import dev.rebelonion.translator.Translator
import kotlinx.coroutines.flow.emptyFlow
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.frame.LocalRequireNativeDialogWindow
import app.n_zik.android.components.dialog.player.ShowOffsetDialog
import app.n_zik.android.components.dialog.song.lyrics.EditLyricsDialog
import app.n_zik.android.components.glass.dialog.canHostGlassMenuSheet
import app.n_zik.android.components.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.components.glass.overlay.OverlayFade
import app.n_zik.android.components.glass.overlay.glassOverlayCanvasViewport
import app.n_zik.android.components.glass.overlay.overlayViewportShape
import app.n_zik.android.components.glass.policy.glassRenderer
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.menu.state.LocalMenuState
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.components.player.actions.rememberOverlayButtons
import app.n_zik.android.components.player.artwork.LocalPlayerCoverOverlay
import app.n_zik.android.components.player.artwork.coverDimmingAlpha
import app.n_zik.android.components.player.lyrics.fetching.LyricsFetcher
import app.n_zik.android.components.player.lyrics.fetching.resetGlobalAttemptForType
import app.n_zik.android.components.player.lyrics.karaoke.karaokeClipRectsDebugKey
import app.n_zik.android.components.player.lyrics.overlay.LyricsCopyEffect
import app.n_zik.android.components.player.lyrics.overlay.LyricsGlassScene
import app.n_zik.android.components.player.lyrics.overlay.LyricsOverlayLoadState
import app.n_zik.android.components.player.lyrics.overlay.LyricsOverlaySettings
import app.n_zik.android.components.player.lyrics.overlay.LyricsOverlayTransportControls
import app.n_zik.android.components.player.lyrics.overlay.LyricsSizeDialogPresence
import app.n_zik.android.enums.lyrics.LyricsProvider
import app.n_zik.android.components.player.lyrics.provider.LyricsProviderPreferenceDialog
import app.n_zik.android.components.player.lyrics.provider.LyricsTrackSelector
import app.n_zik.android.components.player.lyrics.rendering.LyricsRenderer
import app.n_zik.android.components.player.lyrics.rendering.rememberLyricsArtwork
import app.n_zik.android.components.settings.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.components.theme.LocalNativeSurfaceMix
import app.n_zik.android.components.ui.loading.forceLoadingShimmerPreview
import app.n_zik.android.core.database.Database
import app.n_zik.android.enums.appearance.ColorPaletteMode
import app.n_zik.android.enums.appearance.ColorPaletteName
import app.n_zik.android.enums.preferences.Languages
import app.n_zik.android.enums.player.PlayerBackgroundColors
import app.n_zik.android.enums.lyrics.LyricsAlignment
import app.n_zik.android.enums.lyrics.LyricsBackground
import app.n_zik.android.enums.lyrics.LyricsColor
import app.n_zik.android.enums.lyrics.LyricsFontSize
import app.n_zik.android.enums.lyrics.LyricsHighlight
import app.n_zik.android.enums.lyrics.LyricsOutline
import app.n_zik.android.enums.lyrics.LyricsType
import app.n_zik.android.models.Lyrics
import app.n_zik.android.playback.services.streaming.isCanonicalLocalPlaybackKey
import app.n_zik.android.ui.saveable.TolerantBoolStateSaver
import app.n_zik.android.ui.saveable.TolerantStringStateSaver
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.thumbnailShape
import app.n_zik.android.utils.player.LocalPlaybackPositionClock
import app.n_zik.android.core.settings.autoHideLyricsButtonsKey
import app.n_zik.android.core.settings.colorPaletteModeKey
import app.n_zik.android.core.settings.colorPaletteNameKey
import app.n_zik.android.utils.configuration.contentTranslationLanguage
import app.n_zik.android.utils.configuration.contentTranslationTarget
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.core.settings.defaultLyricsCoverDimmingOpacity
import app.n_zik.android.core.settings.effectRotationKey
import app.n_zik.android.core.settings.jumpPreviousKey
import app.n_zik.android.core.settings.karaokeRespectAgentPositionKey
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
import app.n_zik.android.core.settings.otherLanguageAppLyricsKey
import app.n_zik.android.core.settings.playerBackgroundColorsKey
import app.n_zik.android.core.settings.playerEnableLyricsPopupMessageKey
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.utils.media.resolvePlayerTrackName
import app.n_zik.android.utils.media.resolveTrackArtistName
import app.n_zik.android.core.settings.romanizationEnabledKey
import app.n_zik.android.core.settings.showBackgroundLyricsKey
import app.n_zik.android.core.settings.showSecondLineKey
import app.n_zik.android.core.settings.showlyricsthumbnailKey


@UnstableApi
@Composable
fun LyricsScreen(
    mediaId: String,
    isDisplayed: Boolean,
    onDismiss: () -> Unit,
    size: Dp,
    mediaMetadataProvider: () -> MediaMetadata,
    durationProvider: () -> Long,
    ensureSongInserted: suspend () -> Unit,
    modifier: Modifier = Modifier,
    clickLyricsText: Boolean,
    trailingContent: (@Composable () -> Unit)? = null,
    isLandscape: Boolean,
    onCover: Boolean? = null,
    fadeHosted: Boolean = false,
) {
    OverlayFade(active = isDisplayed, hosted = fadeHosted) {
        val coroutineScope = rememberCoroutineScope()
        val forceShimmer = forceLoadingShimmerPreview()
        val menuState = LocalMenuState.current
        val ownedLyricsMenu = remember(menuState, mediaId) { mutableStateOf<MenuState.Entry?>(null) }
        DisposableEffect(menuState, mediaId) {
            onDispose {
                if (ownedLyricsMenu.value?.let(menuState::containsEntry) == true) menuState.hide()
            }
        }
        val currentView = LocalView.current
        val binder = LocalPlayerServiceBinder.current
        val preview = LocalThemePreview.current
        val playback = preview?.player ?: binder?.player
        val positionClock = LocalPlaybackPositionClock.current?.takeIf { it.player === playback }

        val savedLyricsOnCover by rememberPreference(showlyricsthumbnailKey, true)
        val showlyricsthumbnail = onCover ?: (LocalPlayerCoverOverlay.current || savedLyricsOnCover)
        val currentLyricsOnCover = rememberUpdatedState(showlyricsthumbnail)
        val coverDimmingEnabled by rememberPreference(lyricsCoverDimmingEnabledKey, true)
        val coverDimmingOpacity by rememberPreference(lyricsCoverDimmingOpacityKey, defaultLyricsCoverDimmingOpacity)
        val coverScrim = Color.Black.copy(alpha = coverDimmingAlpha(
            eligible = showlyricsthumbnail,
            enabled = coverDimmingEnabled,
            opacity = coverDimmingOpacity,
            fallback = defaultLyricsCoverDimmingOpacity,
        ))
        var lyricsType by rememberPreference(lyricsTypeKey, LyricsType.Auto)
        val providerPreferences = LyricsType.entries.associateWith { mode ->
            key(mode) { rememberPreference(LyricsProvider.preferenceKey(mode), "") }
        }
        val enabledProviders = LyricsProvider.decode(lyricsType, providerPreferences.getValue(lyricsType).value)
        var showProviderDialog by rememberSaveable(saver = TolerantBoolStateSaver("lyrics.showProviderDialog")) {
            mutableStateOf(false)
        }
        var invalidLrc by remember(mediaId, lyricsType) { mutableStateOf(false) }
        var lyricsColor by rememberPreference(lyricsColorKey, LyricsColor.White)
        var lyricsOutline by rememberPreference(lyricsOutlineKey, LyricsOutline.None)
        // Keep the enum listener so preference changes still synchronize its default.
        rememberPreference(playerBackgroundColorsKey, PlayerBackgroundColors.AnimatedGradient)
        var lyricsFontSize by rememberPreference(lyricsFontSizeKey, LyricsFontSize.DEFAULT)
        var showClipRectsDebug by rememberPreference(karaokeClipRectsDebugKey, false)

        val thumbnailSize = Dimensions.thumbnails.player.song
        val colorPaletteMode by rememberPreference(colorPaletteModeKey, ColorPaletteMode.Dark)

        var checkLyrics by remember { mutableStateOf(false) }
        var isFetching by remember(mediaId, checkLyrics, lyricsType) { mutableStateOf(true) }
        var lyrics by remember(mediaId) { mutableStateOf<Lyrics?>(null) }

        val actualLyricsType = remember(lyrics, mediaId) {
            lyrics?.takeIf { it.songId == mediaId }?.type
                ?.let { runCatching { LyricsType.valueOf(it) }.getOrNull() }
        }
        val requestedLyricsType = if (lyricsType == LyricsType.Auto) LyricsType.Karaoke else lyricsType

        val mediaMetadata = mediaMetadataProvider()
        val storedSong by remember(mediaId, preview) {
            if (preview == null) Database.songTable.findById(mediaId.substringAfterLast('/')) else emptyFlow()
        }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
        val unknownTitle = stringResource(R.string.metadata_unknown_title)
        val unknownArtist = stringResource(R.string.metadata_unknown_artist)
        val local = mediaId.substringAfterLast('/').isCanonicalLocalPlaybackKey()
        val resolvedTitle = resolvePlayerTrackName(
            mediaMetadata.title?.toString(), storedSong?.title, unknownTitle, isLocal = local,
        )
        val resolvedArtist = resolveTrackArtistName(
            mediaMetadata.artist?.toString(), storedSong?.artistsText, emptyList(), unknownArtist, isLocal = local,
        )
        val editLyricsDialog = EditLyricsDialog(
            mediaId = mediaId,
            lyricsType = actualLyricsType ?: requestedLyricsType,
            getLyrics = { lyrics },
            ensureSongInserted = ensureSongInserted,
            title = resolvedTitle,
            artist = resolvedArtist,
            activeMode = lyricsType,
        )


        val text = lyrics?.data

        var isError by remember(mediaId, lyricsType) { mutableStateOf(false) }
        var isErrorSync by remember(mediaId, lyricsType) { mutableStateOf(false) }

        val translateEnabledState = remember { mutableStateOf(false) }
        var translateEnabled by translateEnabledState

        var romanizationEnabled by rememberPreference(romanizationEnabledKey, true)
        var showIntervalIndicator by rememberPreference(lyricsIntervalIndicatorKey, true)
        var showSecondLine by rememberPreference(showSecondLineKey, false)
        var otherLanguageApp by rememberPreference(otherLanguageAppLyricsKey, Languages.System)
        var lyricsBackground by rememberPreference(lyricsBackgroundKey, LyricsBackground.Black)
        val appLocale = Locale.getDefault()
        val languageDestination = remember(otherLanguageApp, appLocale) {
            val selection = if (otherLanguageApp == Languages.System) contentTranslationLanguage(appLocale) else otherLanguageApp
            selection.contentTranslationTarget
        }

        var copyToClipboard by remember { mutableStateOf(false) }
        LyricsCopyEffect(copyToClipboard, text) { copyToClipboard = false }

        var fontSize by rememberPreference(lyricsFontSizeKey, LyricsFontSize.DEFAULT)
        val showBackgroundLyrics by rememberPreference(showBackgroundLyricsKey, false)
        val playerEnableLyricsPopupMessage by rememberPreference(playerEnableLyricsPopupMessageKey, true)

        var checkedLyricsLrc by remember { mutableStateOf(false) }
        var checkedLyricsKugou by remember { mutableStateOf(false) }
        var checkedLyricsInnertube by remember { mutableStateOf(false) }


        var lyricsHighlight by rememberPreference(lyricsHighlightKey, LyricsHighlight.None)
        var lyricsAlignment by rememberPreference(lyricsAlignmentKey, LyricsAlignment.Center)
        var karaokeRespectAgentPosition by rememberPreference(karaokeRespectAgentPositionKey, true)
        var lyricsSizeAnimate by rememberPreference(lyricsSizeAnimateKey, false)
        // Issue #881 (gh-881): tolerant savers (spec M5) - these slots live in the Player
        // screen's sub-composition, the subtree most exposed to positional saveable shifts.
        var editedArtistName by rememberSaveable(saver = TolerantStringStateSaver("lyrics.editedArtistName")) { mutableStateOf<String?>(null) }
        var editedTitle by rememberSaveable(saver = TolerantStringStateSaver("lyrics.editedTitle")) { mutableStateOf<String?>(null) }
        var artistName = editedArtistName ?: resolvedArtist.orEmpty()
        var title = editedTitle ?: resolvedTitle.orEmpty()
        var lyricsSize by rememberPreference(lyricsSizeKey, 20f)
        var lyricsSizeL by rememberPreference(lyricsSizeLKey, 20f)
        var customSize = if (isLandscape) lyricsSizeL else lyricsSize
        // Issue #881 (gh-881): tolerant saver (spec M5).
        var showLyricsSizeDialog by rememberSaveable(saver = TolerantBoolStateSaver("lyrics.showLyricsSizeDialog")) { mutableStateOf(false) }
        var isAutoScrollEnabled by remember { mutableStateOf(true) }

        // Reset auto-scroll whenever the mode changes so lyrics re-center automatically
        LaunchedEffect(lyricsType) {
            isAutoScrollEnabled = true
        }
        val lyricsOffsetState = rememberPreference("lyricsOffset_$mediaId", 0L)
        val lightTheme = colorPaletteMode == ColorPaletteMode.Light || (colorPaletteMode == ColorPaletteMode.System && (!isSystemInDarkTheme()))
        val translator = remember { Translator() }
        val effectRotationEnabled by rememberPreference(effectRotationKey, false)
        var landscapeControls by rememberPreference(landscapeControlsKey, true)
        val jumpPrevious by rememberPreference(jumpPreviousKey, "3")
        // Issue #881 (gh-881): tolerant saver (spec M5).
        var isRotated by rememberSaveable(saver = TolerantBoolStateSaver("lyrics.isRotated")) { mutableStateOf(false) }
        val rotationAngle by animateFloatAsState(targetValue = if (isRotated) 360F else 0f, animationSpec = tween(durationMillis = 200), label = "")
        val colorPaletteName by rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic)
        val lyricsBlackInk = LocalNativeSurfaceMix.current?.lyricsBlackInk
            ?: if (colorPaletteName == ColorPaletteName.PureBlack) 1f else 0f

        val showOffsetDialog = ShowOffsetDialog(mediaId = mediaId)
        val glass = rememberGlassSettings()
        val menuHost = LocalGlassMenuHost.current
        val menuSharesActivityWindow = canHostGlassMenuSheet(glass, glassRenderer(glass), menuHost?.backdrop != null)
        // Lyrics owns the activity-result launchers. Its dialogs still need to sit above a native menu window.
        CompositionLocalProvider(
            LocalRequireNativeDialogWindow provides (menuState.isDisplayed && !menuSharesActivityWindow),
        ) {
            LyricsSizeDialogPresence(
                visible = showLyricsSizeDialog,
                onDismiss = { showLyricsSizeDialog = false },
                onSizeChanged = { lyricsSize = it },
                onLandscapeSizeChanged = { lyricsSizeL = it },
            )

            LyricsProviderPreferenceDialog(showProviderDialog, providerPreferences) { showProviderDialog = false }
            showOffsetDialog.Render()
            editLyricsDialog.Render()
        }

        LaunchedEffect(mediaId, resolvedTitle, resolvedArtist) {
            editedArtistName = null
            editedTitle = null
            lyrics = null
            checkedLyricsLrc = false
            checkedLyricsKugou = false
            checkedLyricsInnertube = false
        }

        var lyricsCustomColor by rememberPreference(lyricsCustomColorKey, android.graphics.Color.WHITE)
        val lyricsArtwork = rememberLyricsArtwork(
            lyricsColor, showBackgroundLyrics, showlyricsthumbnail, mediaMetadata, lightTheme,
        )

        LyricsFetcher(
            mediaId = mediaId,
            lyricsType = lyricsType,
            checkLyrics = checkLyrics,
            artistName = artistName,
            title = title,
            mediaMetadata = mediaMetadata,
            durationProvider = durationProvider,
            coroutineScope = coroutineScope,
            playerEnableLyricsPopupMessage = playerEnableLyricsPopupMessage,
            onLyricsUpdated = { lyrics = it },
            onErrorUpdated = { isError = it },
            onCheckedLrcUpdated = { checkedLyricsLrc = checkedLyricsLrc || it },
            onCheckedKugouUpdated = { checkedLyricsKugou = checkedLyricsKugou || it },
            onCheckedInnertubeUpdated = { checkedLyricsInnertube = checkedLyricsInnertube || it },
            onFetchingStateChanged = { isFetching = it },
            enabledProviders = enabledProviders,
            onProviderSelectionChanged = {
                isError = false
                isErrorSync = false
                checkedLyricsLrc = false
                checkedLyricsKugou = false
                checkedLyricsInnertube = false
            }
        )

        if (lyricsType != LyricsType.Unsynced) {
            DisposableEffect(Unit) {
                currentView.keepScreenOn = true
                onDispose {
                    currentView.keepScreenOn = false
                }
            }
        }

        val autoHide by rememberPreference(autoHideLyricsButtonsKey, true)
        val buttons = rememberOverlayButtons(autoHide, menuState.isDisplayed || !isAutoScrollEnabled)
        val tapBackground = { if (buttons.visible) onDismiss() else buttons.reveal() }
        val overlayCanvasViewport = Modifier.glassOverlayCanvasViewport(glass, showThumbnail = showlyricsthumbnail)
        var transportHeightPx by remember { mutableIntStateOf(0) }
        LyricsGlassScene(
            background = coverScrim,
            modifier = modifier
                .pointerInput(buttons) { detectTapGestures(onTap = { tapBackground() }) }
                .fillMaxSize()
                .then(overlayCanvasViewport)
                .clip(overlayViewportShape(showlyricsthumbnail, thumbnailShape())),
            transportHeight = with(LocalDensity.current) { transportHeightPx.toDp() },
            transportShade = if (!showlyricsthumbnail && isLandscape && landscapeControls)
                (if (lightTheme) Color.White else Color.Black).copy(alpha = .5f) else Color.Transparent,
            scene = {
                LyricsOverlayLoadState(
                    text = text,
                    allSyncedSourcesChecked = { checkedLyricsLrc && checkedLyricsKugou && checkedLyricsInnertube },
                    noSyncedSourcesChecked = { !checkedLyricsLrc && !checkedLyricsKugou && !checkedLyricsInnertube },
                    forceShimmer = forceShimmer,
                    isError = { isError },
                    invalidSyncedLyrics = { invalidLrc && lyricsType != LyricsType.Unsynced },
                    isFetching = { isFetching },
                    statusType = actualLyricsType ?: requestedLyricsType,
                    requiresParsing = actualLyricsType == LyricsType.Synced || actualLyricsType == LyricsType.Karaoke,
                    lyricsOnCover = showlyricsthumbnail,
                    fontSize = { lyricsFontSize },
                    customSize = customSize,
                    alignment = { lyricsAlignment },
                    onEmptyUnchecked = { checkLyrics = !checkLyrics },
                    onRetry = {
                        checkedLyricsLrc = false
                        checkedLyricsKugou = false
                        checkedLyricsInnertube = false
                        resetGlobalAttemptForType(lyricsType)
                        checkLyrics = !checkLyrics
                    },
                    onEdit = { editLyricsDialog.onShortClick() },
                ) { lyricsText, onParsed ->
                    LyricsRenderer(
                        text = lyricsText,
                        actualLyricsType = actualLyricsType,
                        artwork = lyricsArtwork,
                        playback = playback,
                        positionClock = positionClock,
                        lyricsOffsetState = lyricsOffsetState,
                        showlyricsthumbnail = showlyricsthumbnail,
                        isLandscape = isLandscape,
                        trailingContent = trailingContent,
                        showBackgroundLyrics = showBackgroundLyrics,
                        coverScrim = coverScrim,
                        lyricsBackground = lyricsBackground,
                        showSecondLine = showSecondLine,
                        translateEnabled = translateEnabled,
                        romanizationEnabled = romanizationEnabled,
                        languageDestination = languageDestination,
                        translator = translator,
                        lyricsOutline = lyricsOutline,
                        colorPaletteMode = colorPaletteMode,
                        lyricsFontSize = lyricsFontSize,
                        customSize = customSize,
                        lyricsSizeAnimate = lyricsSizeAnimate,
                        lyricsColor = lyricsColor,
                        lyricsCustomColor = lyricsCustomColor,
                        isAutoScrollEnabled = isAutoScrollEnabled,
                        onAutoScrollEnabledChange = { isAutoScrollEnabled = it },
                        lyricsHighlight = lyricsHighlight,
                        lyricsAlignment = lyricsAlignment,
                        clickLyricsText = clickLyricsText,
                        karaokeRespectAgentPosition = karaokeRespectAgentPosition,
                        thumbnailSize = thumbnailSize,
                        onDismiss = tapBackground,
                        onInvalidLrc = {
                            invalidLrc = it
                            onParsed()
                        },
                        showIntervalIndicator = showIntervalIndicator,
                        showClipRectsDebug = showClipRectsDebug,
                        forceShimmer = forceShimmer,
                    )
                }
            }, controls = {
            LyricsOverlayTransportControls(
                trailingContent = trailingContent,
                isLandscape = isLandscape,
                showlyricsthumbnail = showlyricsthumbnail,
                landscapeControls = { landscapeControls },
                onDismiss = onDismiss,
                playback = playback,
                jumpPrevious = { jumpPrevious },
                onRotate = { if (effectRotationEnabled) isRotated = !isRotated },
                rotationAngle = { rotationAngle },
                lyricsBlackInk = lyricsBlackInk,
                onPause = { binder?.gracefulPause() },
                onTransportHeightChanged = { transportHeightPx = it },
            )
            if (buttons.visible) LyricsOverlaySettings(
                menuState = menuState,
                ownedMenu = ownedLyricsMenu,
                showLyricsThumbnail = showlyricsthumbnail,
                isOnCover = { currentLyricsOnCover.value },
                autoScrollEnabled = isAutoScrollEnabled,
                onRecenter = { isAutoScrollEnabled = true },
                isLandscape = isLandscape,
                translateEnabled = translateEnabledState,
                getLyrics = { lyrics },
                mediaMetadataProvider = mediaMetadataProvider,
                onShowLyricsSizeDialog = { showLyricsSizeDialog = !showLyricsSizeDialog },
                onEditLyrics = { editLyricsDialog.onShortClick() },
                onCopyLyrics = { copyToClipboard = true },
                onRefetchLyrics = {
                    resetGlobalAttemptForType(lyricsType)
                    checkedLyricsLrc = false
                    checkedLyricsKugou = false
                    checkedLyricsInnertube = false
                    checkLyrics = !checkLyrics
                },
                onPickFromLrcLib = {
                    LyricsTrackSelector(
                        mediaId = mediaId,
                        lyricsType = lyricsType,
                        initialTitle = title,
                        initialArtistName = artistName,
                        onSearch = { searchTitle, searchArtist ->
                            editedTitle = searchTitle
                            editedArtistName = searchArtist
                        },
                        showProviderMessages = playerEnableLyricsPopupMessage,
                    )
                },
                onShowProviders = { showProviderDialog = true },
                onShowOffsetDialog = { showOffsetDialog.onShortClick() },
            )
        })
    }
}
