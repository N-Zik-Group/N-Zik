package app.n_zik.android.components.player.lyrics

import app.n_zik.android.components.settings.appearance.preview.LocalThemePreview
import app.n_zik.android.components.player.LocalPlayerCoverOverlay
import app.n_zik.android.components.player.coverDimmingAlpha
import app.n_zik.android.components.player.PlayerTransportControlMotion
import app.n_zik.android.components.player.playerTransportFeedback
import app.n_zik.android.components.player.playerTransportIndication
import app.n_zik.android.components.player.playerTransportFilledBackground

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.with
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import app.n_zik.android.components.ui.nativeControlIndication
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import app.n_zik.android.components.theme.LocalNativeSurfaceMix
import app.n_zik.android.components.theme.paletteDarkness
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.cleanPrefix
import app.n_zik.android.enums.ColorPaletteMode
import app.n_zik.android.enums.ColorPaletteName
import app.n_zik.android.enums.Languages
import app.n_zik.android.enums.PlayerBackgroundColors
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.dialog.common.LocalRequireNativeDialogWindow
import app.n_zik.android.enums.lyrics.LyricsType
import app.n_zik.android.enums.lyrics.LyricsBackground
import app.n_zik.android.enums.lyrics.LyricsColor
import app.n_zik.android.enums.lyrics.LyricsOutline
import app.n_zik.android.enums.lyrics.LyricsFontSize
import app.n_zik.android.enums.lyrics.LyricsHighlight
import app.n_zik.android.enums.lyrics.LyricsAlignment
import app.n_zik.android.models.Lyrics
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.components.glass.GlassOverlayIconButton as IconButton
import app.n_zik.android.components.glass.LocalGlassMenuHost
import app.n_zik.android.components.glass.canHostGlassMenuSheet
import app.n_zik.android.components.glass.glassOverlayCanvasViewport
import app.n_zik.android.components.glass.glassRenderer
import app.n_zik.android.components.glass.rememberGlassSettings
import app.n_zik.android.components.glass.GlassOverlayControls
import app.n_zik.android.components.glass.OverlayFade
import app.n_zik.android.utils.lyricsTypeKey
import app.n_zik.android.components.dialog.common.LyricsSizeDialog
import app.n_zik.android.ui.components.forceLoadingShimmerPreview
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.PureBlackColorPalette
import app.n_zik.android.utils.align
import app.n_zik.android.utils.center
import app.n_zik.android.utils.color
import app.n_zik.android.utils.colorPaletteModeKey
import app.n_zik.android.utils.colorPaletteNameKey
import app.n_zik.android.utils.effectRotationKey
import app.n_zik.android.utils.expandedplayerKey
import app.n_zik.android.utils.jumpPreviousKey
import app.n_zik.android.playback.utils.parsePreviousTrackThreshold
import app.n_zik.android.playback.utils.shouldRestartTrackOnPrevious
import app.n_zik.android.utils.karaokeRespectAgentPositionKey
import app.n_zik.android.utils.landscapeControlsKey
import app.n_zik.android.utils.lyricsAlignmentKey
import app.n_zik.android.utils.lyricsBackgroundKey
import app.n_zik.android.utils.lyricsColorKey
import app.n_zik.android.utils.lyricsCustomColorKey
import app.n_zik.android.utils.lyricsFontSizeKey
import app.n_zik.android.utils.lyricsHighlightKey
import app.n_zik.android.utils.lyricsIntervalIndicatorKey
import app.n_zik.android.utils.lyricsOutlineKey
import app.n_zik.android.utils.lyricsSizeAnimateKey
import app.n_zik.android.utils.lyricsSizeKey
import app.n_zik.android.utils.lyricsSizeLKey
import app.n_zik.android.utils.medium
import app.n_zik.android.utils.otherLanguageAppLyricsKey
import app.n_zik.android.utils.playNext
import app.n_zik.android.utils.playPrevious
import app.n_zik.android.utils.playerBackgroundColorsKey
import app.n_zik.android.utils.playerEnableLyricsPopupMessageKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.romanizationEnabledKey
import app.n_zik.android.utils.showBackgroundLyricsKey
import app.n_zik.android.utils.showSecondLineKey
import app.n_zik.android.utils.showlyricsthumbnailKey
import app.n_zik.android.utils.defaultLyricsCoverDimmingOpacity
import app.n_zik.android.utils.lyricsCoverDimmingEnabledKey
import app.n_zik.android.utils.lyricsCoverDimmingOpacityKey
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.dialog.song.EditLyricsDialog
import app.n_zik.android.core.database.Database
import app.n_zik.android.components.glass.overlayViewportShape
import app.n_zik.android.thumbnailShape
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.typography
import app.n_zik.android.ui.saveable.TolerantBoolStateSaver
import app.n_zik.android.ui.saveable.TolerantStringStateSaver
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.LocalPlaybackPositionClock
import app.n_zik.android.utils.playbackPositionClock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.emptyFlow
import app.n_zik.android.playback.services.isCanonicalLocalPlaybackKey
import app.n_zik.android.utils.resolvePlayerTrackName
import app.n_zik.android.utils.resolveTrackArtistName
import app.n_zik.android.components.menu.lyrics.LyricsSettingsMenu
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.components.dialog.player.ShowOffsetDialog
import app.n_zik.android.components.player.rememberArtworkDisplayColors
import app.n_zik.android.components.player.LocalPlayerArtworkPaint
import app.n_zik.android.components.player.rememberPlayerColorFade
import app.n_zik.android.components.theme.LocalPaletteFadeTarget
import app.n_zik.android.components.theme.LocalAmbientArtworkPaint
import app.n_zik.android.components.glass.TextContrast
import app.n_zik.android.components.glass.glassPaneForeground
import dev.rebelonion.translator.Translator
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.text.BasicText
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import dev.rebelonion.translator.Language
import app.n_zik.android.utils.contentTranslationLanguage
import app.n_zik.android.utils.contentTranslationTarget
import java.util.Locale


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
        val context = LocalContext.current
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
        val playerBackgroundColors by rememberPreference(playerBackgroundColorsKey, PlayerBackgroundColors.AnimatedGradient)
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
        var expandedplayer by rememberPreference(expandedplayerKey, false)

        var checkedLyricsLrc by remember { mutableStateOf(false) }
        var checkedLyricsKugou by remember { mutableStateOf(false) }
        var checkedLyricsInnertube by remember { mutableStateOf(false) }


        var lyricsHighlight by rememberPreference(lyricsHighlightKey, LyricsHighlight.None)
        var lyricsAlignment by rememberPreference(lyricsAlignmentKey, LyricsAlignment.Center)
        var karaokeRespectAgentPosition by rememberPreference(karaokeRespectAgentPositionKey, true)
        var lyricsSizeAnimate by rememberPreference(lyricsSizeAnimateKey, false)
        // Issue #881 (gh-881): tolerant savers (spec M5) — these slots live in the Player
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
            DialogPresence(visible = showLyricsSizeDialog) {
                LyricsSizeDialog(
                    onDismiss = { showLyricsSizeDialog = false },
                    sizeValue = { lyricsSize = it },
                    sizeValueL = { lyricsSizeL = it },
                )
            }

            DialogPresence(visible = showProviderDialog) {
                LyricsProviderDialog(
                    initialSelection = providerPreferences.mapValues { (mode, preference) ->
                        LyricsProvider.decode(mode, preference.value)
                    },
                    onDismiss = { showProviderDialog = false },
                    onApply = { selection ->
                        selection.forEach { (mode, providers) ->
                            val preference = providerPreferences.getValue(mode)
                            if (providers != LyricsProvider.decode(mode, preference.value)) {
                                preference.value = LyricsProvider.encode(providers)
                            }
                        }
                        showProviderDialog = false
                    },
                )
            }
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
        val defaultCoverForeground = Color(android.graphics.Color.DKGRAY)
        val scopedArtworkPaint = LocalPlayerArtworkPaint.current
        val ambientArtwork = LocalAmbientArtworkPaint.current
        val useCoverBackground = lyricsColor == LyricsColor.Cover && showBackgroundLyrics && showlyricsthumbnail
        val useStandaloneCoverColors = lyricsColor == LyricsColor.Cover && scopedArtworkPaint == null && ambientArtwork == null
        val coverDisplay = if (useStandaloneCoverColors) rememberArtworkDisplayColors(
            mediaMetadata.artworkUri?.toString(), !lightTheme, awaitArtworkMetadata = true,
        ) else null
        val coverBackgroundState = if (useStandaloneCoverColors && useCoverBackground) {
            val themeAccent = LocalPaletteFadeTarget.current?.colorPalette?.accent ?: colorPalette().accent
            val target = coverDisplay?.takeIf { it.forceDark }?.background ?: themeAccent
            rememberPlayerColorFade(target, active = true, interpolate = ::lerp)
        } else null
        val coverForegroundState = if (useStandaloneCoverColors) {
            val target = coverDisplay?.takeIf { it.colors != null || it.forceDark }?.foreground ?: defaultCoverForeground
            rememberPlayerColorFade(target, active = true, interpolate = ::lerp)
        } else null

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

        val overlayCanvasViewport = Modifier.glassOverlayCanvasViewport(glass, showThumbnail = showlyricsthumbnail)
        var transportHeightPx by remember { mutableIntStateOf(0) }
        LyricsGlassScene(
            background = coverScrim,
            modifier = modifier
                .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) }
                .fillMaxSize()
                .then(overlayCanvasViewport)
                .clip(overlayViewportShape(showlyricsthumbnail, thumbnailShape())),
            transportHeight = with(LocalDensity.current) { transportHeightPx.toDp() },
            transportShade = if (!showlyricsthumbnail && isLandscape && landscapeControls)
                (if (lightTheme) Color.White else Color.Black).copy(alpha = .5f) else Color.Transparent,
            scene = {
            val allSyncedSourcesChecked = checkedLyricsLrc && checkedLyricsKugou && checkedLyricsInnertube
            val noLyricsFound = text == null && allSyncedSourcesChecked

            Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                AnimatedVisibility(
                    visible = ((!forceShimmer && isError && text == null) || (invalidLrc && lyricsType != LyricsType.Unsynced)) && !noLyricsFound && !isFetching,
                    enter = slideInVertically { -it },
                    exit = slideOutVertically { -it },
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    BasicText(
                        text = stringResource(R.string.lyrics_fetch_error_message),
                        style = typography().xs.center.medium.color(PureBlackColorPalette.text),
                        modifier = Modifier
                            .background(if (!showlyricsthumbnail) Color.Transparent else Color.Black.copy(0.4f))
                            .padding(all = 8.dp)
                            .fillMaxWidth()
                    )
                }

                if (text?.isEmpty() == true && !checkedLyricsLrc && !checkedLyricsKugou && !checkedLyricsInnertube) {
                    checkLyrics = !checkLyrics
                }

                if (text?.isNotEmpty() == true) {
                    val hasWordTimings = remember(text) {
                        text.lineSequence().any { it.trim().startsWith("<") && it.contains(":") && it.contains(">") }
                    }
                    val paint = if (lyricsColor == LyricsColor.Cover) scopedArtworkPaint?.value else null
                    val ambientPaint = if (lyricsColor == LyricsColor.Cover && scopedArtworkPaint == null)
                        ambientArtwork?.value else null
                    val coverBackground = when {
                        !useCoverBackground -> null
                        scopedArtworkPaint != null ->
                            paint?.lyricsSurface?.takeIf { it.isSpecified } ?: colorPalette().accent
                        else -> ambientPaint?.lyricsSurface ?: coverBackgroundState?.value
                    }
                    val coverForeground = paint?.lyricsForeground ?: ambientPaint?.lyricsForeground ?:
                        coverForegroundState?.value ?: defaultCoverForeground
                    val dominantColor = if (coverBackground != null && actualLyricsType != LyricsType.Unsynced)
                        glassPaneForeground(coverForeground, coverBackground, TextContrast, paletteDarkness()).toArgb()
                    else coverForeground.toArgb()
                    when {
                        actualLyricsType == LyricsType.Karaoke && hasWordTimings -> {
                            val karaokeClock = playback?.playbackPositionClock()
                            KaraokeLyricsView(
                                text = text,
                                currentPositionProvider = { (karaokeClock?.estimatedPositionMs() ?: 0L) + lyricsOffsetState.value },
                                onSeekTo = { playback?.seekTo(it) },
                                showlyricsthumbnail = showlyricsthumbnail,
                                isLandscape = isLandscape,
                                trailingContent = trailingContent,
                                showBackgroundLyrics = showBackgroundLyrics,
                                forcedCoverBackground = coverBackground,
                                lyricsBackground = lyricsBackground,
                                showSecondLine = showSecondLine,
                                translateEnabled = translateEnabled && languageDestination != null,
                                romanizationEnabled = romanizationEnabled,
                                languageDestination = languageDestination ?: Language.ENGLISH,
                                translator = translator,
                                lyricsOutline = lyricsOutline,
                                colorPaletteMode = colorPaletteMode,
                                fontSize = lyricsFontSize,
                                customSize = customSize,
                                lyricsSizeAnimate = lyricsSizeAnimate,
                                lyricsColor = lyricsColor,
                                lyricsCustomColor = lyricsCustomColor,
                                isAutoScrollEnabled = isAutoScrollEnabled,
                                onAutoScrollEnabledChange = { isAutoScrollEnabled = it },
                                dominantColor = dominantColor,
                                lyricsHighlight = lyricsHighlight,
                                lyricsAlignment = lyricsAlignment,
                                clickLyricsText = clickLyricsText,
                                karaokeRespectAgentPosition = karaokeRespectAgentPosition,
                                thumbnailSize = thumbnailSize,
                                // The host retains the whole scene until its exit fade completes.
                                isDisplayed = true,
                                onDismiss = onDismiss,
                                onInvalidLrc = { invalidLrc = it },
                                showIntervalIndicator = showIntervalIndicator,
                                showClipRectsDebug = showClipRectsDebug,
                                showShimmer = forceShimmer,
                            )
                        }

                        actualLyricsType == LyricsType.Synced || (actualLyricsType == LyricsType.Karaoke && !hasWordTimings) -> {
                            SyncedLyricsView(
                                text = text,
                                currentPositionProvider = { (positionClock?.estimatedPositionMs() ?: playback?.currentPosition ?: 0L) + lyricsOffsetState.value },
                                onSeekTo = { playback?.seekTo(it) },
                                showlyricsthumbnail = showlyricsthumbnail,
                                isLandscape = isLandscape,
                                trailingContent = trailingContent,
                                showBackgroundLyrics = showBackgroundLyrics,
                                forcedCoverBackground = coverBackground,
                                lyricsBackground = lyricsBackground,
                                showSecondLine = showSecondLine,
                                translateEnabled = translateEnabled && languageDestination != null,
                                romanizationEnabled = romanizationEnabled,
                                languageDestination = languageDestination ?: Language.ENGLISH,
                                translator = translator,
                                lyricsOutline = lyricsOutline,
                                colorPaletteMode = colorPaletteMode,
                                fontSize = lyricsFontSize,
                                customSize = customSize,
                                lyricsAlignment = lyricsAlignment,
                                lyricsSizeAnimate = lyricsSizeAnimate,
                                lyricsColor = lyricsColor,
                                lyricsCustomColor = lyricsCustomColor,
                                isAutoScrollEnabled = isAutoScrollEnabled,
                                onAutoScrollEnabledChange = { isAutoScrollEnabled = it },
                                dominantColor = dominantColor,
                                lyricsHighlight = lyricsHighlight,
                                clickLyricsText = clickLyricsText,
                                thumbnailSize = thumbnailSize,
                                isDisplayed = true,
                                onDismiss = onDismiss,
                                onInvalidLrc = { invalidLrc = it },
                                showIntervalIndicator = showIntervalIndicator,
                                karaokeRespectAgentPosition = karaokeRespectAgentPosition,
                                showShimmer = forceShimmer,
                            )
                        }
                        actualLyricsType == LyricsType.Unsynced -> {
                            UnsyncedLyricsView(
                                text = text,
                                coverScrim = coverScrim,
                                showlyricsthumbnail = showlyricsthumbnail,
                                isDisplayed = true,
                                showSecondLine = showSecondLine,
                                translateEnabled = translateEnabled && languageDestination != null,
                                romanizationEnabled = romanizationEnabled,
                                languageDestination = languageDestination ?: Language.ENGLISH,
                                translator = translator,
                                lyricsBackground = lyricsBackground,
                                lyricsOutline = lyricsOutline,
                                colorPaletteMode = colorPaletteMode,
                                fontSize = lyricsFontSize,
                                customSize = customSize,
                                lyricsAlignment = lyricsAlignment,
                                lyricsColor = lyricsColor,
                                lyricsCustomColor = lyricsCustomColor,
                                dominantColor = dominantColor,
                                lyricsHighlight = lyricsHighlight,
                                thumbnailSize = thumbnailSize,
                                clickLyricsText = clickLyricsText,
                                onDismiss = onDismiss,
                                showShimmer = forceShimmer,
                            )
                        }
                    }
                }

                if (!forceShimmer && noLyricsFound && !isFetching) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 32.dp)
                    ) {
                        BasicText(
                            text = stringResource(R.string.lyrics_not_available),
                            style = typography().s.center.medium.color(PureBlackColorPalette.text),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                icon = R.drawable.refresh,
                                color = colorPalette().accent,
                                enabled = true,
                                onClick = {
                                    checkedLyricsLrc = false
                                    checkedLyricsKugou = false
                                    checkedLyricsInnertube = false
                                    resetGlobalAttemptForType(lyricsType)
                                    checkLyrics = !checkLyrics
                                },
                                modifier = Modifier
                                    .padding(all = 8.dp)
                                    .size(24.dp)
                            )
                            IconButton(
                                icon = R.drawable.pencil,
                                color = colorPalette().accent,
                                enabled = true,
                                onClick = { editLyricsDialog.onShortClick() },
                                modifier = Modifier
                                    .padding(all = 8.dp)
                                    .size(24.dp)
                            )
                        }
                    }
                }

                if (text.isNullOrEmpty() && (forceShimmer || isFetching || text == null && !isError && !noLyricsFound)) {
                    LyricsLoadingShimmer(actualLyricsType ?: requestedLyricsType, lyricsFontSize, customSize, lyricsAlignment)
                }

            }

            }, controls = {
            if (trailingContent != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = if (thumbnailShape() == CircleShape) 80.dp else 0.dp)
                        .fillMaxWidth(0.4f)
                ) {
                    trailingContent()
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = if (thumbnailShape() == CircleShape) 16.dp else 0.dp)
                    .fillMaxWidth(if (thumbnailShape() == CircleShape) 0.5f else if (trailingContent == null) 0.30f else 0.22f)
            ) {
                if (isLandscape && !showlyricsthumbnail)
                    IconButton(
                        icon = R.drawable.chevron_back,
                        color = colorPalette().accent,
                        enabled = true,
                        onClick = onDismiss,
                        modifier = Modifier
                            .padding(all = 8.dp)
                            .align(Alignment.BottomStart)
                            .size(30.dp)
                    )


            }
            if (!showlyricsthumbnail && isLandscape && landscapeControls) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { transportHeightPx = it.height }
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp)
                ){
                    val previousInteraction = remember { MutableInteractionSource() }
                    val playInteraction = remember { MutableInteractionSource() }
                    val nextInteraction = remember { MutableInteractionSource() }
                    Image(
                        painter = painterResource(R.drawable.play_skip_back),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(colorPalette().text),
                        modifier = Modifier
                            .playerTransportFeedback(previousInteraction)
                            .clip(uiRoundnessShape()).clickable(
                                indication = playerTransportIndication(nativeControlIndication()),
                                interactionSource = previousInteraction,
                                onClick = {
                                    playback?.let {
                                        val threshold = parsePreviousTrackThreshold(jumpPrevious) ?: 0
                                        if (shouldRestartTrackOnPrevious(it.hasPreviousMediaItem(), it.currentPosition, threshold)) {
                                            it.seekTo(0)
                                        } else {
                                            it.playPrevious()
                                        }
                                    }
                                    if (effectRotationEnabled) isRotated = !isRotated
                                }
                            )
                            .rotate(rotationAngle)
                            .padding(horizontal = 15.dp)
                            .size(30.dp)

                    )
                    PlayerTransportControlMotion(playInteraction) {
                        Box(modifier = Modifier
                            .align(Alignment.Center)
                            .size(45.dp)
                            .playerTransportFilledBackground(colorPalette().accent)
                        ){}
                        Image(
                            painter = painterResource(if (playback?.isPlaying == true) R.drawable.pause else R.drawable.play),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(lerp(colorPalette().text, Color.Black, lyricsBlackInk)),
                            modifier = Modifier
                                .playerTransportFeedback(playInteraction)
                                .clip(uiRoundnessShape()).clickable(
                                    indication = playerTransportIndication(nativeControlIndication()),
                                    interactionSource = playInteraction,
                                    onClick = {
                                        if (playback?.isPlaying == true) {
                                            binder?.gracefulPause()
                                        } else {
                                            playback?.play()
                                        }
                                    },
                                )
                                .align(Alignment.Center)
                                .rotate(rotationAngle)
                                .padding(horizontal = 15.dp)
                                .size(36.dp)

                        )
                    }
                    Image(
                        painter = painterResource(R.drawable.play_skip_forward),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(colorPalette().text),
                        modifier = Modifier
                            .playerTransportFeedback(nextInteraction)
                            .clip(uiRoundnessShape()).clickable(
                                indication = playerTransportIndication(nativeControlIndication()),
                                interactionSource = nextInteraction,
                                onClick = {
                                    playback?.playNext()
                                    if (effectRotationEnabled) isRotated = !isRotated
                                }
                            )
                            .rotate(rotationAngle)
                            .padding(horizontal = 15.dp)
                            .size(30.dp)

                    )
                }

            }
            Box(Modifier.fillMaxWidth().align(Alignment.BottomEnd)) {
                GlassOverlayControls(
                    showThumbnail = showlyricsthumbnail,
                    circularThumbnail = thumbnailShape() == CircleShape,
                ) {
                    AnimatedVisibility(
                        visible = !isAutoScrollEnabled,
                        enter = fadeIn() + scaleIn(),
                        exit = fadeOut() + scaleOut()
                    ) {
                        IconButton(
                            icon = R.drawable.locate,
                            color = DefaultDarkColorPalette.text,
                            contentDescription = stringResource(R.string.accessibility_recenter),
                            modifier = Modifier.padding(all = 4.dp),
                            iconSize = 24.dp,
                            contentPadding = 6.dp,
                            onClick = { isAutoScrollEnabled = true },
                        )
                    }

                    IconButton(
                        icon = R.drawable.settings,
                        color = DefaultDarkColorPalette.text,
                        contentDescription = stringResource(R.string.settings_title),
                        modifier = Modifier.padding(all = 4.dp),
                        iconSize = 24.dp,
                        contentPadding = 6.dp,
                        onClick = {
                                menuState.display {
                                    LyricsSettingsMenu(
                                        isLandscape = isLandscape,
                                         isOnCover = { currentLyricsOnCover.value },
                                        translateEnabled = translateEnabledState,
                                        canRefetchLyrics = { lyrics?.isEdited == false },
                                        actualLyricsType = {
                                            lyrics?.type?.let { typeString ->
                                                LyricsType.entries.find { it.name == typeString }
                                            }
                                        },
                                        onShowLyricsSizeDialog = { showLyricsSizeDialog = !showLyricsSizeDialog },
                                        onEditLyrics = { editLyricsDialog.onShortClick() },
                                        canCopyLyrics = { !lyrics?.data.isNullOrBlank() },
                                        onCopyLyrics = { copyToClipboard = true },
                                        onSearchLyricsOnline = searchOnline@{
                                            if (OfflineMode.enabled(context)) return@searchOnline
                                            val mediaMetadata = mediaMetadataProvider()
                                            try {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_WEB_SEARCH).apply {
                                                        putExtra(
                                                            SearchManager.QUERY,
                                                            "${cleanPrefix(mediaMetadata.title?.toString() ?: "").let { if (it == "null") "" else it }} ${mediaMetadata.artist?.toString()?.let { if (it == "null") "" else it } ?: ""} lyrics"
                                                        )
                                                    }
                                                )
                                                menuState.hide()
                                            } catch (e: ActivityNotFoundException) {
                                                Toaster.e( R.string.lyrics_browser_application_unavailable_message )
                                            }
                                        },
                                        onFetchLyricsAgain = refetch@{
                                            if (OfflineMode.enabled(context) || lyrics?.isEdited != false) return@refetch
                                            resetGlobalAttemptForType(lyricsType)
                                            checkedLyricsLrc = false
                                            checkedLyricsKugou = false
                                            checkedLyricsInnertube = false
                                            checkLyrics = !checkLyrics

                                        },
                                        onPickFromLrcLib = {
                                            menuState.display {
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
                                            }
                                        },
                                        onShowProviders = { showProviderDialog = true },
                                        onShowOffsetDialog = { showOffsetDialog.onShortClick() }
                                    ).MenuComponent()
                                }
                                ownedLyricsMenu.value = menuState.presentationState.second
                        }
                    )
                }
            }
        })
    }
}

