package app.n_zik.android.components.ui.screens.home

import app.n_zik.android.components.settings.appearance.preview.LocalThemePreview
import android.app.Activity
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.enums.HomeScreenTabs
import app.n_zik.android.components.navigation.onlinePlaylistRoute
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.enums.TransitionEffect
import app.n_zik.android.models.toUiMood
import app.n_zik.android.components.navigation.rememberTopContentInsetProvider
import app.n_zik.android.components.navigation.Skeleton
import app.n_zik.android.utils.closeWithBackButtonKey
import app.n_zik.android.utils.enableQuickPicksPageKey
import app.n_zik.android.utils.getEnum
import app.n_zik.android.utils.homeScreenTabIndexKey
import app.n_zik.android.utils.indexNavigationTabKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.transitionEffectKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import app.n_zik.android.core.utils.Toaster
import kotlin.system.exitProcess
import app.n_zik.android.LocalPlayerServiceBinder
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import app.n_zik.android.components.ui.screens.home.quickpicks.HomeQuickPicks
import app.n_zik.android.utils.homeTabsOrderKey
import app.n_zik.android.components.dialog.settings.HomeTabsSettingsDialog
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.utils.coroutines.NzikDispatchers

// Shared scope for fire-and-forget background work started from this screen (issue #606):
// SupervisorJob (via NzikDispatchers.fireAndForget) so one failure doesn't cancel
//
// unrelated future launches on the same scope.
internal val homeScreenScope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)

/** Sentinel passed as [HomeScreen.openTabFromShortcut] when a launcher shortcut requests the search screen instead of a home tab (see MainActivity). */
internal const val HomePlaceholderCount = 12
internal const val OPEN_SEARCH_SHORTCUT = -2

/**
 * Home tab id for a [HomeScreenTabs] index, or null when [tabIndex] isn't a home tab (e.g. the
 * [OPEN_SEARCH_SHORTCUT] sentinel, or -1/"no shortcut pending").
 */
internal fun tabIdForIndex(tabIndex: Int): String? = when (tabIndex) {
    HomeScreenTabs.QuickPics.index -> "quickpicks"
    HomeScreenTabs.Songs.index -> "songs"
    HomeScreenTabs.Artists.index -> "artists"
    HomeScreenTabs.Albums.index -> "albums"
    HomeScreenTabs.Playlists.index -> "playlists"
    else -> null
}

internal fun defaultHomePageChoices(activeTabs: List<String>): List<HomeScreenTabs> =
    HomeScreenTabs.entries.filter { tab ->
        tab == HomeScreenTabs.Default || tab == HomeScreenTabs.Search || tabIdForIndex(tab.index) in activeTabs
    }

internal fun effectiveDefaultHomePage(preferred: HomeScreenTabs, choices: List<HomeScreenTabs>): HomeScreenTabs =
    preferred.takeIf(choices::contains) ?: HomeScreenTabs.Default

/**
 * Resolves the initial home tab index for a launcher shortcut request.
 *
 * The search sentinel is not a tab index: it falls back to the preferred tab,
 * the search screen itself being opened through navigation in [HomeScreen].
 */
internal fun resolveInitialTabIndex(
    openTabFromShortcut: Int,
    preferredTab: HomeScreenTabs,
    activeTabIds: List<String>
): Int {
    val defaultIndex = activeTabIds.indexOf("quickpicks").coerceAtLeast(0)
    if (openTabFromShortcut != OPEN_SEARCH_SHORTCUT && openTabFromShortcut != -1) {
        val shortcut = tabIdForIndex(openTabFromShortcut) ?: return defaultIndex
        return activeTabIds.indexOf(shortcut).coerceAtLeast(0)
    }
    val preferred = effectiveDefaultHomePage(preferredTab, defaultHomePageChoices(activeTabIds))
    val tabId = tabIdForIndex(preferred.index) ?: return defaultIndex
    return activeTabIds.indexOf(tabId).takeIf { it >= 0 } ?: defaultIndex
}

/**
 * One-shot gate for the launcher search shortcut.
 *
 * True while the search sentinel is pending and the search screen has not
 * been opened yet for this launch.
 */
internal fun shouldOpenSearchFromShortcut(openTabFromShortcut: Int, alreadyConsumed: Boolean): Boolean =
    openTabFromShortcut == OPEN_SEARCH_SHORTCUT && !alreadyConsumed

/**
 * True when [openTabFromShortcut] names an actual home tab (not the search sentinel, not "no
 * shortcut pending") -- used to switch tabs live while [HomeScreen] is already composed, e.g. a
 * shortcut tapped while the app is already running (see MainActivity.shortcutIntentAction).
 * [resolveInitialTabIndex] only ever applies once, at HomeScreen's first composition (its input is
 * a `remember`ed snapshot), and never reacts to a later value on its own.
 */
internal fun shouldSwitchTabFromShortcut(openTabFromShortcut: Int): Boolean =
    openTabFromShortcut != -1 && openTabFromShortcut != OPEN_SEARCH_SHORTCUT

/**
 * Launch-intent action `MainActivity.onCreate` should treat as a pending launcher shortcut.
 *
 * A recreated or restored activity (theme change, settings import, process death) is handed the
 * original launch intent again but has already consumed it. Re-applying it would make the shortcut
 * effect pop the restored back stack to home and drop the screen the user was on.
 */
internal fun initialShortcutAction(action: String?, isRestoredInstance: Boolean): String? =
    if (isRestoredInstance) null else action

/**
 * The active home tab ids in the user's configured [order], filtered by the per-tab
 * enable flags.
 *
 * Home always shows at least one tab: when every tab is disabled it falls back to a
 * single quickpicks tab, so the result is never empty. The bottom nav bar is only
 * drawn with two or more buttons, which is why `appNavBarPresentForRoute` takes the
 * size of this list for the home route (issue
 * https://github.com/N-Zik-Group/N-Zik/issues/832).
 *
 * @param order The tab ids in display order, as parsed from `homeTabsOrderKey`.
 * @param offlineMode When true (full offline mode), the quickpicks tab is dropped
 *   unconditionally and the never-empty fallback is the first local tab.
 * @return The active tab ids, never empty.
 */
fun activeHomeTabIds(
    order: List<String>,
    quickPicks: Boolean,
    songs: Boolean,
    artists: Boolean,
    albums: Boolean,
    playlists: Boolean,
    offlineMode: Boolean = false
): List<String> {
    val filtered = order.filter { id ->
        when (id) {
            "quickpicks" -> quickPicks && !offlineMode
            "songs" -> songs
            "artists" -> artists
            "albums" -> albums
            "playlists" -> playlists
            else -> false
        }
    }
    return if (filtered.isEmpty()) if (offlineMode) listOf("songs") else listOf("quickpicks") else filtered
}

/**
 * Preserves the tab identity across a full offline flip (both directions): maps the
 * tab id under [tabIndex] in the pre-flip list onto its position in the post-flip
 * list (quickpicks leaves the list on mode-on, so it maps to 0; on mode-off the
 * restored quickpicks shifts every later tab by one — the same remap applies),
 * returning the target index only when it differs from [tabIndex] — null when the
 * index already lands correctly.
 */
internal fun forceSwitchHomeTabIndex(
    preFlipTabs: List<String>,
    postFlipTabs: List<String>,
    tabIndex: Int
): Int? {
    val preTabId = preFlipTabs.getOrNull(tabIndex) ?: return null
    val target = if (preTabId == "quickpicks") 0 else postFlipTabs.indexOf(preTabId)
    // the range guard is unreachable in practice (only quickpicks leaves the list)
    // but keeps a stale id from ever producing index -1
    return target.takeIf { it in 0 until postFlipTabs.size && it != tabIndex }
}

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

    // Full offline mode (spec-full-offline-mode): the quickpicks tab leaves the nav
    // bar; if it was the active tab when the mode turned on, force-switch to the
    // first local tab so the user is never left on a removed surface.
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

    var (tabIndex, onTabChanged) = rememberPreference(homeScreenTabIndexKey, initialtabIndex)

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

    // Tab shortcuts (songs/albums/artists/library) only drove the tab index once, via the
    // `openTabFromShortcut1` snapshot above -- a shortcut tapped while the app (and this
//
    // composable) is already running never switched tabs, unlike search's dedicated effect.
    // Redundant on the very first composition (the snapshot already applied the same value); a
//
    // no-op once the sentinel is consumed back to -1 by MainActivity.
    LaunchedEffect(openTabFromShortcut, shortcutDelivery) {
        if (shouldSwitchTabFromShortcut(openTabFromShortcut)) {
            tabIdForIndex(openTabFromShortcut)?.let { targetTabId ->
                val foundIndex = activeTabs.indexOf(targetTabId)
                if (foundIndex != -1) onTabChanged(foundIndex)
            }
            onShortcutConsumed(shortcutDelivery)
        }
    }

    // Full offline mode (spec-full-offline-mode): quickpicks leaves the list on mode-on
    // and re-enters it on mode-off — in both directions the tabs after it shift one
    // position, so preserve the tab identity across the flip (quickpicks maps to the
    // first local tab). The previous-mode guard keeps the effect from acting on the
    // initial composition, where no flip has happened yet.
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
        if (preview == null) app.n_zik.android.extensions.discord.DiscordUiState.currentHomeTab.value = selectedHomeTab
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
                        "quickpicks" -> Item(index, stringResource(R.string.recommendations_title), R.drawable.sparkles)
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
                    app.n_zik.android.components.glass.LocalGlassScope provides
                        if (currentTabId == "quickpicks") app.n_zik.android.components.glass.GlassScope.Home
                        else app.n_zik.android.components.glass.GlassScope.Library,
                ) {
                val startupPlacement = if (firstTabPlaced || currentTabIndex != tabIndex) Modifier
                else Modifier.onGloballyPositioned { coordinates ->
                    if (coordinates.size.width > 0 && coordinates.size.height > 0) firstTabPlaced = true
                }
                Box(Modifier.fillMaxSize().then(startupPlacement)) {
                when (currentTabId) {
                    "quickpicks" -> HomeQuickPicks(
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
                            //searchRoute("")
                            navController.navigate(NavRoutes.search.name)
                        },
                        onSettingsClick = {
                            //settingsRoute()
                            navController.navigate(NavRoutes.settings.name)
                        }
                    )

                    "albums" -> HomeAlbums(
                        navController = navController,
                        topContentInsetProvider = topContentInset,
                        scrollContentInsetProvider = homeScrollInset,
                        onAlbumClick = {
                            //albumRoute(it.id)
                            navController.navigate(route = "${NavRoutes.album.name}/${it.id}")
                        },
                        onSearchClick = {
                            //searchRoute("")
                            navController.navigate(NavRoutes.search.name)
                        },
                        onSettingsClick = {
                            //settingsRoute()
                            navController.navigate(NavRoutes.settings.name)
                        }
                    )

                    "playlists" -> HomeLibrary(
                        navController = navController,
                        topContentInsetProvider = topContentInset,
                        scrollContentInsetProvider = homeScrollInset,
                        onPlaylistClick = {
                            //localPlaylistRoute(it.id)
                            navController.navigate(route = "${NavRoutes.localPlaylist.name}/${it.id}")
                        },
                        onSearchClick = {
                            //searchRoute("")
                            navController.navigate(NavRoutes.search.name)
                        },
                        onSettingsClick = {
                            //settingsRoute()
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



