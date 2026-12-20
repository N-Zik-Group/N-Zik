package app.n_zik.android.components.settings.ai

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.components.dialog.settings.home.buildSectionDefs
import app.n_zik.android.components.settings.common.registry.SettingsCards
import app.n_zik.android.components.settings.common.search.AllSettingsEntryTargets
import app.n_zik.android.components.ui.screens.home.shortcuts.HOME_SHORTCUTS_KEY
import app.n_zik.android.enums.LocalRecommandationsNumber
import app.n_zik.android.enums.MaxStatisticsItems
import app.n_zik.android.enums.MaxTopPlaylistItems
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.enums.RecommendationsNumber
import app.n_zik.android.utils.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.utils.MaxTopPlaylistItemsKey
import app.n_zik.android.utils.enableQuickPicksPageKey
import app.n_zik.android.utils.maxStatisticsItemsCustomValueKey
import app.n_zik.android.utils.maxStatisticsItemsKey
import app.n_zik.android.utils.playEventsTypeKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.quickPicksSectionOrderKey
import app.n_zik.android.utils.recommendationsNumberKey
import app.n_zik.android.utils.setActiveProfile
import app.n_zik.android.utils.showChartsKey
import app.n_zik.android.utils.showMonthlyPlaylistInQuickPicksKey
import app.n_zik.android.utils.showMoodsAndGenresKey
import app.n_zik.android.utils.showMyTopPlaylistKey
import app.n_zik.android.utils.showNewAlbumsArtistsKey
import app.n_zik.android.utils.showNewAlbumsKey
import app.n_zik.android.utils.showPlaylistMightLikeKey
import app.n_zik.android.utils.showRelatedAlbumsKey
import app.n_zik.android.utils.showSimilarArtistsKey
import app.n_zik.android.utils.showStatsListeningTimeKey
import app.n_zik.android.utils.showTipsKey

/** Pins defaults for the AI page and the Quick Picks content it resets. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AiSettingsPreferencesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val expected = mapOf<String, Any>(
        playEventsTypeKey to PlayEventsType.MostPlayed.name,
        showTipsKey to true,
        showRelatedAlbumsKey to true,
        showSimilarArtistsKey to true,
        showNewAlbumsArtistsKey to true,
        showNewAlbumsKey to true,
        showPlaylistMightLikeKey to true,
        showMoodsAndGenresKey to true,
        showMonthlyPlaylistInQuickPicksKey to true,
        showChartsKey to true,
        enableQuickPicksPageKey to true,
        "LocalRecommandationsNumber" to LocalRecommandationsNumber.SixQ.name,
        recommendationsNumberKey to RecommendationsNumber.Adaptive.name,
        showMyTopPlaylistKey to true,
        showStatsListeningTimeKey to true,
        maxStatisticsItemsKey to MaxStatisticsItems.`10`.name,
        maxStatisticsItemsCustomValueKey to 10,
        MaxTopPlaylistItemsKey to MaxTopPlaylistItems.`10`.name,
        MaxTopPlaylistItemsCustomValueKey to 10,
    )

    @Before fun setUp() {
        setActiveProfile("ai-test", context)
        context.preferences.edit().clear().commit()
        context.getSharedPreferences("preferences", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After fun tearDown() { setActiveProfile("default", context) }

    @Test fun `custom item limit accepts up to nine digits and rejects invalid input`() {
        listOf("0", "1", "000000010", "999999999", "١٢").forEach {
            assertTrue(it, isValidCustomItemLimit(it))
        }
        listOf("", " ", "abc", "-1", "+1", "1.5", "1000000000").forEach {
            assertFalse(it, isValidCustomItemLimit(it))
        }
    }

    @Test fun `reset preserves baseline values and unrelated profile settings`() {
        val sections = buildSectionDefs()
        val editor = context.preferences.edit()
            .putString("sentinel", "keep")
            .putString(HOME_SHORTCUTS_KEY, "manual")
            .putString(quickPicksSectionOrderKey, "[\"charts\"]")
        sections.values.forEach { section -> editor.putBoolean(section.preferenceKey, !section.defaultValue) }
        editor.commit()
        val other = context.getSharedPreferences("preferences_other", Context.MODE_PRIVATE)
        other.edit().clear().putString("sentinel", "other").commit()
        applyAiDefaults(context)
        val values = context.preferences.all
        val order = JSONArray(values[quickPicksSectionOrderKey] as String)
        val orderedSections = List(order.length(), order::getString)
        assertEquals(sections.keys, orderedSections.toSet())
        assertEquals(sections.size, orderedSections.size)
        assertEquals(listOf("quick_access", "tips", "history"), orderedSections.take(3))
        assertEquals("charts", orderedSections.last())
        val quickPicksDefaults = sections.values.associate { it.preferenceKey to it.defaultValue }
        assertEquals(expected + quickPicksDefaults + mapOf("sentinel" to "keep"), values - quickPicksSectionOrderKey)
        assertEquals(mapOf("sentinel" to "other"), other.all)
        context.preferences.edit().putBoolean(showTipsKey, false).commit()
        assertTrue(!context.preferences.getBoolean(showTipsKey, true))
    }

    @Test fun `ai settings resolve registered cards and destinations`() {
        val cards = SettingsCards.filter { it.tab == 3 }
        assertEquals(8, cards.size)
        assertEquals(R.string.rewind_settings_title, cards.single { it.focusId == "rewind" }.titleRes)
        assertEquals(R.string.statistics_title, cards.single { it.focusId == "statistics" }.titleRes)
        val refresh = AllSettingsEntryTargets.single { it.id == "ai.tab_data.reset_quick_picks" }
        assertEquals(R.string.settings_section_quick_picks_refresh_title, refresh.cardTitleRes)
    }
}
