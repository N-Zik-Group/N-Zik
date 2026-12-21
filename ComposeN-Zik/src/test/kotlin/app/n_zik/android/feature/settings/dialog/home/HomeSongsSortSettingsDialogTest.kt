package app.n_zik.android.feature.settings.dialog.home

import android.app.Application
import android.content.Context
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

@RunWith(RobolectricTestRunner::class)

@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")

class HomeSongsSortSettingsDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    private val app: Context = ApplicationProvider.getApplicationContext()

    private fun content(block: @Composable () -> Unit) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                block()
            }
        }
    }

    @Test
    fun `every sort chip offers the custom order, only the downloaded chip excludes downloaded sorting`() {
        val ids = HomeSongsSortSettingsDialog.tabAvailableIds

        for (tab in listOf(
                BuiltInPlaylist.All, BuiltInPlaylist.Favorites, BuiltInPlaylist.Disliked,
                BuiltInPlaylist.Offline, BuiltInPlaylist.Downloaded, BuiltInPlaylist.History
            )) {
            assertTrue("\"Custom\" is offered on the $tab chip", "Custom" in (ids[tab] ?: emptyList()))
        }

        assertTrue("Downloaded" in (ids[BuiltInPlaylist.Offline] ?: emptyList()))
        assertEquals(
            setOf(BuiltInPlaylist.All, BuiltInPlaylist.Favorites, BuiltInPlaylist.Disliked, BuiltInPlaylist.History),
            ids.filterValues { "OnDevice" in it }.keys,
        )
        assertFalse("Downloaded" in (ids[BuiltInPlaylist.Downloaded] ?: emptyList()))
        assertTrue("Downloaded" in (ids[BuiltInPlaylist.All] ?: emptyList()))

        assertEquals(
            listOf("Today", "OneWeek", "OneMonth", "ThreeMonths", "SixMonths", "OneYear", "All"),
            ids[BuiltInPlaylist.Top],
        )
        assertEquals(
            listOf("Title", "DateAdded", "Artist", "Duration", "Album"),
            ids[BuiltInPlaylist.OnDevice],
        )
    }

    @Test
    fun `parseOrder keeps the saved order, drops the unknown options and appends the missing ones`() {
        val favorites = HomeSongsSortSettingsDialog.tabAvailableIds.getValue(BuiltInPlaylist.Favorites)

        assertEquals(favorites, HomeSongsSortSettingsDialog.parseOrder("", BuiltInPlaylist.Favorites))

        assertEquals(
            listOf("Custom", "Title") + (favorites - "Custom" - "Title"),
            HomeSongsSortSettingsDialog.parseOrder("""["Custom","Title"]""", BuiltInPlaylist.Favorites),
        )

        assertEquals(
            favorites,
            HomeSongsSortSettingsDialog.parseOrder("""["Gone","Title","Title"]""", BuiltInPlaylist.Favorites),
        )

        assertEquals(
            HomeSongsSortSettingsDialog.tabAvailableIds.getValue(BuiltInPlaylist.All),
            HomeSongsSortSettingsDialog.parseOrder("not a json array", BuiltInPlaylist.All),
        )
    }

    @Test
    fun `history gets independent controls and old orders gain only one history chip`() {
        val order = HomeSongsSettingsDialog.parseOrder("""["top","favorites","top","removed"]""")
        assertEquals(listOf("top", "favorites"), order.take(2))
        assertEquals(songsDefaultOrder.size, order.size)
        assertEquals(1, order.count { it == "history" })
        assertTrue(HomeSongsSettingsDialog.searchOptions().any { it.itemId == "history" })
        val sort = HomeSongsSortSettingsDialog.searchOptions().single { it.itemId == "history_DatePlayed" }
        val toolbar = HomeSongsToolbarSettingsDialog.searchOptions().single { it.itemId == "history_sort" }
        assertEquals(sort.tabIndex, toolbar.tabIndex)
        assertEquals(R.string.library_history_title, sort.sectionTitleRes)
        val smart = HomeSongsToolbarSettingsDialog.searchOptions().single { it.itemId == "history_smart_shuffle" }
        assertEquals(sort.tabIndex, smart.tabIndex)
        assertEquals(R.string.recommendations_action_smart_shuffle, smart.labelRes)
    }

    @Test
    fun `the dialog renders its tabs and first rows, and the favorites tab switch keeps them`() {
        content { HomeSongsSortSettingsDialog.DialogBody() }

        for (tab in listOf(
                BuiltInPlaylist.All, BuiltInPlaylist.Favorites, BuiltInPlaylist.Disliked,
                BuiltInPlaylist.Offline, BuiltInPlaylist.Downloaded, BuiltInPlaylist.History, BuiltInPlaylist.Top,
                BuiltInPlaylist.OnDevice
            )) {
            assertTrue(
                "the $tab tab is in the tree",
                composeRule.onAllNodesWithText(app.getString(tab.textId)).fetchSemanticsNodes().isNotEmpty(),
            )
        }

        composeRule.onNodeWithText(app.getString(R.string.library_sort_title)).assertIsDisplayed()

        composeRule.onNodeWithText(app.getString(BuiltInPlaylist.Favorites.textId)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(app.getString(R.string.library_sort_title)).assertIsDisplayed()
    }

}
