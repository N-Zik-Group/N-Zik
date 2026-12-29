package app.n_zik.android.feature.home.screen

import kotlin.system.exitProcess
import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.Dp
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.graph.onlinePlaylistRoute
import app.n_zik.android.app.navigation.header.rememberTopContentInsetProvider
import app.n_zik.android.app.navigation.options.HomeScreenTabs
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.scaffold.Skeleton
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.models.library.toUiMood
import app.n_zik.android.data.settings.builtInPlaylistKey
import app.n_zik.android.data.settings.closeWithBackButtonKey
import app.n_zik.android.data.settings.enableQuickPicksPageKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.homeScreenTabIndexKey
import app.n_zik.android.data.settings.homeTabsOrderKey
import app.n_zik.android.data.settings.indexNavigationTabKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.transitionEffectKey
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.LocalGlassScope
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.home.screen.album.HomeAlbums
import app.n_zik.android.feature.home.screen.artist.HomeArtists
import app.n_zik.android.feature.home.screen.feed.HomeFeed
import app.n_zik.android.feature.home.screen.header.LocalActiveHomeHeader
import app.n_zik.android.feature.home.screen.header.LocalDrawHomeGlassPane
import app.n_zik.android.feature.home.screen.header.LocalHomeGlassInAppHeader
import app.n_zik.android.feature.home.screen.header.LocalHomeToolbarListBackdrop
import app.n_zik.android.feature.home.screen.header.LocalHomeToolbarTabProgress
import app.n_zik.android.feature.home.screen.header.LocalSharedHomeHeaderGlass
import app.n_zik.android.feature.home.screen.header.SharedHomeHeaderGlass
import app.n_zik.android.feature.home.screen.header.homeToolbarProgress
import app.n_zik.android.feature.home.screen.library.HomeLibrary
import app.n_zik.android.feature.home.screen.songs.HomeSongsScreen
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.feature.settings.dialog.home.HomeTabsSettingsDialog
import app.n_zik.android.integration.discord.settings.DiscordUiState

internal val homeScreenScope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)

internal const val HomePlaceholderCount = 12

@RequiresApi(Build.VERSION_CODES.O)
@ExperimentalMaterial3Api
@ExperimentalTextApi
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@ExperimentalComposeUiApi
@UnstableApi
@Composable
fun HomeScreen(
    navController: NavController,
    openTabFromShortcut: Int,
    shortcutDelivery: Long = 0L,
    onShortcutConsumed: (Long) -> Unit = {},
) {
    val preview = LocalThemePreview.current
    val saveableStateHolder = rememberSaveableStateHolder()

    val preferences = LocalContext.current.preferences
    val enableQuickPicksPage by rememberPreference(enableQuickPicksPageKey, true)

    // Snapshot of the sentinel at first composition: drives the initial tab index only.
    // The live `openTabFromShortcut` parameter drives the one-shot search navigation below.
    val openTabFromShortcut1 by remember{ mutableIntStateOf(openTabFromShortcut) }

    val enableSongsTab by rememberPreference("hometab_songs_enabled", true)
    val enableArtistsTab by rememberPreference("hometab_artists_enabled", true)
    val enableAlbumsTab by rememberPreference("hometab_albums_enabled", true)
    val enablePlaylistsTab by rememberPreference("hometab_playlists_enabled", true)

    // Preserve the selected tab identity when offline mode hides Quick Picks.
    val offlineMode by OfflineMode.rememberEnabled()

    val homeTabsOrderSerialized by rememberPreference(homeTabsOrderKey, "")
    val tabOrder = remember(homeTabsOrderSerialized) {
        HomeTabsSettingsDialog.parseOrder(homeTabsOrderSerialized)
    }

    val activeTabs = remember(tabOrder, enableQuickPicksPage, enableSongsTab, enableArtistsTab, enableAlbumsTab, enablePlaylistsTab, offlineMode) {
        activeHomeTabIds(tabOrder, enableQuickPicksPage, enableSongsTab, enableArtistsTab, enableAlbumsTab, enablePlaylistsTab, offlineMode)
    }

    val initialtabIndex = run {
        resolveInitialTabIndex(
            openTabFromShortcut1,
            preferences.getEnum(indexNavigationTabKey, HomeScreenTabs.Default),
            activeTabs
        )
    }

    val songFilter = rememberPreference(builtInPlaylistKey, BuiltInPlaylist.All)
    var (tabIndex, onTabChanged) = rememberPreference(homeScreenTabIndexKey, initialtabIndex)

    HomeSongShortcut(navController, preview, activeTabs, songFilter, onTabChanged)

    val binder = LocalPlayerServiceBinder.current
    val servicesReady by rememberHomeEntranceReady(binder)
    val isReady = preview != null || servicesReady

    HomeSearchShortcuts(
        isReady, openTabFromShortcut, shortcutDelivery, onShortcutConsumed, navController,
        preview = preview != null,
        initialShortcut = { openTabFromShortcut1 },
        defaultSearch = {
            preferences.getEnum(indexNavigationTabKey, HomeScreenTabs.Default) == HomeScreenTabs.Search
        },
    )

    // A second shortcut can arrive while Home is still composed.
    LaunchedEffect(openTabFromShortcut, shortcutDelivery) {
        if (shouldSwitchTabFromShortcut(openTabFromShortcut)) {
            tabIdForIndex(openTabFromShortcut)?.let { targetTabId ->
                val foundIndex = activeTabs.indexOf(targetTabId)
                if (foundIndex != -1) onTabChanged(foundIndex)
            }
            onShortcutConsumed(shortcutDelivery)
        }
    }

    // Preserve the selected tab identity when offline mode hides Quick Picks.
    var previousOfflineMode by remember { mutableStateOf(offlineMode) }
    LaunchedEffect(offlineMode) {
        if (previousOfflineMode == offlineMode) return@LaunchedEffect
        val preFlipTabs = activeHomeTabIds(
            tabOrder,
            enableQuickPicksPage,
            enableSongsTab,
            enableArtistsTab,
            enableAlbumsTab,
            enablePlaylistsTab,
            previousOfflineMode
        )
        forceSwitchHomeTabIndex(preFlipTabs, activeTabs, tabIndex)?.let { onTabChanged(it) }
        previousOfflineMode = offlineMode
    }

    if (tabIndex !in activeTabs.indices) tabIndex = initialtabIndex

    val topContentInset = rememberTopContentInsetProvider(
        hasNavBar = activeTabs.size >= 2,
    )

    val homeScrollInset = rememberTopContentInsetProvider(
        hasNavBar = activeTabs.size >= 2, stableHomeScroll = true,
    )

    val transitionEffect by rememberPreference(transitionEffectKey, TransitionEffect.Fade)
    var firstTabPlaced by rememberSaveable { mutableStateOf(preview != null) }
    var startupHandoffComplete by rememberSaveable { mutableStateOf(preview != null) }
    val contentAlpha = rememberHomeEntranceAlpha(isReady && firstTabPlaced, transitionEffect != TransitionEffect.None)

    if (!isReady) {
        HomeStartupLoader()
        return
    }

    LaunchedEffect(startupHandoffComplete, contentAlpha) {
        if (!startupHandoffComplete) {
            snapshotFlow { contentAlpha.value }.first { it >= 1f }
            startupHandoffComplete = true
        }
    }

    val sharedHomeGlass = LocalSharedHomeHeaderGlass.current
    val drawHomeGlassPane = LocalDrawHomeGlassPane.current
    val selectedHomeTab = activeTabs.getOrNull(tabIndex)
    LaunchedEffect(preview, selectedHomeTab) {
        if (preview == null) DiscordUiState.currentHomeTab.value = selectedHomeTab
        else preview.homeTab.value = selectedHomeTab
    }
    HomeEntranceLayer(contentAlpha, showStartupLoader = !startupHandoffComplete) {
        Skeleton(
            navController,
            tabIndex,
            onTabChanged,
            topInsetHandledByContent = true,
            topContentInsetProvider = topContentInset,
            navBarContent = { item -> HomeTabItems(activeTabs, item) },
        ) { currentTabIndex ->
            saveableStateHolder.SaveableStateProvider(key = currentTabIndex) {
                val currentTabId = activeTabs.getOrNull(currentTabIndex)

                HomeTabSurface(
                    currentTabId, sharedHomeGlass, drawHomeGlassPane, currentTabIndex == tabIndex,
                    transitionEffect = { transitionEffect },
                ) {
                    val startupPlacement = homeStartupPlacement(firstTabPlaced, currentTabIndex, tabIndex) {
                        firstTabPlaced = true
                    }
                    Box(Modifier.fillMaxSize().then(startupPlacement)) {
                        HomeTabDestination(currentTabId, navController, topContentInset, homeScrollInset)
                    }
                }
            }
        }
    }
    HomeBackHandler(navController)
}

private fun homeStartupPlacement(
    firstTabPlaced: Boolean,
    currentTabIndex: Int,
    tabIndex: Int,
    onPlaced: () -> Unit,
): Modifier = if (firstTabPlaced || currentTabIndex != tabIndex) Modifier
else Modifier.onGloballyPositioned { coordinates ->
    if (coordinates.size.width > 0 && coordinates.size.height > 0) onPlaced()
}

@Composable
private fun HomeSongShortcut(
    navController: NavController,
    preview: ThemePreviewSession?,
    activeTabs: List<String>,
    songFilter: MutableState<BuiltInPlaylist>,
    onTabChanged: (Int) -> Unit,
) {
    val homeEntry = navController.currentBackStackEntryAsState().value
    LaunchedEffect(homeEntry, preview, activeTabs) {
        if (preview != null || homeEntry?.destination?.route != NavRoutes.home.name) return@LaunchedEffect
        val handle = homeEntry.savedStateHandle
        handle.getStateFlow<String?>("homeSongShortcut", null).collect { request ->
            val filter = BuiltInPlaylist.entries.firstOrNull { it.name == request } ?: return@collect
            handle["homeSongShortcut"] = null as String?
            val songsIndex = activeTabs.indexOf("songs")
            if (songsIndex >= 0) {
                songFilter.value = filter
                onTabChanged(songsIndex)
            } else Toaster.w(R.string.home_songs_tab_required)
        }
    }
}

@Composable
private fun HomeSearchShortcuts(
    isReady: Boolean,
    openTabFromShortcut: Int,
    shortcutDelivery: Long,
    onShortcutConsumed: (Long) -> Unit,
    navController: NavController,
    preview: Boolean,
    initialShortcut: () -> Int,
    defaultSearch: () -> Boolean,
) {
    // Home can leave composition between deliveries. Save which request it already handled.
    var defaultDestinationConsumed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isReady, openTabFromShortcut) {
        if (!isReady || defaultDestinationConsumed) return@LaunchedEffect
        defaultDestinationConsumed = true
        if (!preview && initialShortcut() == -1 && openTabFromShortcut == -1 && defaultSearch()) {
            navController.navigate(NavRoutes.search.name) { launchSingleTop = true }
        }
    }

    var consumedSearchDelivery by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(openTabFromShortcut, shortcutDelivery) {
        if (openTabFromShortcut != OPEN_SEARCH_SHORTCUT) {
            consumedSearchDelivery = null
        } else if (shouldOpenSearchFromShortcut(openTabFromShortcut, consumedSearchDelivery == shortcutDelivery)) {
            consumedSearchDelivery = shortcutDelivery
            navController.navigate(NavRoutes.search.name)
        }
        if (openTabFromShortcut == OPEN_SEARCH_SHORTCUT) onShortcutConsumed(shortcutDelivery)
    }
}

@Composable
private fun HomeTabItems(activeTabs: List<String>, item: @Composable (Int, String, Int) -> Unit) {
    activeTabs.forEachIndexed { index, id ->
        when (id) {
            "quickpicks" -> item(index, stringResource(R.string.home_title), R.drawable.floating_dock_home)
            "songs" -> item(index, stringResource(R.string.library_songs_title), R.drawable.musical_notes)
            "artists" -> item(index, stringResource(R.string.library_artists_title), R.drawable.people)
            "albums" -> item(index, stringResource(R.string.library_albums_title), R.drawable.album)
            "playlists" -> item(index, stringResource(R.string.library_playlists_title), R.drawable.library)
        }
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun AnimatedVisibilityScope.HomeTabSurface(
    currentTabId: String?,
    sharedHomeGlass: SharedHomeHeaderGlass?,
    drawHomeGlassPane: Boolean,
    active: Boolean,
    transitionEffect: () -> TransitionEffect,
    content: @Composable () -> Unit,
) {
    val sharedToolbar = LocalHomeGlassInAppHeader.current && currentTabId != "quickpicks"
    val toolbarList = if (sharedToolbar) {
        rememberLayerBackdrop()
    } else null
    val toolbarProgress = if (sharedToolbar && transitionEffect() != TransitionEffect.None) {
        homeToolbarProgress()
    } else null
    CompositionLocalProvider(
        LocalHomeToolbarListBackdrop provides toolbarList,
        LocalHomeToolbarTabProgress provides toolbarProgress,
        LocalSharedHomeHeaderGlass provides sharedHomeGlass.takeUnless { currentTabId == "quickpicks" },
        LocalDrawHomeGlassPane provides (drawHomeGlassPane && active),
        LocalActiveHomeHeader provides active,
        LocalGlassScope provides
            if (currentTabId == "quickpicks") GlassScope.Home
            else GlassScope.Library,
        content = content,
    )
}

@RequiresApi(Build.VERSION_CODES.O)
@ExperimentalMaterial3Api
@ExperimentalTextApi
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@ExperimentalComposeUiApi
@UnstableApi
@Composable
private fun HomeTabDestination(
    currentTabId: String?,
    navController: NavController,
    topContentInset: () -> Dp,
    homeScrollInset: () -> Dp,
) {
    when (currentTabId) {
        "quickpicks" -> HomeFeed(
            topContentInsetProvider = topContentInset,
            onAlbumClick = {
                navController.navigate(route = "${NavRoutes.album.name}/$it")
            },
            onArtistClick = {
                navController.navigate(route = "${NavRoutes.artist.name}/$it")
            },
            onPlaylistClick = {
                navController.navigate(route = onlinePlaylistRoute(it))
            },
            onSearchClick = {
                navController.navigate(NavRoutes.search.name)
            },
            onMoodClick = { mood ->
                navController.currentBackStackEntry?.savedStateHandle?.set(
                    "mood",
                    mood.toUiMood()
                )
                navController.navigate(NavRoutes.mood.name)
            },
            onChipClick = { chip ->
                navController.currentBackStackEntry?.savedStateHandle?.set(
                    "mood",
                    chip.toUiMood()
                )
                navController.navigate(NavRoutes.mood.name)
            },
            onSettingsClick = {
                navController.navigate(NavRoutes.settings.name)
            },
            navController = navController
        )

        "songs" -> HomeSongsScreen(navController, topContentInsetProvider = topContentInset, scrollContentInsetProvider = homeScrollInset)

        "artists" -> HomeArtists(
            navController = navController,
            topContentInsetProvider = topContentInset,
            scrollContentInsetProvider = homeScrollInset,
            onArtistClick = {
                navController.navigate(route = "${NavRoutes.artist.name}/${it.id}")
            },
            onSearchClick = {
                navController.navigate(NavRoutes.search.name)
            },
            onSettingsClick = {
                navController.navigate(NavRoutes.settings.name)
            }
        )

        "albums" -> HomeAlbums(
            navController = navController,
            topContentInsetProvider = topContentInset,
            scrollContentInsetProvider = homeScrollInset,
            onAlbumClick = {
                navController.navigate(route = "${NavRoutes.album.name}/${it.id}")
            },
            onSearchClick = {
                navController.navigate(NavRoutes.search.name)
            },
            onSettingsClick = {
                navController.navigate(NavRoutes.settings.name)
            }
        )

        "playlists" -> HomeLibrary(
            navController = navController,
            topContentInsetProvider = topContentInset,
            scrollContentInsetProvider = homeScrollInset,
            onPlaylistClick = {
                navController.navigate(route = "${NavRoutes.localPlaylist.name}/${it.id}")
            },
            onSearchClick = {
                navController.navigate(NavRoutes.search.name)
            },
            onSettingsClick = {
                navController.navigate(NavRoutes.settings.name)
            }
        )
    }
}

@Composable
private fun HomeBackHandler(navController: NavController) {
    val context = LocalContext.current
    val closeWithBackButton by rememberPreference(closeWithBackButtonKey, true)
    val exitOnBack = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || closeWithBackButton
    var confirmCount by remember(exitOnBack) { mutableIntStateOf(0) }
    val currentBackEntry by navController.currentBackStackEntryAsState()
    // Ignore back gestures while an outgoing Home remains composed.
    BackHandler(enabled = currentBackEntry?.destination?.route?.startsWith(NavRoutes.home.name) == true) {
        if (!exitOnBack) return@BackHandler
        if (confirmCount == 0) {
            Toaster.i(R.string.navigation_back_again_to_exit_message)
            confirmCount++

            homeScreenScope.launch {
                delay(5000L)
                confirmCount = 0
            }
        } else {
            MyDownloadHelper.cancelOfflineDownloadsForExit()
            val activity = context as? Activity
            activity?.finishAffinity()
            exitProcess(0)
        }
    }
}
