package app.n_zik.android.components.settings.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.R
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassContextArea
import app.n_zik.android.components.glass.policy.GlassScope
import app.n_zik.android.components.glass.policy.GlassStore
import app.n_zik.android.components.glass.policy.contextMode
import app.n_zik.android.components.glass.policy.mode
import app.n_zik.android.components.glass.policy.usesGlassContour
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.settings.common.search.searchSettingsEntries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GlassDestinationCatalogTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val preferences get() = context.getSharedPreferences("nzik_square_glass_v2", Context.MODE_PRIVATE)

    @Before fun clear() { preferences.edit().clear().commit() }

    @Test fun `every shared area and supported context has exactly one searchable settings row`() {
        val rows = GlassDestinationGroup.entries.flatMap(::glassDestinationRows)
        val expected = GlassArea.entries.map { GlassContextArea(GlassScope.Shared, it) } +
            GlassScope.entries.flatMap { scope -> scope.areas.map { GlassContextArea(scope, it) } }
        assertEquals(expected.toSet(), rows.map { GlassContextArea(it.scope, it.area) }.toSet())
        assertEquals(expected.size, rows.size)
        assertEquals(rows.size, rows.map { it.searchId }.toSet().size)
        rows.forEach { row ->
            assertEquals(row.title, glassSearchOption(row.searchId)?.target?.labelRes)
        }
    }

    @Test fun `title favorite search has its own playback destination`() {
        val row = glassDestinationRows(GlassDestinationGroup.Playback).single { it.scope == GlassScope.PlayerFavorite }
        assertEquals(R.string.glass_effect_role_player_favorite, row.title)
        assertEquals("destination.Playback", glassSearchOption(row.searchId)?.section)
        assertTrue(searchSettingsEntries(context, context.getString(row.title)).any { it.id == row.searchId })
        assertTrue(glassDestinationKeywordResources().contains(row.description))
    }

    @Test fun `both system panes are independent shared components with four modes and no default fill`() {
        val store = GlassStore(context)
        val areas = listOf(GlassArea.SystemStatusBar, GlassArea.SystemNavigationBar)
        for (area in areas) {
            val row = glassDestinationRows(GlassDestinationGroup.Shared).single { it.area == area }
            assertEquals("destination.Shared", glassSearchOption(row.searchId)?.section)
            assertTrue(searchSettingsEntries(context, context.getString(row.title)).any { it.id == row.searchId })
            assertEquals(GlassAreaMode.Disabled, store.read().mode(area))
            for (mode in GlassAreaMode.entries) {
                store.setAreaMode(area, mode)
                assertEquals(mode, store.read().mode(area))
                assertEquals(GlassAreaMode.Disabled, store.read().mode(areas.single { it != area }))
                assertEquals(GlassAreaMode.GlassAndContour, store.read().mode(GlassArea.Header))
            }
            store.reset()
            assertEquals(GlassAreaMode.Disabled, store.read().mode(area))
        }
    }

    @Test fun `indicator selectors resolve independently in search and reset to their defaults`() {
        val rows = glassDestinationRows(GlassDestinationGroup.Shared).filter { it.area in listOf(GlassArea.LoadingIndicators, GlassArea.PullToRefresh) }
        val loading = GlassArea.LoadingIndicators
        val refresh = GlassArea.PullToRefresh
        assertEquals(listOf(loading, refresh), rows.map { it.area })
        assertFalse(loading.preferenceKey == refresh.preferenceKey)
        rows.forEach { row ->
            assertEquals("destination.Shared", glassSearchOption(row.searchId)?.section)
            assertTrue(searchSettingsEntries(context, context.getString(row.title)).any { it.id == row.searchId })
        }

        val store = GlassStore(context)
        store.setAreaMode(loading, GlassAreaMode.ContourOnly)
        store.setAreaMode(refresh, GlassAreaMode.GlassOnly)
        val saved = GlassStore(context).read()
        assertTrue(saved.usesGlassContour(loading))
        assertFalse(saved.usesGlassMaterial(loading))
        assertFalse(saved.usesGlassContour(refresh))
        assertTrue(saved.usesGlassMaterial(refresh))
        assertFalse(saved.copy(enabled = false).usesGlassContour(loading))
        assertFalse(saved.copy(enabled = false).usesGlassMaterial(refresh))

        store.reset()
        val reset = GlassStore(context).read()
        assertEquals(GlassAreaMode.GlassAndContour, reset.mode(loading))
        assertEquals(GlassAreaMode.GlassAndContour, reset.mode(refresh))
        assertFalse(preferences.contains(loading.preferenceKey))
        assertFalse(preferences.contains(refresh.preferenceKey))
    }

    @Test fun `title favorite override persists independently and reset restores inherited actions`() {
        val store = GlassStore(context)
        store.setAreaMode(GlassArea.ActionButtons, GlassAreaMode.ContourOnly)
        store.setContextMode(GlassScope.PlayerHeader, GlassArea.ActionButtons, GlassAreaMode.GlassOnly)
        store.setContextMode(GlassScope.PlayerTransport, GlassArea.ActionButtons, GlassAreaMode.Disabled)
        GlassAreaMode.entries.forEach { mode ->
            store.setContextMode(GlassScope.PlayerFavorite, GlassArea.ActionButtons, mode)
            val reloaded = GlassStore(context).read()
            assertEquals(mode, reloaded.contextMode(GlassScope.PlayerFavorite, GlassArea.ActionButtons))
            assertEquals(GlassAreaMode.GlassOnly, reloaded.contextMode(GlassScope.PlayerHeader, GlassArea.ActionButtons))
            assertEquals(GlassAreaMode.Disabled, reloaded.contextMode(GlassScope.PlayerTransport, GlassArea.ActionButtons))
            assertEquals(GlassAreaMode.ContourOnly, reloaded.contextMode(GlassScope.PlayerInformation, GlassArea.ActionButtons))
        }
        store.setContextMode(GlassScope.PlayerFavorite, GlassArea.ActionButtons, null)
        assertEquals(GlassAreaMode.ContourOnly, store.read().contextMode(GlassScope.PlayerFavorite, GlassArea.ActionButtons))
        assertFalse(preferences.contains(GlassContextArea(GlassScope.PlayerFavorite, GlassArea.ActionButtons).preferenceKey))
        store.setContextMode(GlassScope.PlayerFavorite, GlassArea.ActionButtons, GlassAreaMode.Disabled)
        store.reset()
        assertTrue(store.read().contextModes.isEmpty())
    }
}
