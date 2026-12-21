package app.n_zik.android.components.ui.screens.home.screen

import app.n_zik.android.extensions.discord.settings.DiscordUiState
import kotlin.system.exitProcess
import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.components.dialog.settings.home.HomeTabsSettingsDialog
import app.n_zik.android.components.glass.policy.GlassScope
import app.n_zik.android.components.glass.policy.LocalGlassScope
import app.n_zik.android.components.navigation.graph.onlinePlaylistRoute
import app.n_zik.android.components.navigation.header.rememberTopContentInsetProvider
import app.n_zik.android.components.navigation.scaffold.Skeleton
import app.n_zik.android.components.settings.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.components.ui.screens.home.album.HomeAlbums
import app.n_zik.android.components.ui.screens.home.artist.HomeArtists
import app.n_zik.android.components.ui.screens.home.feed.HomeFeed
import app.n_zik.android.components.ui.screens.home.header.LocalActiveHomeHeader
import app.n_zik.android.components.ui.screens.home.header.LocalDrawHomeGlassPane
import app.n_zik.android.components.ui.screens.home.header.LocalHomeGlassInAppHeader
import app.n_zik.android.components.ui.screens.home.header.LocalHomeToolbarListBackdrop
import app.n_zik.android.components.ui.screens.home.header.LocalHomeToolbarTabProgress
import app.n_zik.android.components.ui.screens.home.header.LocalSharedHomeHeaderGlass
import app.n_zik.android.components.ui.screens.home.header.homeToolbarProgress
import app.n_zik.android.components.ui.screens.home.library.HomeLibrary
import app.n_zik.android.components.ui.screens.home.songs.HomeSongsScreen
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.core.settings.builtInPlaylistKey
import app.n_zik.android.core.settings.closeWithBackButtonKey
import app.n_zik.android.core.settings.enableQuickPicksPageKey
import app.n_zik.android.core.settings.getEnum
import app.n_zik.android.core.settings.homeScreenTabIndexKey
import app.n_zik.android.core.settings.homeTabsOrderKey
import app.n_zik.android.core.settings.indexNavigationTabKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.core.settings.transitionEffectKey
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.enums.library.BuiltInPlaylist
import app.n_zik.android.enums.navigation.HomeScreenTabs
import app.n_zik.android.enums.navigation.NavRoutes
import app.n_zik.android.enums.appearance.TransitionEffect
import app.n_zik.android.models.toUiMood
import app.n_zik.android.utils.coroutines.NzikDispatchers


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
    onPlaylistUrl: (String) -> Unit,
    miniPlayer: @Composable () -> Unit = {},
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
            } else app.n_zik.android.core.utils.Toaster.w(app.n_zik.android.R.string.home_songs_tab_required)
        }
    }

    // Check if services are ready
    val binder = LocalPlayerServiceBinder.current
    val servicesReady by rememberHomeEntranceReady(binder)
    val isReady = preview != null || servicesReady

    // The search shortcut is not a tab: open the search screen on top of the home tab.
    // Home can leave composition between deliveries. Save which request it already handled.
    var defaultDestinationConsumed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isReady, openTabFromShortcut) {
        if (!isReady || defaultDestinationConsumed) return@LaunchedEffect
        defaultDestinationConsumed = true
        if (preview == null && openTabFromShortcut1 == -1 && openTabFromShortcut == -1 &&
            preferences.getEnum(indexNavigationTabKey, HomeScreenTabs.Default) == HomeScreenTabs.Search
        ) {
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
            miniPlayer,
            topInsetHandledByContent = true,
            topContentInsetProvider = topContentInset,
            navBarContent = { Item ->
                activeTabs.forEachIndexed { index, id ->
                    when (id) {
                        "quickpicks" -> Item(index, stringResource(R.string.home_title), R.drawable.floating_dock_home)
                        "songs" -> Item(index, stringResource(R.string.library_songs_title), R.drawable.musical_notes)
                        "artists" -> Item(index, stringResource(R.string.library_artists_title), R.drawable.people)
                        "albums" -> Item(index, stringResource(R.string.library_albums_title), R.drawable.album)
                        "playlists" -> Item(index, stringResource(R.string.library_playlists_title), R.drawable.library)
                    }
                }
            }
        ) { currentTabIndex ->
            saveableStateHolder.SaveableStateProvider(key = currentTabIndex) {
                val currentTabId = activeTabs.getOrNull(currentTabIndex)

                val sharedToolbar = LocalHomeGlassInAppHeader.current && currentTabId != "quickpicks"
                val toolbarList = if (sharedToolbar) {
                    app.n_zik.android.components.glass.backdrop.backdrops.rememberLayerBackdrop()
                } else null
                val toolbarProgress = if (sharedToolbar && transitionEffect != TransitionEffect.None) {
                    homeToolbarProgress()
                } else null
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalHomeToolbarListBackdrop provides toolbarList,
                    LocalHomeToolbarTabProgress provides toolbarProgress,
                    LocalSharedHomeHeaderGlass provides sharedHomeGlass.takeUnless { currentTabId == "quickpicks" },
                    LocalDrawHomeGlassPane provides (drawHomeGlassPane && currentTabIndex == tabIndex),
                    LocalActiveHomeHeader provides (currentTabIndex == tabIndex),
                    LocalGlassScope provides
                        if (currentTabId == "quickpicks") GlassScope.Home
                        else GlassScope.Library,
                ) {
                val startupPlacement = if (firstTabPlaced || currentTabIndex != tabIndex) Modifier
                else Modifier.onGloballyPositioned { coordinates ->
                    if (coordinates.size.width > 0 && coordinates.size.height > 0) firstTabPlaced = true
                }
                Box(Modifier.fillMaxSize().then(startupPlacement)) {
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
                } // end home destination Glass scope
            }
        }
    }
    // Exit app when user uses back
    val context = LocalContext.current
    val closeWithBackButton by rememberPreference(closeWithBackButtonKey, true)
    val exitOnBack = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || closeWithBackButton
    var confirmCount by remember(exitOnBack) { mutableIntStateOf(0) }
    val currentBackEntry by navController.currentBackStackEntryAsState()
    // Outgoing Home remains composed during transitions; it must not intercept another page's gesture.
    BackHandler(enabled = currentBackEntry?.destination?.route?.startsWith(NavRoutes.home.name) == true) {
        if (!exitOnBack) return@BackHandler
        if( confirmCount == 0 ) {
            Toaster.i( R.string.navigation_back_again_to_exit_message )
            confirmCount++

            // Reset confirmCount after 5s
            homeScreenScope.launch {
                delay( 5000L )
                confirmCount = 0
            }
        } else {
            MyDownloadHelper.cancelOfflineDownloadsForExit()
            val activity = context as? Activity
            activity?.finishAffinity()
            // Close app with exit 0 notify that no problem occurred
            exitProcess( 0 )
        }
    }
}
