package app.n_zik.android.feature.settings.components.ui

import java.time.Duration
import java.util.Locale
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEditable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.n_zik.android.Dependencies
import app.n_zik.android.feature.settings.components.common.navigation.scrollToSettingsCard
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.RestartAppDialog
import app.n_zik.android.feature.settings.dialog.home.HomeTabsSettingsDialog
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsSearchMessage
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.design.theme.DynamicAppearanceOwner
import app.n_zik.android.design.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.design.layout.InterfaceLayoutDirection
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.dynamicColorPaletteOf
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.hideStatusBarKey
import app.n_zik.android.data.settings.rightToLeftInterfaceKey
import app.n_zik.android.data.profiles.preferences.setActiveProfile

/** Behavioral wiring for the migrated Interface page, using semantic selectors. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class UiSettingsWiringTest {
    @get:Rule val composeRule = createComposeRule()
    private val searchMessages = mutableListOf<String>()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )
    private val cardIds = listOf("interface", "floating-dock", "theme", "font", "swipe", "home-tabs", "burger", "toolbars", "sort-menus", "reset")

    @Before fun setUp() {
        searchMessages.clear()
        setActiveProfile("default", context)
        listOf("preferences", "app_settings").forEach {
            context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        HomeTabsSettingsDialog.hideDialog()
    }

    @After fun tearDown() {
        HomeTabsSettingsDialog.hideDialog()
        // The real dismiss action terminates the process; reset only the singleton test state.
        RestartAppDialog.isActive = false
    }

    private fun show(focus: String = "", appearanceProvider: () -> Appearance = { appearance }) {
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearanceProvider(), LocalSettingsSearchMessage provides { searchMessages += it }) {
                UiSettings(navController = mockk(relaxed = true), focus = focus)
            }
        }
        if (composeRule.mainClock.autoAdvance) composeRule.waitForIdle()
    }

    @Test fun sortMenusMatchTheLocalizedCardAndLocalPlaylistTitles() {
        val french = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.FRENCH) },
        )
        val query = mutableStateOf(TextFieldValue(french.getString(R.string.library_sort_menu)))
        composeRule.setContent {
            CompositionLocalProvider(LocalContext provides french, LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    UiSortMenusCard(Search(initialVisible = true, inputState = query))
                }
            }
        }
        val local = french.getString(R.string.settings_local_playlist_title)
        val playlists = french.getString(R.string.library_playlists_title)
        composeRule.onNodeWithText(local).assertExists()
        composeRule.onNodeWithText(playlists).assertExists()
        composeRule.runOnIdle { query.value = TextFieldValue(local) }
        composeRule.onNodeWithText(local).assertExists()
        composeRule.onNodeWithText(playlists).assertDoesNotExist()
    }

    @Test fun fontSettingsMatchTheirGroupHeadingAndFilterByRowDescription() {
        val query = mutableStateOf(TextFieldValue(context.getString(R.string.settings_group_app_typography)))
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    UiFontCard(Search(initialVisible = true, inputState = query))
                }
            }
        }
        val systemFont = context.getString(R.string.settings_font_use_system_label)
        val padding = context.getString(R.string.settings_font_include_padding_label)
        composeRule.onNodeWithText(systemFont).assertExists()
        composeRule.onNodeWithText(padding).assertExists()
        composeRule.runOnIdle {
            query.value = TextFieldValue(context.getString(R.string.settings_font_use_system_description))
        }
        composeRule.onNodeWithText(systemFont).assertExists()
        composeRule.onNodeWithText(padding).assertDoesNotExist()
        composeRule.runOnIdle { query.value = TextFieldValue(FontType.Rubik.name) }
        composeRule.onNodeWithText(context.getString(R.string.interface_font_type_description)).assertExists()
        composeRule.onNodeWithText(systemFont).assertDoesNotExist()
    }

    @Test fun restoredScrollCanTargetACardAboveTheViewport() {
        var cardTop by mutableStateOf(Float.NaN)
        val state = androidx.compose.foundation.ScrollState(240)
        composeRule.setContent {
            LaunchedEffect(state) { state.scrollToSettingsCard({ 20f }) { cardTop } }
        }
        composeRule.runOnIdle {
            assertEquals(240, state.value)
            cardTop = -100f
        }
        composeRule.runOnIdle { assertEquals(120, state.value) }
    }

    @Test fun matchingHomeTabsHeadingShowsEveryActionAndRowSearchStillFilters() {
        val query = mutableStateOf(TextFieldValue(context.getString(R.string.home_tabs_settings)))
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance, LocalSettingsSearchMessage provides { searchMessages += it }) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    UiHomeTabsCard(Search(initialVisible = true, inputState = query))
                }
            }
        }
        val titles = listOf(R.string.home_title, R.string.library_songs_title, R.string.library_artists_title,
            R.string.library_albums_title, R.string.library_playlists_title)
        titles.forEach { composeRule.onNodeWithText(context.getString(it)).assertExists() }
        val songs = context.getString(R.string.library_songs_title)
        composeRule.runOnIdle { query.value = TextFieldValue(songs) }
        composeRule.onNodeWithText(songs).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.library_albums_title)).assertDoesNotExist()
    }

    @Test fun selectedContentDoesNotNestThePageShell() {
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance, LocalSettingsSearchMessage provides { searchMessages += it }) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    UiSettingsContent(
                        search = Search(initialVisible = true),
                        navController = mockk(relaxed = true),
                        selectedCards = setOf(R.string.home_tabs_settings),
                        cardModifier = { Modifier.testTag("ui.selected") },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ui.selected").assertExists()
        composeRule.onAllNodes(isEditable()).assertCountEquals(0)
        composeRule.onNodeWithTag("ui.card.home-tabs", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("ui.card.theme", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("ui.card.reset", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun interfaceDirectionOverridesLocaleAndUpdatesLive() {
        val preferences = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                InterfaceLayoutDirection { BasicText(LocalLayoutDirection.current.name) }
            }
        }

        composeRule.onNodeWithText("Ltr").assertIsDisplayed()
        composeRule.runOnIdle { preferences.edit().putBoolean(rightToLeftInterfaceKey, true).apply() }
        composeRule.onNodeWithText("Rtl").assertIsDisplayed()
        composeRule.runOnIdle { preferences.edit().putBoolean(rightToLeftInterfaceKey, false).apply() }
        composeRule.onNodeWithText("Ltr").assertIsDisplayed()
    }

    @Test fun `unfiltered cards retain order and opening writes no preferences`() {
        show()
        val cards = composeRule.onAllNodes(SemanticsMatcher("Interface card") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("ui.card.") == true
        }, useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(cardIds.map { "ui.card.$it" }, cards.map { it.config[SemanticsProperties.TestTag] })
        assertTrue("Cards must retain their vertical display order", cards.zipWithNext().all { (first, second) ->
            first.positionInRoot.y < second.positionInRoot.y
        })
        assertTrue(context.getSharedPreferences("preferences", Context.MODE_PRIVATE).all.isEmpty())
        assertTrue(context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).all.isEmpty())
    }

    @Test fun `history records only explicit submission on the Interface page`() {
        show()
        val query = context.getString(R.string.settings_home_default_page_label)
        val preferences = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        composeRule.onNode(isEditable()).performTextInput(query)
        composeRule.waitForIdle()
        assertTrue(SearchHistoryStore.all(preferences, SearchHistoryStore.PAGE_SETTINGS_UI).isEmpty())
        composeRule.onNode(isEditable()).performImeAction()
        composeRule.waitForIdle()
        assertEquals(listOf(query), SearchHistoryStore.all(preferences, SearchHistoryStore.PAGE_SETTINGS_UI))
        assertTrue(SearchHistoryStore.all(preferences, SearchHistoryStore.PAGE_SETTINGS_GENERAL).isEmpty())
    }

    @Test fun `inner search term displays its actual control`() {
        show()
        composeRule.onNode(isEditable()).performTextInput(context.getString(R.string.settings_home_default_page_label))
        composeRule.waitForIdle()
        composeRule.onNode(hasText(context.getString(R.string.settings_home_default_page_label)) and !isEditable()).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("ui.card.interface", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("ui.card.theme", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun `page search by layout direction description exposes the actual switch`() {
        show()
        val title = context.getString(R.string.settings_interface_right_to_left_label)
        val description = context.getString(R.string.settings_interface_right_to_left_description)
        composeRule.onNode(isEditable()).performTextInput(description)
        composeRule.waitForIdle()
        composeRule.onNode(hasText(title) and !isEditable()).performScrollTo().assertIsDisplayed().performClick()
        composeRule.runOnIdle {
            assertTrue(context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
                .getBoolean(rightToLeftInterfaceKey, false))
        }
    }

    @Test fun `dynamic brightness switch is searchable defaults off and updates live appearance`() {
        val preferences = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        val title = context.getString(R.string.settings_theme_keep_dark_mode_label)
        val description = context.getString(R.string.settings_theme_keep_dark_mode_description)
        val raw = dynamicColorPaletteOf(Color(0xffaaaaaa), false)
        var liveAppearance by mutableStateOf(appearance.copy(colorPalette = raw))
        var systemBarsDark = false
        var loads = 0
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val owner = DynamicAppearanceOwner(
            preferences, scope, { true }, { _, _ -> loads++; raw },
            { liveAppearance }, { next, _ -> liveAppearance = next },
            { systemBarsDark = it }, {}, Dispatchers.Unconfined,
        )
        owner.start()
        owner.refresh("current-cover")
        try {
            show(appearanceProvider = { liveAppearance })
            composeRule.onNode(isEditable()).performTextInput(title)
            composeRule.waitForIdle()
            assertFalse(preferences.getBoolean(dynamicThemeRespectBrightnessKey, false))
            composeRule.onNode(hasText(title) and !isEditable()).performScrollTo().performClick()
            composeRule.waitForIdle()
            assertTrue(preferences.getBoolean(dynamicThemeRespectBrightnessKey, false))
            assertTrue(liveAppearance.colorPalette.isDark)
            assertEquals(liveAppearance.colorPalette.text, liveAppearance.typography.s.color)
            assertTrue(systemBarsDark)
            composeRule.onNode(hasText(title) and !isEditable()).performClick()
            composeRule.waitForIdle()
            assertEquals(raw, liveAppearance.colorPalette)
            assertEquals(raw.text, liveAppearance.typography.s.color)
            assertFalse(systemBarsDark)
            assertEquals(1, loads)
            composeRule.onNode(isEditable()).performTextReplacement(description)
            composeRule.waitForIdle()
            composeRule.onNode(hasText(title) and !isEditable()).performScrollTo().assertIsDisplayed()

            composeRule.runOnIdle { preferences.edit().putString(colorPaletteNameKey, "Default").commit() }
            composeRule.waitForIdle()
            composeRule.onNode(hasText(title) and !isEditable()).assertDoesNotExist()
        } finally {
            owner.close()
            scope.cancel()
        }
    }

    @Test fun `black palettes hide the theme mode entry until a configurable palette returns`() {
        val preferences = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        val modeDescription = context.getString(R.string.theme_mode_description)
        show()
        composeRule.onNodeWithText(modeDescription).assertExists()

        for (palette in listOf("PureBlack", "ModernBlack")) {
            composeRule.runOnIdle { preferences.edit().putString(colorPaletteNameKey, palette).commit() }
            composeRule.waitForIdle()
            composeRule.onNodeWithText(modeDescription).assertDoesNotExist()
        }

        composeRule.runOnIdle { preferences.edit().putString(colorPaletteNameKey, "Default").commit() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(modeDescription).assertExists()
    }

    @Test fun `unknown query shows empty state and clearing restores cards`() {
        show()
        composeRule.onNode(isEditable()).performTextInput("zzzz-no-such-setting")
        composeRule.waitForIdle()
        repeat(4) {
            composeRule.mainClock.advanceTimeBy(250)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
        }
        composeRule.onNodeWithTag("search_no_results_text").assertDoesNotExist()
        assertTrue(searchMessages.contains(context.getString(R.string.search_no_results_message)))
        composeRule.onNodeWithTag("ui.card.theme", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNode(isEditable()).performTextReplacement("")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ui.card.theme", useUnmergedTree = true).assertExists()
    }

    private fun settleDialogFrames() {
        repeat(30) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
    }

    @Test fun `singleton dialog remains single outside filtered cards and dismisses`() {
        composeRule.mainClock.autoAdvance = false
        show()
        settleDialogFrames()
        composeRule.onNode(isEditable()).performTextInput("zzzz-no-such-setting")
        settleDialogFrames()
        composeRule.runOnIdle { HomeTabsSettingsDialog.showDialog() }
        settleDialogFrames()
        composeRule.onAllNodes(isDialog()).assertCountEquals(1)
        composeRule.runOnIdle { HomeTabsSettingsDialog.showDialog() }
        settleDialogFrames()
        composeRule.onAllNodes(isDialog()).assertCountEquals(1)
        composeRule.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
        settleDialogFrames()
        composeRule.onAllNodes(isDialog()).assertCountEquals(0)
    }

    @Test fun `burger deep link makes customization control visible`() {
        composeRule.mainClock.autoAdvance = false
        show("burger")
        val deadline = System.currentTimeMillis() + 30_000
        var visible = false
        while (System.currentTimeMillis() < deadline && !visible) {
            composeRule.mainClock.advanceTimeBy(250)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            visible = runCatching {
                composeRule.onNodeWithText(context.getString(R.string.settings_navigation_menu_customization_description)).assertIsDisplayed()
            }.isSuccess
        }
        assertTrue("Burger customization control must be visible after the measured focus scroll", visible)
    }

    @Test fun `retired presentation selectors are absent and player preferences remain unchanged`() {
        val preferences = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        val stored = mapOf(
            "playerType" to "Modern",
            "playerTimelineType" to "AudioWaves",
            "playerPlayButtonType" to "Disabled",
        )
        preferences.edit().apply {
            stored.forEach { (key, value) -> putString(key, value) }
            putBoolean(glassEnabledKey, true)
        }.commit()

        show()

        composeRule.onNodeWithText("ViMusic").assertDoesNotExist()
        composeRule.onNodeWithTag("settings.target.ui.theme.interface_in_use", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("settings.target.ui.user_interface.message_type", useUnmergedTree = true).assertDoesNotExist()
        assertEquals(stored + mapOf(glassEnabledKey to true), preferences.all)
    }

    @Test fun `reset action is not repeated by recomposition`() {
        show()
        composeRule.onNodeWithText(context.getString(R.string.settings_restore_default_settings)).performScrollTo().performClick()
        composeRule.waitForIdle()
        val preferences = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        composeRule.runOnIdle { preferences.edit().putBoolean(hideStatusBarKey, true).commit() }
        composeRule.onNode(isEditable()).performTextReplacement(context.getString(R.string.settings_use_font_type))
        composeRule.waitForIdle()
        assertTrue(preferences.getBoolean(hideStatusBarKey, false))
    }
    @Test fun statusBarControlBelongsToInterfaceAndKeepsItsPreference() {
        val selected = androidx.compose.runtime.mutableStateOf(setOf(R.string.settings_use_font_type))
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance, LocalSettingsSearchMessage provides { searchMessages += it }) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    UiSettingsContent(
                        search = Search(initialVisible = false),
                        navController = mockk(relaxed = true),
                        selectedCards = selected.value,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.settings_interface_hide_status_bar_label)).assertDoesNotExist()
        composeRule.runOnIdle { selected.value = setOf(R.string.settings_interface_title) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.settings_interface_hide_status_bar_label))
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
            .getBoolean(hideStatusBarKey, false))
    }

}
