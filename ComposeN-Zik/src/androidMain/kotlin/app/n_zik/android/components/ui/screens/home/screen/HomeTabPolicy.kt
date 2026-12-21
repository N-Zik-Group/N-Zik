package app.n_zik.android.components.ui.screens.home.screen

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import app.n_zik.android.components.dialog.settings.home.HomeTabsSettingsDialog
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.enums.navigation.HomeScreenTabs
import app.n_zik.android.core.settings.enableQuickPicksPageKey
import app.n_zik.android.core.settings.homeTabsOrderKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.rememberPreference

/** Sentinel passed as [HomeScreen.openTabFromShortcut] when a launcher shortcut requests the search screen instead of a home tab (see MainActivity). */
internal const val OPEN_SEARCH_SHORTCUT = -2

/** Returns null for non-tab indices including the search shortcut sentinel. */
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

/** Falls back to a real tab when a shortcut requests search. */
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

/** Guards against reopening search after the shortcut is consumed. */
internal fun shouldOpenSearchFromShortcut(openTabFromShortcut: Int, alreadyConsumed: Boolean): Boolean =
    openTabFromShortcut == OPEN_SEARCH_SHORTCUT && !alreadyConsumed

/** Distinguishes a tab shortcut from search and absent requests. */
internal fun shouldSwitchTabFromShortcut(openTabFromShortcut: Int): Boolean =
    openTabFromShortcut != -1 && openTabFromShortcut != OPEN_SEARCH_SHORTCUT

/** Avoid replaying a shortcut when the activity is restored. */
internal fun initialShortcutAction(action: String?, isRestoredInstance: Boolean): String? =
    if (isRestoredInstance) null else action

/** Filters configured tab order while preserving a usable home screen. */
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

/** Preserves tab identity across offline mode changes. */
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
