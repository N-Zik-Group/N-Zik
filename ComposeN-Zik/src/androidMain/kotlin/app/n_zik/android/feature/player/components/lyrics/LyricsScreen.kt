package app.n_zik.android.feature.player.components.lyrics

import java.util.Locale

import android.graphics.Color as AndroidColor
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.with
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import dev.rebelonion.translator.Translator
import kotlinx.coroutines.flow.emptyFlow

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.core.configuration.contentTranslationLanguage
import app.n_zik.android.core.configuration.contentTranslationTarget
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.resolvePlayerTrackName
import app.n_zik.android.core.media.resolveTrackArtistName
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.settings.autoHideLyricsButtonsKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.defaultLyricsCoverDimmingOpacity
import app.n_zik.android.data.settings.effectRotationKey
import app.n_zik.android.data.settings.jumpPreviousKey
import app.n_zik.android.data.settings.karaokeRespectAgentPositionKey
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
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.data.settings.otherLanguageAppLyricsKey
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.playerEnableLyricsPopupMessageKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.romanizationEnabledKey
import app.n_zik.android.data.settings.showBackgroundLyricsKey
import app.n_zik.android.data.settings.showSecondLineKey
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.design.dialog.common.frame.LocalRequireNativeDialogWindow
import app.n_zik.android.design.glass.dialog.canHostGlassMenuSheet
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.overlay.OverlayFade
import app.n_zik.android.design.glass.overlay.glassOverlayCanvasViewport
import app.n_zik.android.design.glass.overlay.overlayViewportShape
import app.n_zik.android.design.glass.policy.glassRenderer
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.state.saveable.TolerantBoolStateSaver
import app.n_zik.android.design.state.saveable.TolerantStringStateSaver
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.theme.LocalNativeSurfaceMix
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.feature.library.songs.dialog.lyrics.EditLyricsDialog
import app.n_zik.android.feature.lyrics.options.LyricsAlignment
import app.n_zik.android.feature.lyrics.options.LyricsBackground
import app.n_zik.android.feature.lyrics.options.LyricsColor
import app.n_zik.android.feature.lyrics.options.LyricsFontSize
import app.n_zik.android.feature.lyrics.options.LyricsHighlight
import app.n_zik.android.feature.lyrics.options.LyricsOutline
import app.n_zik.android.feature.lyrics.options.LyricsProvider
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.feature.player.components.actions.rememberOverlayButtons
import app.n_zik.android.feature.player.components.artwork.LocalPlayerCoverOverlay
import app.n_zik.android.feature.player.components.artwork.coverDimmingAlpha
import app.n_zik.android.feature.player.components.lyrics.fetching.LyricsFetcher
import app.n_zik.android.feature.player.components.lyrics.fetching.resetGlobalAttemptForType
import app.n_zik.android.feature.player.components.lyrics.karaoke.karaokeClipRectsDebugKey
import app.n_zik.android.feature.player.components.lyrics.overlay.LyricsCopyEffect
import app.n_zik.android.feature.player.components.lyrics.overlay.LyricsGlassScene
import app.n_zik.android.feature.player.components.lyrics.overlay.LyricsOverlayLoadState
import app.n_zik.android.feature.player.components.lyrics.overlay.LyricsOverlaySettings
import app.n_zik.android.feature.player.components.lyrics.overlay.LyricsOverlayTransportControls
import app.n_zik.android.feature.player.components.lyrics.overlay.LyricsSizeDialogPresence
import app.n_zik.android.feature.player.components.lyrics.provider.LyricsProviderPreferenceDialog
import app.n_zik.android.feature.player.components.lyrics.provider.LyricsTrackSelector
import app.n_zik.android.feature.player.components.lyrics.rendering.LyricsRenderer
import app.n_zik.android.feature.player.components.lyrics.rendering.rememberLyricsArtwork
import app.n_zik.android.feature.player.dialog.ShowOffsetDialog
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.models.Lyrics
import app.n_zik.android.playback.controls.LocalPlaybackPositionClock
import app.n_zik.android.playback.services.streaming.isCanonicalLocalPlaybackKey

@UnstableApi
@Composable
fun LyricsScreen(
    mediaId: String,
    isDisplayed: Boolean,
    onDismiss: () -> Unit,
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
        val ownedLyricsMenu = rememberOwnedLyricsMenu(menuState, mediaId)
        val currentView = LocalView.current
        val binder = LocalPlayerServiceBinder.current
        val preview = LocalThemePreview.current
        val playback = preview?.player ?: binder?.player
        val positionClock = LocalPlaybackPositionClock.current?.takeIf { it.player === playback }

        val showlyricsthumbnail = lyricsOnCover(onCover)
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

        val actualLyricsType = remember(lyrics, mediaId) { lyrics?.resolvedType(mediaId) }
        val displayType = displayLyricsType(lyricsType, actualLyricsType)

        val mediaMetadata = mediaMetadataProvider()
        val (resolvedTitle, resolvedArtist) = rememberTrackLabels(mediaId, mediaMetadata)
        val editLyricsDialog = EditLyricsDialog(
            mediaId = mediaId,
            lyricsType = displayType,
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

        val checks = remember { LyricsSourceChecks() }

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
        val lightTheme = colorPaletteMode.isLyricsLightTheme()
        val translator = remember { Translator() }
        val effectRotationEnabled by rememberPreference(effectRotationKey, false)
        var landscapeControls by rememberPreference(landscapeControlsKey, true)
        val jumpPrevious by rememberPreference(jumpPreviousKey, "3")
        // Issue #881 (gh-881): tolerant saver (spec M5).
        var isRotated by rememberSaveable(saver = TolerantBoolStateSaver("lyrics.isRotated")) { mutableStateOf(false) }
        val rotationAngle by animateFloatAsState(targetValue = if (isRotated) 360F else 0f, animationSpec = tween(durationMillis = 200), label = "")
        val lyricsBlackInk = lyricsBlackInk()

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
            checks.reset()
        }

        var lyricsCustomColor by rememberPreference(lyricsCustomColorKey, AndroidColor.WHITE)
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
            onCheckedLrcUpdated = checks::markLrc,
            onCheckedKugouUpdated = checks::markKugou,
            onCheckedInnertubeUpdated = checks::markInnertube,
            onFetchingStateChanged = { isFetching = it },
            enabledProviders = enabledProviders,
            onProviderSelectionChanged = {
                isError = false
                isErrorSync = false
                checks.reset()
            }
        )

        KeepLyricsScreenOn(lyricsType, currentView)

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
            transportShade = lyricsTransportShade(showlyricsthumbnail, isLandscape, lightTheme) { landscapeControls },
            scene = {
                LyricsOverlayLoadState(
                    text = text,
                    allSyncedSourcesChecked = checks::allChecked,
                    noSyncedSourcesChecked = checks::noneChecked,
                    forceShimmer = forceShimmer,
                    isError = { isError },
                    invalidSyncedLyrics = { invalidLrc && lyricsType != LyricsType.Unsynced },
                    isFetching = { isFetching },
                    statusType = displayType,
                    requiresParsing = needsTimedParsing(actualLyricsType),
                    lyricsOnCover = showlyricsthumbnail,
                    fontSize = { lyricsFontSize },
                    customSize = customSize,
                    alignment = { lyricsAlignment },
                    onEmptyUnchecked = { checkLyrics = !checkLyrics },
                    onRetry = {
                        checks.reset()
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
                    checks.reset()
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

@Stable
private class LyricsSourceChecks {
    private var lrc by mutableStateOf(false)
    private var kugou by mutableStateOf(false)
    private var innertube by mutableStateOf(false)

    fun markLrc(checked: Boolean) { lrc = lrc || checked }
    fun markKugou(checked: Boolean) { kugou = kugou || checked }
    fun markInnertube(checked: Boolean) { innertube = innertube || checked }
    fun allChecked() = lrc && kugou && innertube
    fun noneChecked() = !lrc && !kugou && !innertube

    fun reset() {
        lrc = false
        kugou = false
        innertube = false
    }
}

@Composable
private fun rememberOwnedLyricsMenu(menuState: MenuState, mediaId: String): MutableState<MenuState.Entry?> {
    val ownedLyricsMenu = remember(menuState, mediaId) { mutableStateOf<MenuState.Entry?>(null) }
    DisposableEffect(menuState, mediaId) {
        onDispose {
            if (ownedLyricsMenu.value?.let(menuState::containsEntry) == true) menuState.hide()
        }
    }
    return ownedLyricsMenu
}

@Composable
private fun lyricsOnCover(onCover: Boolean?): Boolean {
    val savedLyricsOnCover by rememberPreference(showlyricsthumbnailKey, true)
    return onCover ?: (LocalPlayerCoverOverlay.current || savedLyricsOnCover)
}

private fun Lyrics.resolvedType(mediaId: String): LyricsType? =
    takeIf { it.songId == mediaId }?.type?.let { runCatching { LyricsType.valueOf(it) }.getOrNull() }

@UnstableApi
@Composable
private fun rememberTrackLabels(mediaId: String, mediaMetadata: MediaMetadata): Pair<String?, String?> {
    val preview = LocalThemePreview.current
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
    return resolvedTitle to resolvedArtist
}

@Composable
private fun ColorPaletteMode.isLyricsLightTheme(): Boolean =
    this == ColorPaletteMode.Light || (this == ColorPaletteMode.System && !isSystemInDarkTheme())

@Composable
private fun lyricsBlackInk(): Float {
    val colorPaletteName by rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic)
    return LocalNativeSurfaceMix.current?.lyricsBlackInk
        ?: if (colorPaletteName == ColorPaletteName.PureBlack) 1f else 0f
}

@Composable
private fun KeepLyricsScreenOn(lyricsType: LyricsType, currentView: View) {
    if (lyricsType != LyricsType.Unsynced) {
        DisposableEffect(Unit) {
            currentView.keepScreenOn = true
            onDispose {
                currentView.keepScreenOn = false
            }
        }
    }
}

private fun lyricsTransportShade(
    onCover: Boolean,
    isLandscape: Boolean,
    lightTheme: Boolean,
    landscapeControls: () -> Boolean,
): Color = if (!onCover && isLandscape && landscapeControls())
    (if (lightTheme) Color.White else Color.Black).copy(alpha = .5f) else Color.Transparent

private fun displayLyricsType(lyricsType: LyricsType, actualLyricsType: LyricsType?): LyricsType {
    val requestedLyricsType = if (lyricsType == LyricsType.Auto) LyricsType.Karaoke else lyricsType
    return actualLyricsType ?: requestedLyricsType
}

private fun needsTimedParsing(type: LyricsType?): Boolean {
    return type == LyricsType.Synced || type == LyricsType.Karaoke
}
