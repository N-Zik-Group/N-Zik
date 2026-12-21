package app.n_zik.android.app.shell

import app.n_zik.android.app.navigation.options.NavigationBarType
import app.n_zik.android.design.helpers.ui.LandscapeBars
import app.n_zik.android.design.helpers.ui.hideBarsInLandscapeMobile
import app.n_zik.android.design.helpers.ui.isLandscapeBarlessScreen
import java.util.Locale
import android.annotation.SuppressLint
import android.content.res.Configuration
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import timber.log.Timber
import app.n_zik.android.MainActivity
import app.n_zik.android.MainActivity.Companion.action_albums
import app.n_zik.android.MainActivity.Companion.action_library
import app.n_zik.android.MainActivity.Companion.action_search
import app.n_zik.android.MainActivity.Companion.action_songs
import app.n_zik.android.MainActivity.Companion.actions_artists
import app.n_zik.android.design.glass.overlay.GlassMenuHostState
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.dock.rememberBottomNavigationImeLift
import app.n_zik.android.app.navigation.nav.GlassNavigationBarHeight
import app.n_zik.android.app.navigation.rail.sideNavigationOwnsHeader
import app.n_zik.android.feature.player.components.miniplayer.TOP_NAV_BAR_HEIGHT
import app.n_zik.android.feature.settings.components.common.reset.SettingsPlayerRestartState
import app.n_zik.android.design.theme.DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT
import app.n_zik.android.design.theme.ProvideAnimatedAppearance
import app.n_zik.android.design.theme.ambientArtworkPaint
import app.n_zik.android.design.theme.appearanceBackground
import app.n_zik.android.design.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.design.theme.startupAppearance
import app.n_zik.android.design.loading.rememberShimmerClock
import app.n_zik.android.feature.home.screen.OPEN_SEARCH_SHORTCUT
import app.n_zik.android.app.navigation.policy.MiniPlayerQueueInterceptor
import app.n_zik.android.app.navigation.policy.rememberScaffoldScrollConnection
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.animatedGradientKey
import app.n_zik.android.data.settings.audioQualityFormatKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.enablePictureInPictureAutoKey
import app.n_zik.android.data.settings.enablePictureInPictureKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.playerPositionKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.downloads.utils.InitDownloader
import app.n_zik.android.design.theme.options.AnimatedGradient
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.app.navigation.options.HomeScreenTabs
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.feature.player.options.PendingMiniPlayerAction
import app.n_zik.android.feature.player.options.PlayerPosition
import app.n_zik.android.integration.discord.settings.DiscordUiState
import app.n_zik.android.integration.pip.setAutoEnterPip
import app.n_zik.android.integration.pip.supportsPictureInPicture
import app.n_zik.android.playback.services.diagnostics.UiFrameClockDiagnostics
import app.n_zik.android.design.state.saveable.TolerantAppearanceStateSaver
import app.n_zik.android.design.state.saveable.TolerantBoolStateSaver
import app.n_zik.android.feature.player.components.sheet.rememberPlayerSheetState
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.playback.controls.currentMediaItemIdAsState
import app.n_zik.innertube.utils.LocalePreferenceItem
import app.n_zik.innertube.utils.LocalePreferences

@Composable
@RequiresApi(Build.VERSION_CODES.O)
@SuppressLint("UnusedBoxWithConstraintsScope")
@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(
    ExperimentalTextApi::class,
    ExperimentalFoundationApi::class, ExperimentalAnimationApi::class,
    ExperimentalMaterial3Api::class
)
internal fun MainActivity.MainActivityContent(launchedFromNotification: Boolean) {
    // Issue #881 (gh-881), Phase 3.1: lifecycle + first-frame probe (frozen UI after wake).
    UiFrameClockDiagnostics()
    val restartSettingsPlayer = remember(this) { this::restartSettingsPlayer }
    val settingsProfile = getActiveProfile(this)
    val settingsPlayerRestartState = rememberSaveable(settingsProfile, saver = SettingsPlayerRestartState.saver(settingsProfile)) {
        SettingsPlayerRestartState()
    }
    val selectedPaletteName by rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic)

    val pictureInPictureEnabled by rememberPreference(enablePictureInPictureKey, false)
    val automaticPictureInPictureEnabled by rememberPreference(enablePictureInPictureAutoKey, false)
    LaunchedEffect(pictureInPictureEnabled, automaticPictureInPictureEnabled) {
        if (supportsPictureInPicture(this@MainActivityContent)) {
            runCatching {
                setAutoEnterPip(pictureInPictureEnabled && automaticPictureInPictureEnabled)
            }.onFailure { Timber.tag("PictureInPicture").w(it, "Unable to update automatic PiP") }
        }
    }

    val coroutineScope = rememberCoroutineScope()
    val systemDark = rememberUpdatedState(isSystemInDarkTheme())
    val isSystemInDarkTheme by systemDark
    val navController = rememberNavController()
    DisposableEffect(navController) {
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            DiscordUiState.currentRoute.value = destination.route
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose {
            navController.removeOnDestinationChangedListener(listener)
        }
    }
    // Issue #881 (gh-881): tolerant saver - a positional saveable shift (foreign payload)
    // must restore to the default instead of throwing (spec M5).
    var showQueueOverlay by rememberSaveable(saver = TolerantBoolStateSaver("main.showQueueOverlay")) { mutableStateOf(false) }
    val queueInterceptor = remember(navController) {
        MiniPlayerQueueInterceptor(navController) { showQueueOverlay = true }
    }
    DisposableEffect(navController) {
        queueInterceptor.attach()
        onDispose { queueInterceptor.detach() }
    }
    // Issue #881 (gh-881): tolerant saver (spec M5).
    val pendingMiniPlayerAction = remember { mutableStateOf<PendingMiniPlayerAction?>(null) }
    // Issue #881 (gh-881): tolerant savers (spec M5).
    val isShowingLyrics = rememberSaveable(saver = TolerantBoolStateSaver("main.isShowingLyrics")) { mutableStateOf(false) }
    val isShowingVisualizer = rememberSaveable(saver = TolerantBoolStateSaver("main.isShowingVisualizer")) { mutableStateOf(false) }
    var animatedGradient by rememberPreference(animatedGradientKey, AnimatedGradient.M3EMorphingCover)

    LocalePreferences.preference =
        LocalePreferenceItem(
            hl = Locale.getDefault().language,
            gl = Locale.getDefault().country
        )

    preferences.getEnum(audioQualityFormatKey, AudioQualityFormat.Auto)

    fun computeAppearance(): Appearance = configuredAppearance(isSystemInDarkTheme)

    // The saved palette contains only accent + darkness. Reconcile it with the
    // current theme before the first frame, including after activity recreation.
    val appearanceState = rememberSaveable(
        saver = TolerantAppearanceStateSaver(
            fallback = ::computeAppearance,
            slot = "main.appearance",
            normalizeRestored = { restored ->
                startupAppearance(
                    restored = restored,
                    configured = computeAppearance(),
                    paletteName = preferences.getEnum(colorPaletteNameKey, ColorPaletteName.Dynamic),
                    paletteMode = preferences.getEnum(colorPaletteModeKey, ColorPaletteMode.Dark),
                    systemIsDark = isSystemInDarkTheme,
                    respectThemeBrightness = preferences.getBoolean(
                        dynamicThemeRespectBrightnessKey,
                        DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT,
                    ),
                )
            },
        ),
    ) {
        mutableStateOf(computeAppearance())
    }
    val appearance by appearanceState
    val glassMenuHost = remember { GlassMenuHostState() }
    val menuState = remember { MenuState() }
    val initializedAppearance = rememberSaveable(saver = TolerantBoolStateSaver("main.hasInitializedAppearance")) {
        mutableStateOf(false)
    }
    val activityAppearance = rememberMainActivityAppearance(systemDark, appearanceState, initializedAppearance, coroutineScope)
    val playerUpdateTrigger = activityAppearance.playerUpdateTrigger
    val playerArtwork = activityAppearance.playerArtwork
    val observedArtwork = playerArtwork.state.value

    val shimmerClock = rememberShimmerClock()

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Phone in landscape on the Songs/Album/Artist/Library tabs: app header and nav bar
    // are hidden until the toggle button reveals them, so scroll-hide does not apply there
    val dockNavigationPosition = NavigationBarPosition.current()
    val hasSideNavigation = sideNavigationOwnsHeader(dockNavigationPosition)
    val isLandscapeBarless = isLandscapeBarlessScreen() && !hasSideNavigation
    val areBarsHidden = hideBarsInLandscapeMobile() && !hasSideNavigation

    // Every time such a screen is entered (or left) the bars start put away again
    LaunchedEffect(isLandscapeBarless) {
        LandscapeBars.hide()
    }
    // Top navigation remains pinned while the header scrolls out.
    val topNavHeight = if (rememberGlassSettings().usesGlassMaterial(GlassArea.Nav))
        GlassNavigationBarHeight else TOP_NAV_BAR_HEIGHT
    val topNavBarPx = if (NavigationBarPosition.Top.isCurrent()) {
        with(LocalDensity.current) { topNavHeight.roundToPx() }
    } else 0

    val isPlayerSheetExpanded = remember { mutableStateOf(false) }
    val safeDrawingInsets = WindowInsets.safeDrawing
    val dockMediaIdState = binder?.player?.currentMediaItemIdAsState()
        ?: remember { mutableStateOf<String?>(null) }
    val dockMediaId by dockMediaIdState
    val scaffoldScroll = rememberScaffoldScrollConnection(
        navController = navController,
        coroutineScope = coroutineScope,
        isLandscapeBarless = isLandscapeBarless,
        isLandscape = isLandscape,
        safeDrawingInsets = safeDrawingInsets,
        dockNavigationPosition = dockNavigationPosition,
        areBarsHidden = areBarsHidden,
        dockMediaIdState = dockMediaIdState,
        isPlayerSheetExpanded = isPlayerSheetExpanded,
        showQueueOverlay = showQueueOverlay,
        glassMenuHost = glassMenuHost,
    )
    val topBarOffsetState = scaffoldScroll.bars.topOffset
    val bottomBarOffsetState = scaffoldScroll.bars.bottomOffset
    var topBarOffset by topBarOffsetState
    var bottomBarOffset by bottomBarOffsetState
    val floatingDock = scaffoldScroll.dock
    val floatingDockEnabled = floatingDock.enabled
    val floatingDockProgress = floatingDock.progress
    val classicDock = dockNavigationPosition == NavigationBarPosition.Bottom
    val topDock = dockNavigationPosition == NavigationBarPosition.Top

    // The player would keep the hidden offset because its scroll guard blocks reveal.
    fun restoreHiddenBars() {
        restoreBarsForPlayerLaunch(coroutineScope, scaffoldScroll.bars)
    }

    val artworkColors = rememberMainActivityArtworkColors(
        selectedPaletteName, glassMenuHost, isPlayerSheetExpanded, appearanceState, activityAppearance,
    )

    ProvideAnimatedAppearance(
        target = appearance,
        fadeFrom = activityAppearance.fadeFrom.value,
        onFadeComplete = { activityAppearance.fadeFrom.value = null },
        targetNativeSurfaceMix = activityAppearance.surfaceMix.value,
        targetAmbientArtwork = ambientArtworkPaint(artworkColors, appearance.colorPalette.accent),
    ) {
        PageSystemBarAppearance(glassMenuHost)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .appearanceBackground()
                .nestedScroll(scaffoldScroll.connection)
        ) {

        val density = LocalDensity.current
        val windowsInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        val bottomDp = with(density) { windowsInsets.getBottom(density).toDp() }

        // Calculate player padding before initializing playerSheetState
        val isFloatingNavBar = NavigationBarPosition.BottomFloating.isCurrent()
        val isIconOnlyNav = NavigationBarType.IconOnly.isCurrent()
        val navBarBottomPad = Dimensions.navBarBottomPadding(isFloatingNavBar)
        val bottomNavigationImeLift = rememberBottomNavigationImeLift(dockNavigationPosition)
        // Use the active route so layout does not depend on the Discord destination listener.
        val playerEntry = navController.currentBackStackEntryAsState().value
        val settingsFooterHeights = remember { mutableStateMapOf<String, Int>() }
        val reportSettingsFooterHeight = remember(settingsFooterHeights) {
            { entryId: String, heightPx: Int ->
                if (heightPx > 0) settingsFooterHeights[entryId] = heightPx
                else settingsFooterHeights.remove(entryId)
                Unit
            }
        }
        val playerRoute = playerEntry?.destination?.route
        val (hasNavBar, pageDock, dockPresence) =
            rememberMainActivityDockPresence(playerEntry, playerRoute, areBarsHidden, floatingDock)

        val playerGlassSettings = rememberGlassSettings()
        val glassNavigation = playerGlassSettings.usesGlassMaterial(GlassArea.Nav)
        val hasSideNavBarVisible = sideNavigationOwnsHeader(dockNavigationPosition)
        scaffoldScroll.TrackSideNavigationHeader(hasSideNavBarVisible)
        val playerPos by rememberPreference(playerPositionKey, PlayerPosition.Bottom)
        val playerLayout = rememberMainActivityPlayerLayout(
            density, safeDrawingInsets, maxWidth, playerPos, hasNavBar, hasSideNavBarVisible,
            areBarsHidden, isFloatingNavBar, isIconOnlyNav, isLandscape, navBarBottomPad, topNavBarPx,
            bottomDp, glassNavigation, classicDock, topDock, floatingDock,
            settingsFooterHeight = playerEntry?.id?.let { settingsFooterHeights[it] },
            dockProgress = { floatingDockProgress.value },
        )
        val isTopPlayer = playerPos == PlayerPosition.Top
        val topMiniPlayer = rememberMainActivityTopMiniPlayer(
            playerLayout = playerLayout,
            density = density,
            dockProgress = floatingDockProgress,
            dockPresence = dockPresence,
            topBarOffset = topBarOffsetState,
            topNavBarPx = topNavBarPx,
            hasAttachedMini = floatingDock.hasAttachedMini,
            retainTopMiniBelowNavigation = !areBarsHidden && NavigationBarPosition.Top.isCurrent() && hasNavBar,
            isTopPlayer = isTopPlayer,
            hasSideNavBarVisible = hasSideNavBarVisible,
            areBarsHidden = areBarsHidden,
            hasMedia = dockMediaId != null,
            isHomeDestination = playerRoute?.startsWith(NavRoutes.home.name) == true,
        )
        val playerPlacementKey = listOf(
            playerEntry?.id, playerPos, dockNavigationPosition, isLandscape,
            areBarsHidden, hasNavBar, glassNavigation,
            playerGlassSettings.usesGlassMaterial(GlassArea.MiniPlayer), maxWidth, maxHeight,
            playerLayout.targetBottomPadding, playerLayout.targetTopInsetPx,
            topMiniPlayer.placementKey,
        )

        val playerSheetState = rememberPlayerSheetState(
            dismissedBound = 0.dp,
            collapsedBound = Dimensions.collapsedPlayer + bottomDp,
            expandedBound = maxHeight,
        )

        val playerAwareWindowInsets by rememberActivityPlayerSheetInsets(
            playerSheetState, windowsInsets, bottomDp, isPlayerSheetExpanded,
        )

        val openTabFromShortcut = when (shortcutIntentAction) {
            action_songs -> HomeScreenTabs.Songs.index
            action_albums -> HomeScreenTabs.Albums.index
            actions_artists -> HomeScreenTabs.Artists.index
            action_library -> HomeScreenTabs.Playlists.index
            action_search -> OPEN_SEARCH_SHORTCUT
            else -> -1
        }
        val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
        DeliverActivityIntents(
            navController = navController,
            openTabFromShortcut = openTabFromShortcut,
            currentRoute = currentRoute,
            coroutineScope = coroutineScope,
            playerSheetState = playerSheetState,
            restoreHiddenBars = ::restoreHiddenBars,
        )

        val offlineMode by OfflineMode.rememberEnabled()
        MainActivityScene(
            offlineMode, menuState, glassMenuHost, navController, playerSheetState, playerAwareWindowInsets,
            windowsInsets, appearance, playerArtwork, shimmerClock, scaffoldScroll, topMiniPlayer, pageDock,
            restartSettingsPlayer, settingsPlayerRestartState, reportSettingsFooterHeight, pendingMiniPlayerAction,
            isShowingLyrics, isShowingVisualizer, topBarOffsetState, bottomBarOffsetState,
            showQueueOverlay = { showQueueOverlay },
            openQueueOverlay = { showQueueOverlay = true },
        ) { miniQueueVisible, onQueueVisibilityChanged, sheetPlayer, currentMediaId ->
            MainActivityPlayerQueueScene(
                miniQueueVisible = miniQueueVisible,
                showQueueOverlay = { showQueueOverlay },
                onClearQueueOverlay = { showQueueOverlay = false },
                onQueueVisibilityChanged = onQueueVisibilityChanged,
                sheetPlayer = sheetPlayer,
                currentMediaId = currentMediaId,
                playerSheetState = playerSheetState,
                currentRoute = currentRoute,
                playerLayout = playerLayout,
                floatingDock = floatingDock,
                topDock = topDock,
                isTopPlayer = isTopPlayer,
                isLandscape = isLandscape,
                bottomDp = bottomDp,
                navBarBottomPad = navBarBottomPad,
                dockPresence = dockPresence,
                density = density,
                bottomNavigationImeLift = bottomNavigationImeLift,
                playerTopPadding = topMiniPlayer.topPadding,
                playerPlacementKey = playerPlacementKey,
                bottomBarOffsetState = bottomBarOffsetState,
                navController = navController,
                coroutineScope = coroutineScope,
                hasNavBar = hasNavBar,
                hasSideNavBarVisible = hasSideNavBarVisible,
                openTabFromShortcut = openTabFromShortcut,
            )
        }

        // Issue #881 (gh-881): tolerant saver - this slot lives in the BoxWithConstraints
        // sub-composition, the exact spot where the 15:23:55 CCE crashed (spec M5).
        val isPlayerInitializedState = rememberSaveable(saver = TolerantBoolStateSaver("main.isPlayerInitialized")) { mutableStateOf(false) }
        LaunchedEffect(playerArtwork, observedArtwork, playerUpdateTrigger) {
            val player = playerArtwork.player ?: return@LaunchedEffect
            activityAppearance.refreshPalette(player) { !playerSheetState.isExpanded }
        }
        MainActivityPlayerPresentation(
            binder = binder,
            playerUpdateTrigger = playerUpdateTrigger,
            initializedState = isPlayerInitializedState,
            launchedFromNotification = launchedFromNotification,
            playerSheetState = playerSheetState,
            coroutineScope = coroutineScope,
            restoreHiddenBars = ::restoreHiddenBars,
        )

        InitDownloader()

        }
    }

    DeliverPendingLibraryNavigation(navController, menuState::hide)
}
