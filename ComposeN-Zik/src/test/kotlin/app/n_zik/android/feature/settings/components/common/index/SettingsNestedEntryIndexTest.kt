package app.n_zik.android.feature.settings.components.common.index

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.collection.LocalPlaylistSortSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSongsSortSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSongsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.buildHomeTabDefs
import app.n_zik.android.feature.settings.dialog.navigation.DockToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.navigation.buildShortcutDefs
import app.n_zik.android.app.navigation.dock.artistDockTabs
import app.n_zik.android.app.navigation.dock.searchDockTabs
import app.n_zik.android.app.navigation.dock.searchResultDockTabs
import app.n_zik.android.app.navigation.dock.statisticsDockTabs
import app.n_zik.android.feature.search.components.history.SearchHistoryPageDialog
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.settings.components.common.registry.categoryId
import app.n_zik.android.feature.settings.components.common.search.AllSettingsEntryTargets
import app.n_zik.android.feature.settings.components.common.search.locationDescription
import app.n_zik.android.feature.settings.components.common.search.parentCard
import app.n_zik.android.feature.settings.components.common.search.searchResultTitle
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries
import app.n_zik.android.data.settings.preferences

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SettingsNestedEntryIndexTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun nestedTargetsResolveRealDialogOpenersWithoutChangingPreferences() {
        val before = context.preferences.all.toMap()
        assertTrue(SettingsNestedEntryTargets.isNotEmpty())
        assertEquals(SettingsNestedEntryTargets.size, SettingsNestedEntryTargets.map { it.id }.toSet().size)
        val historyEntries = SettingsNestedEntryTargets.filter { it.nestedDestination?.openerId == "data.history.search_history_per_page" }
        assertEquals(SearchHistoryPageDialog.searchOptions().map { it.itemId }.toSet(),
            historyEntries.map { requireNotNull(it.nestedDestination).itemId }.toSet())
        val globalHistory = historyEntries.single { it.nestedDestination?.itemId == SearchHistoryStore.PAGE_SETTINGS_GLOBAL }
        assertEquals(SearchHistoryPageDialog, settingsNestedDialog(requireNotNull(globalHistory.nestedDestination).dialogId))
        assertFalse(AllSettingsEntryTargets.any { it.id == "ui.toolbar.history" })
        SettingsNestedEntryTargets.forEach { entry ->
            val destination = requireNotNull(entry.nestedDestination)
            val opener = AllSettingsEntryTargets.single { it.id == destination.openerId }
            assertNotNull(settingsNestedDialog(destination.dialogId))
            assertEquals(opener.parentCard(), entry.parentCard())
            assertTrue(entry.locationDescription(context).contains(context.getString(opener.labelRes)))
            assertTrue("Missing search result for ${entry.id}",
                searchSettingsEntries(context, context.getString(entry.labelRes)).contains(entry))
        }
        assertEquals(before, context.preferences.all)
    }

    @Test fun nestedCatalogUsesSourceAvailabilityAndExactCompoundRowIds() {
        val sort = HomeSongsSortSettingsDialog.searchOptions()
        assertTrue(sort.any { it.tabIndex == 1 && it.itemId == "favs_Custom" })
        val cachedSort = sort.single { it.itemId == "off_Downloaded" }
        assertEquals(R.string.library_cached_title, cachedSort.sectionTitleRes)
        assertEquals(R.string.library_sort_downloaded, cachedSort.labelRes)
        assertFalse(sort.any { it.itemId == "dl_Downloaded" })
        val toolbar = HomeSongsToolbarSettingsDialog.searchOptions()
        assertFalse(toolbar.any { it.itemId == "dev_download_all" })
        assertTrue(toolbar.any { it.itemId == "top_sort" && it.labelRes == R.string.statistics_title })
        val combined = LocalPlaylistSortSettingsDialog.searchOptions().single { it.itemId == "pl_ArtistAndAlbum" }
        assertEquals(R.string.library_sort_artist, combined.labelRes)
        assertEquals(R.string.library_sort_album, combined.secondLabelRes)
        val entry = SettingsNestedEntryTargets.single { it.nestedDestination?.itemId == combined.itemId }
        val label = context.getString(R.string.library_sort_two_criteria_format,
            context.getString(R.string.library_sort_artist), context.getString(R.string.library_sort_album))
        assertTrue(entry.searchResultTitle(context).endsWith(label))
        assertTrue(searchSettingsEntries(context, label).contains(entry))
        val shortcutEntries = SettingsNestedEntryTargets.filter { it.nestedDestination?.dialogId == "AppShortcutsSettingsDialog" }
        assertEquals(buildShortcutDefs().keys, shortcutEntries.map { requireNotNull(it.nestedDestination).itemId }.toSet())
        val homeEntries = SettingsNestedEntryTargets.filter { it.nestedDestination?.dialogId == "HomeTabsSettingsDialog" }
        assertEquals(buildHomeTabDefs().keys, homeEntries.map { requireNotNull(it.nestedDestination).itemId }.toSet())
        val dock = DockToolbarSettingsDialog.searchOptions().associate { it.itemId to it.labelRes }
        buildHomeTabDefs().values.forEach { definition ->
            assertEquals(definition.labelRes, dock.getValue(context.resources.getResourceEntryName(definition.iconRes)))
        }
    }

    @Test fun expandedDockOrderIndexesAllMultiTabScreensAndExcludesStandalonePages() {
        val homeIds = buildHomeTabDefs().values.map { context.resources.getResourceEntryName(it.iconRes) }
        val otherTabs = searchDockTabs + searchResultDockTabs + statisticsDockTabs + artistDockTabs
        otherTabs.forEach { assertEquals(it.id, context.resources.getResourceEntryName(it.iconRes)) }
        val actual = SettingsNestedEntryTargets.filter { it.nestedDestination?.dialogId == "DockToolbarSettingsDialog" }
        assertEquals((homeIds + otherTabs.map { it.id }).distinct(), actual.map { it.nestedDestination?.itemId })
        assertFalse(actual.any { it.labelRes == R.string.bridge_server })
        val video = context.getString(R.string.search_videos_title)
        assertTrue(searchSettingsEntries(context, video).any {
            it.nestedDestination?.dialogId == "DockToolbarSettingsDialog" && it.nestedDestination.itemId == "video"
        })
    }

    @Test fun playerTabsAndQueueToolbarTargetsOpenFromTheAppearanceActionBarCard() {
        listOf(
            Triple("appearance.player_action_bar.player_action_bar_buttons", "top.action.audioVideo", 0),
            Triple("appearance.player_action_bar.player_action_bar_buttons", "shuffle", 1),
            Triple("ui.toolbar.queue", "queue.select", 0),
        ).forEach { (openerId, itemId, tabIndex) ->
            val opener = AllSettingsEntryTargets.single { it.id == openerId }
            val option = SettingsNestedEntryTargets.single {
                it.nestedDestination?.openerId == openerId && it.nestedDestination.itemId == itemId
            }
            assertEquals(2, opener.tab)
            assertEquals(R.string.settings_section_player_action_bar_title, opener.cardTitleRes)
            assertEquals(opener.parentCard(), option.parentCard())
            assertEquals(tabIndex, option.nestedDestination?.tabIndex)
            assertTrue(searchSettingsEntries(context, context.getString(option.labelRes)).contains(option))
        }
    }

    @Test fun sharedQuickPicksOptionsKeepBothActualLocationsAndDistinctTargets() {
        val targets = SettingsNestedEntryTargets.filter { it.nestedDestination?.dialogId == "HomeSectionsSettingsDialog" }
        val groups = targets.groupBy { requireNotNull(it.nestedDestination).openerId }
        assertEquals(setOf("ui.home_tabs_settings.quick_picks", "ai.quick_picks.quick_picks_content"), groups.keys)
        assertEquals(groups.values.first().map { it.labelRes }, groups.values.last().map { it.labelRes })
        assertEquals(setOf("interface", "ai"), targets.map { it.parentCard().categoryId() }.toSet())
    }

    @Test fun topPlayerActionSearchFindsChoicesSharedWithTheBottomTab() {
        val query = context.getString(R.string.player_position_top_label) + " " +
            context.getString(R.string.settings_player_action_bar_download_visible_label)
        val results = searchSettingsEntries(context, query)
        assertTrue(results.any { it.nestedDestination?.itemId == "top.action.download" })
        assertFalse(results.any { it.nestedDestination?.itemId == "download" })
    }
}
