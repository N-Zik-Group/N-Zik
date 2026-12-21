package app.n_zik.android.components.dialog.settings.navigation

import android.app.Application
import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.components.dialog.settings.home.HomeTabsSettingsDialog
import app.n_zik.android.components.dialog.settings.home.buildHomeTabDefs
import app.n_zik.android.components.dialog.settings.home.defaultHomeTabsOrder
import app.n_zik.android.components.dialog.settings.player.MiniPlayerButtonsSettingsDialog
import app.n_zik.android.components.navigation.dock.DockToolbarPreferences
import app.n_zik.android.components.navigation.dock.DockToolbarTab
import app.n_zik.android.components.navigation.dock.artistDockTabs
import app.n_zik.android.components.navigation.dock.searchDockTabs
import app.n_zik.android.components.navigation.dock.searchResultDockTabs
import app.n_zik.android.components.navigation.dock.statisticsDockTabs
import app.n_zik.android.enums.appearance.FontType
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf
import app.n_zik.android.core.settings.miniPlayerButtonOrderKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.profiles.setActiveProfile
import app.n_zik.android.core.settings.showMiniPlayerPlayPauseKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h800dp")
class DockToolbarSettingsDialogTest {
    @Test
    fun `home order keeps the first occurrence of known tabs and restores missing defaults`() {
        assertEquals(listOf("albums", "songs", "quickpicks", "artists", "playlists"),
            HomeTabsSettingsDialog.parseOrder("""["albums","songs","albums","obsolete"]"""))
    }

    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var customOrder: String

    @Before fun setUp() {
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        setActiveProfile("dock-toolbar-test", context)
        context.preferences.edit().clear().commit()
        customOrder = DockToolbarPreferences.serializeOrder(buildHomeTabDefs().values.map {
            context.resources.getResourceEntryName(it.iconRes)
        }.reversed())
        context.preferences.edit()
            .putString(DockToolbarPreferences.orderKey, customOrder)
            .putString(miniPlayerButtonOrderKey, "expanded-sentinel")
            .putBoolean(showMiniPlayerPlayPauseKey, false).commit()
        DockToolbarSettingsDialog.hideDialog()
        MiniPlayerButtonsSettingsDialog.hideDialog()
    }

    @After fun tearDown() {
        DockToolbarSettingsDialog.hideDialog()
        MiniPlayerButtonsSettingsDialog.hideDialog()
        context.preferences.edit().clear().commit()
        setActiveProfile("default", context)
        unmockkAll()
    }

    @Test fun `reset and apply clears only toolbar order while normal mini actions remain unchanged`() {
        showDialog()
        compose.onNodeWithText(context.getString(R.string.common_action_reset)).performClick()
        assertEquals(customOrder, context.preferences.getString(DockToolbarPreferences.orderKey, null))
        compose.onNodeWithText(context.getString(R.string.common_action_apply)).performClick()
        assertFalse(context.preferences.contains(DockToolbarPreferences.orderKey))
        assertOtherMiniPreferencesUnchanged()
    }

    @Test fun `reset then cancel keeps stored toolbar order and normal mini actions unchanged`() {
        showDialog()
        compose.onNodeWithText(context.getString(R.string.common_action_reset)).performClick()
        compose.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
        assertEquals(customOrder, context.preferences.getString(DockToolbarPreferences.orderKey, null))
        assertOtherMiniPreferencesUnchanged()
    }

    @Test fun `moving a statistics period from defaults preserves every other dock tab order`() {
        val homeTabs = defaultHomeTabsOrder.map(buildHomeTabDefs()::getValue).map {
            context.resources.getResourceEntryName(it.iconRes)
        }
        val otherOrders = listOf(homeTabs) + listOf(searchDockTabs, searchResultDockTabs, artistDockTabs).map { tabs ->
            tabs.map(DockToolbarTab::id)
        }
        val statisticsOrder = statisticsDockTabs.map(DockToolbarTab::id)
        val order = DockToolbarSettingsDialog.defaultOrder
        assertEquals((otherOrders.flatten() + statisticsOrder).toSet(), order.toSet())
        val defaults = DockToolbarPreferences.serializeOrder(order)
        (otherOrders + listOf(statisticsOrder)).forEach { nativeOrder ->
            assertEquals(nativeOrder, DockToolbarPreferences.orderedIds(nativeOrder, defaults))
        }

        val reordered = order.toMutableList().apply {
            val todayIndex = indexOf("stat_today")
            add(todayIndex, removeAt(indexOf("stat_week")))
        }
        val saved = DockToolbarPreferences.serializeOrder(reordered)
        otherOrders.forEach { nativeOrder ->
            assertEquals(nativeOrder, DockToolbarPreferences.orderedIds(nativeOrder, saved))
        }
        assertEquals(
            listOf("stat_week", "stat_today") + statisticsOrder.drop(2),
            DockToolbarPreferences.orderedIds(statisticsOrder, saved),
        )
    }

    @Test fun `mini action settings expose the normal controls without separate compact selectors`() {
        showDialog(miniActions = true)
        compose.onNodeWithText(context.getString(R.string.player_action_previous)).assertExists()
        compose.onNodeWithText(context.getString(R.string.player_mini_button_play_pause)).assertExists()
        compose.onNodeWithText(context.getString(R.string.player_action_next)).assertExists()
        compose.onNodeWithText(context.getString(R.string.settings_dock_compact_first_action_label)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.settings_dock_compact_second_action_label)).assertDoesNotExist()
    }

    private fun assertOtherMiniPreferencesUnchanged() {
        assertEquals("expanded-sentinel", context.preferences.getString(miniPlayerButtonOrderKey, null))
        assertFalse(context.preferences.getBoolean(showMiniPlayerPlayPauseKey, true))
    }

    private fun showDialog(miniActions: Boolean = false) {
        val shape = RoundedCornerShape(20.dp)
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        )
        if (miniActions) MiniPlayerButtonsSettingsDialog.showDialog()
        else DockToolbarSettingsDialog.showDialog()
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                if (miniActions) MiniPlayerButtonsSettingsDialog.Render()
                else DockToolbarSettingsDialog.Render()
            }
        }
        compose.waitForIdle()
    }
}
