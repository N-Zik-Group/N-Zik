package app.n_zik.android.components.ui.screens.home.screen

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import app.n_zik.android.components.dialog.settings.HomeTabsSettingsDialog
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.enums.HomeScreenTabs
import app.n_zik.android.utils.enableQuickPicksPageKey
import app.n_zik.android.utils.homeTabsOrderKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.rememberPreference

/** Sentinel passed as [HomeScreen.openTabFromShortcut] when a launcher shortcut requests the search screen instead of a home tab (see MainActivity). */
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

internal fun defaultHomePageChoices(context: Context): List<HomeScreenTabs> {
    val (order, enabled) = HomeTabsSettingsDialog.loadPrefs(context.preferences)
    val tabs = order.zip(enabled).toMap()
    return defaultHomePageChoices(activeHomeTabIds(
        order,
        quickPicks = tabs.getValue("quickpicks"),
        songs = tabs.getValue("songs"),
        artists = tabs.getValue("artists"),
        albums = tabs.getValue("albums"),
        playlists = tabs.getValue("playlists"),
        offlineMode = OfflineMode.enabled(context),
    ))
}

@Composable
internal fun rememberDefaultHomePageChoices(): List<HomeScreenTabs> {
    val homeOrder by rememberPreference(homeTabsOrderKey, "")
    val quickPicks by rememberPreference(enableQuickPicksPageKey, true)
    val songs by rememberPreference("hometab_songs_enabled", true)
    val artists by rememberPreference("hometab_artists_enabled", true)
    val albums by rememberPreference("hometab_albums_enabled", true)
    val playlists by rememberPreference("hometab_playlists_enabled", true)
    val offline by OfflineMode.rememberEnabled()
    return remember(homeOrder, quickPicks, songs, artists, albums, playlists, offline) {
        val order = HomeTabsSettingsDialog.parseOrder(homeOrder)
        defaultHomePageChoices(activeHomeTabIds(order, quickPicks, songs, artists, albums, playlists, offline))
    }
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
 * restored quickpicks shifts every later tab by one, so the same remap applies),
 * returning the target index only when it differs from [tabIndex], or null when the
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
