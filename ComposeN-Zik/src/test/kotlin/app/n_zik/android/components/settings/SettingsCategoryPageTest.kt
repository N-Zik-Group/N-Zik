package app.n_zik.android.components.settings

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.n_zik.android.LocalPlayerAwareWindowInsets
import android.Manifest
import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.navigation.NavController
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.DataStoreUtils
import app.n_zik.android.utils.isSwipeToActionEnabledKey
import app.n_zik.android.utils.loudnessBaseGainKey
import app.n_zik.android.utils.showthumbnailKey
import app.n_zik.android.utils.volumeNormalizationKey
import app.n_zik.android.R
import app.n_zik.android.components.settings.common.settingsCardTargetId
import app.n_zik.android.components.settings.common.SettingsCategoryPage
import app.n_zik.android.components.settings.common.RewindMasterSettingsTarget
import app.n_zik.android.components.settings.common.RewindNotificationSectionTarget
import app.n_zik.android.components.settings.common.SettingsTargetHighlighted
import app.n_zik.android.components.settings.common.LocalSettingsSearchMessage
import app.n_zik.android.components.settings.common.SettingsGlobalPage
import app.n_zik.android.components.settings.common.SettingsCards
import app.n_zik.android.components.settings.common.cardsForCategory
import app.n_zik.android.components.settings.common.categoryId
import app.n_zik.android.components.settings.common.searchSettingsEntries
import app.n_zik.android.components.settings.common.parentCard
import app.n_zik.android.components.settings.common.AllSettingsEntryTargets
import app.n_zik.android.components.settings.common.locationDescription
import app.n_zik.android.components.settings.general.GeneralAudioEffectsCard
import androidx.compose.ui.Modifier
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.text.NumberFormat

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class SettingsCategoryPageTest {
    private val settingsCategoryScrollScenarios by lazy {
        SettingsCategoryScrollScenarios(
            composeRule,
            context,
            appearance,
        )
    }

    @get:Rule val composeRule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val appearance = settingsCategoryTestAppearance()

    @Before fun setUp() {
        resetSettingsCategoryTestPreferences(context)
    }

    @Test fun interfaceShortcutsUseTheNavigatorThatOwnsEachDestination() {
        val nav = mockk<NavController>(relaxed = true)
        val settingsRoutes = mutableListOf<String>()
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(categoryId = "interface", navController = nav, onSearchResultNavigate = { settingsRoutes.add(it) })
            }
        }
        composeRule.onNodeWithTag("settings.category.list.interface").performScrollToKey("interface-shortcuts")
        composeRule.onNodeWithTag("settings_global_category_settingsThemeStore").performClick()
        verify(exactly = 1) { nav.navigate(NavRoutes.themeStore.name) }
        composeRule.runOnIdle { assertTrue(settingsRoutes.isEmpty()) }
        composeRule.onNodeWithTag("settings_global_category_settingsGlass").performClick()
        composeRule.runOnIdle { assertEquals(listOf("settingsGlass"), settingsRoutes) }
    }

    @Test fun aboutHasNoSearchInput() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(categoryId = "about", navController = mockk(relaxed = true))
            }
        }
        pumpSettingsCategoryUntil(composeRule, "About category composed") {
            runCatching { composeRule.onNodeWithTag("settings.category.about").fetchSemanticsNode() }.isSuccess
        }
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
    }

    @Test fun emptyFocusedSearchFadesCardsAndTypingShowsOnlyCompactNavigationRows() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(categoryId = "behavior", navController = mockk(relaxed = true))
            }
        }
        val targetTag = "settings.target.card.0.app_behavior"
        val groupTitle = context.getString(R.string.settings_group_app_navigation_behavior)
        pumpSettingsCategoryUntil(composeRule, "category card composed") {
            runCatching { composeRule.onNodeWithTag(targetTag, useUnmergedTree = true).assertExists() }.isSuccess
        }
        composeRule.onNodeWithText(groupTitle).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.settings_global_search_hint), useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performClick()
        pumpSettingsCategoryUntil(composeRule, "focused category card hidden after fade") {
            runCatching { composeRule.onNodeWithTag(targetTag, useUnmergedTree = true).assertIsNotDisplayed() }.isSuccess
        }
        composeRule.onNode(hasSetTextAction()).performTextInput(groupTitle)
        settleSettingsCategorySearch(composeRule)
        val resultTag = "settings.category.card.0.${R.string.settings_app_behavior_title}"
        composeRule.onNodeWithTag("settings.category.list.behavior").performScrollToKey("result:0:${R.string.settings_app_behavior_title}")
        pumpSettingsCategoryUntil(composeRule, "matching compact navigation row displayed") {
            runCatching { composeRule.onNodeWithTag(resultTag).assertIsDisplayed() }.isSuccess
        }
        composeRule.onNodeWithTag(targetTag, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("settings.category.list.behavior").performScrollToKey("header")
        composeRule.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.SetText) {
            it(androidx.compose.ui.text.AnnotatedString(""))
        }
        pumpSettingsCategoryUntil(composeRule, "clearing search restores the original category card") {
            runCatching { composeRule.onNodeWithTag(targetTag, useUnmergedTree = true).assertExists() }.isSuccess
        }
    }

    @Test fun sectionSearchShowsExactOptionLocationAndNavigatesToItsStableRow() {
        composeRule.mainClock.autoAdvance = false
        val navigation = mockk<NavController>(relaxed = true)
        val target = AllSettingsEntryTargets.single { it.id == "general.audio_effects.skip_silence" }
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(categoryId = "audio", navController = navigation)
            }
        }
        pumpSettingsCategoryUntil(composeRule, "section search composed") {
            runCatching { composeRule.onNode(hasSetTextAction()).fetchSemanticsNode() }.isSuccess
        }
        composeRule.onNode(hasSetTextAction()).performTextInput(context.getString(R.string.settings_audio_skip_silence_description))
        settleSettingsCategorySearch(composeRule)
        val tag = "settings.category.entry.${target.id}"
        pumpSettingsCategoryUntil(composeRule, "description finds exact audio option") {
            runCatching { composeRule.onNodeWithTag(tag).assertIsDisplayed() }.isSuccess
        }
        composeRule.onNodeWithTag(tag).assertTextContains(target.locationDescription(context))
        composeRule.onNodeWithTag("settings.category.entry.general.app_behavior.close_app_with_back_button").assertDoesNotExist()
        composeRule.onNodeWithTag(tag).performClick()
        verify {
            navigation.navigate("settingsCategory/audio?target=${Uri.encode(target.id)}&parent=${Uri.encode("card.0.audio_effects")}")
        }
        assertEquals("unchanged", context.preferences.getString("organization-test-sentinel", null))
    }

    @Test fun focusedBlankAndUnmatchedAndShortCategoryResultsCannotScroll() =
        settingsCategoryScrollScenarios.focusedBlankAndUnmatchedAndShortCategoryResultsCannotScroll()

    @Test fun `audio short query renders exact global result geometry without full cards`() {
        val global = mutableStateOf(true)
        val target = searchSettingsEntries(context, "th").first { it.parentCard().categoryId() == "audio" }
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                if (global.value) SettingsGlobalPage(onItemSelected = {}, onCardSelected = { _, _ -> })
                else SettingsCategoryPage(categoryId = "audio", navController = mockk(relaxed = true))
            }
        }
        pumpSettingsCategoryUntil(composeRule, "global search ready") { runCatching { composeRule.onNode(hasSetTextAction()).assertExists() }.isSuccess }
        composeRule.onNode(hasSetTextAction()).performTextInput("th")
        settleSettingsCategorySearch(composeRule)
        composeRule.onNodeWithTag("settings_global_list").performScrollToKey("entry_${target.id}")
        val globalBounds = composeRule.onNodeWithTag("settings_result_entry_${target.id}", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        global.value = false
        pumpSettingsCategoryUntil(composeRule, "audio search ready") { runCatching { composeRule.onNodeWithTag("settings.category.audio").assertExists() }.isSuccess }
        composeRule.onNode(hasSetTextAction()).performTextInput("th")
        settleSettingsCategorySearch(composeRule)
        composeRule.onNodeWithTag("settings.category.list.audio").performScrollToKey("entry:${target.id}")
        val categoryBounds = composeRule.onNodeWithTag("settings.category.result.entry.${target.id}", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(globalBounds.width, categoryBounds.width, 1f)
        assertEquals(globalBounds.height, categoryBounds.height, 1f)
        cardsForCategory("audio").forEach { card ->
            val name = context.resources.getResourceEntryName(card.titleRes)
            composeRule.onNodeWithTag("settings.target.card.${card.tab}.$name", useUnmergedTree = true).assertDoesNotExist()
        }
        composeRule.onNodeWithTag("settings.reset.card", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("settings.category.entry.${target.id}").assertTextContains(target.locationDescription(context))
    }

    @Test fun `theme title search is a compact link and navigates to the original card`() {
        val navigation = mockk<NavController>(relaxed = true)
        val theme = SettingsCards.single { it.tab == 1 && it.titleRes == R.string.common_color_source_theme }
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(categoryId = theme.categoryId(), navController = navigation)
            }
        }
        pumpSettingsCategoryUntil(composeRule, "theme search ready") { runCatching { composeRule.onNode(hasSetTextAction()).assertExists() }.isSuccess }
        composeRule.onNode(hasSetTextAction()).performTextInput(context.getString(R.string.common_color_source_theme))
        settleSettingsCategorySearch(composeRule)
        composeRule.onNodeWithTag("settings.category.list.${theme.categoryId()}").performScrollToKey("result:1:${R.string.common_color_source_theme}")
        composeRule.onNodeWithTag("settings.target.card.1.theme", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("settings.category.card.1.${R.string.common_color_source_theme}").performClick()
        verify { navigation.navigate("settingsCategory/${theme.categoryId()}?target=${Uri.encode("card.1.theme")}") }
    }

    @Test fun `category search floating arrow appears on upward scroll and returns to search controls`() {
        settingsCategoryScrollScenarios.verifySearchScrollArrow(global = false)
    }

    @Test fun `global search floating arrow appears on upward scroll and returns to search controls`() {
        settingsCategoryScrollScenarios.verifySearchScrollArrow(global = true)
    }

    @Test fun `blank global groups support scroll arrow while still inside one tall item`() {
        settingsCategoryScrollScenarios.verifyBlankScrollArrow(global = true)
    }

    @Test fun `store grid presents a labeled return arrow inside one tall item`() =
        settingsCategoryScrollScenarios.`store grid presents a labeled return arrow inside one tall item`()

    @Test fun `blank audio page supports scroll arrow while still inside one tall card`() {
        settingsCategoryScrollScenarios.verifyBlankScrollArrow(global = false)
    }

    @Test fun `pending restart footer and mini player remain below the category arrow`() =
        settingsCategoryScrollScenarios.`pending restart footer and mini player remain below the category arrow`()

    @Test fun `keyword only visualizer card remains a compact destination on both hosts`() {
        val global = mutableStateOf(true)
        val card = SettingsCards.single { R.string.visualizer_microphone_permission_message in it.keywordRes }
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                if (global.value) SettingsGlobalPage(onItemSelected = {}, onCardSelected = { _, _ -> })
                else SettingsCategoryPage(categoryId = "player", navController = mockk(relaxed = true))
            }
        }
        pumpSettingsCategoryUntil(composeRule, "global keyword search ready") { runCatching { composeRule.onNode(hasSetTextAction()).assertExists() }.isSuccess }
        composeRule.onNode(hasSetTextAction()).performTextInput("mic permission")
        settleSettingsCategorySearch(composeRule)
        composeRule.onNodeWithTag("settings_global_result_${card.tab}_${card.titleRes}").assertIsDisplayed()
        global.value = false
        pumpSettingsCategoryUntil(composeRule, "page keyword search ready") { runCatching { composeRule.onNodeWithTag("settings.category.player").assertExists() }.isSuccess }
        composeRule.onNode(hasSetTextAction()).performTextInput("mic permission")
        settleSettingsCategorySearch(composeRule)
        composeRule.onNodeWithTag("settings.category.card.${card.tab}.${card.titleRes}").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.target.${settingsCardTargetId(context, card.tab, card.titleRes)}", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun disabledSwipeActionHighlightsTheMasterAndExplainsHowToEnableIt() {
        context.preferences.edit().putBoolean(isSwipeToActionEnabledKey, false).commit()
        val before = context.preferences.all.toMap()
        val target = "ui.swipe_to_action.queue_and_local_playlists_right_swipe"
        val master = "ui.swipe_to_action.swipe_to_action"
        val messages = mutableListOf<String>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides appearance,
                LocalSettingsSearchMessage provides { message -> messages.add(message) },
            ) {
                SettingsCategoryPage(categoryId = "behavior", navController = mockk(relaxed = true), target = target)
            }
        }
        pumpSettingsCategoryUntil(composeRule, "the disabled option must highlight its switch") {
            runCatching {
                composeRule.onNodeWithTag("settings.target.$master", useUnmergedTree = true)
                    .assertIsDisplayed().assert(SemanticsMatcher.expectValue(SettingsTargetHighlighted, true))
            }.isSuccess
        }
        val prerequisite = "${context.getString(R.string.settings_swipe_actions_title)} › ${context.getString(R.string.common_state_on)}"
        assertEquals(listOf(context.getString(R.string.settings_target_prerequisite, prerequisite)), messages)
        assertEquals(before, context.preferences.all)
    }

    @Test fun artworkStatsSearchExplainsThePlayerTypePrerequisite() {
        val before = context.preferences.all.toMap()
        val target = "appearance.cover_and_thumbnail.statsfornerdsplayer"
        val playerType = "appearance.player_presets_and_layout.playertype"
        val messages = mutableListOf<String>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides appearance,
                LocalSettingsSearchMessage provides { message -> messages.add(message) },
            ) {
                SettingsCategoryPage(categoryId = "player", navController = mockk(relaxed = true), target = target)
            }
        }
        pumpSettingsCategoryUntil(composeRule, "the unavailable Artwork option must highlight Player type") {
            runCatching {
                composeRule.onNodeWithTag("settings.target.$playerType", useUnmergedTree = true)
                    .assertIsDisplayed().assert(SemanticsMatcher.expectValue(SettingsTargetHighlighted, true))
            }.isSuccess
        }
        val prerequisite = "${context.getString(R.string.player_type)} › ${context.getString(R.string.player_controls_style_modern)}"
        assertEquals(listOf(context.getString(R.string.settings_target_prerequisite, prerequisite)), messages)
        assertEquals(before, context.preferences.all)
    }

    @Test fun rewindMonthlySearchExplainsTheDisabledMasterSwitch() {
        val globalPreferences = DataStoreUtils.prefs(context)
        globalPreferences.edit().putBoolean(DataStoreUtils.KEY_REWIND_ENABLED, false).commit()
        assertSearchPrerequisite(
            category = "rewind",
            target = "embedded.rewind.rw_settings_monthly",
            prerequisiteTarget = RewindMasterSettingsTarget,
            labelRes = R.string.rewind_settings_enabled,
            valueRes = R.string.common_state_on,
        )
        assertEquals(false, globalPreferences.getBoolean(DataStoreUtils.KEY_REWIND_ENABLED, true))
    }

    @Test fun rewindNotificationsSearchHighlightsTheSummaryPeriodsWhenAllSchedulesAreDisabled() {
        val globalPreferences = DataStoreUtils.prefs(context)
        globalPreferences.edit()
            .putBoolean(DataStoreUtils.KEY_REWIND_ENABLED, true)
            .putBoolean(DataStoreUtils.KEY_REWIND_MONTHLY_ENABLED, false)
            .putBoolean(DataStoreUtils.KEY_REWIND_YEARLY_ENABLED, false)
            .putBoolean(DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, false)
            .putBoolean(DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, false)
            .commit()
        val before = globalPreferences.all.toMap()
        val target = searchSettingsEntries(context, context.getString(R.string.rewind_settings_notifications))
            .first { it.id == RewindNotificationSectionTarget }
        assertSearchFeedback(
            category = "rewind",
            target = target.id,
            highlightedTarget = "embedded.rewind.section.summaries",
            expectedMessage = context.getString(
                R.string.settings_target_rewind_notification_prerequisite,
                listOf(
                    R.string.rewind_settings_monthly,
                    R.string.rewind_settings_yearly,
                    R.string.rewind_settings_playlists_monthly,
                    R.string.rewind_settings_playlists_yearly,
                ).joinToString(" / ", transform = context::getString),
            ),
        )
        assertEquals(before, globalPreferences.all)
    }

    @Test fun rewindNotificationsExplainDeniedPermissionAndKeepTheSwitchesUsable() {
        Shadows.shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val globalPreferences = DataStoreUtils.prefs(context)
        globalPreferences.edit()
            .putBoolean(DataStoreUtils.KEY_REWIND_ENABLED, true)
            .putBoolean(DataStoreUtils.KEY_REWIND_MONTHLY_ENABLED, true)
            .putBoolean(DataStoreUtils.KEY_REWIND_YEARLY_ENABLED, true)
            .putBoolean(DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, true)
            .putBoolean(DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, true)
            .putBoolean(DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_NOTIF_ENABLED, true)
            .commit()
        val hint = context.getString(R.string.rewind_settings_notification_permission_hint)
        val notificationLabels = listOf(
            R.string.rewind_settings_monthly_notification,
            R.string.rewind_settings_yearly_notification,
            R.string.rewind_settings_playlists_monthly_notification,
            R.string.rewind_settings_playlists_yearly_notification,
        )
        assertEquals(notificationLabels.toSet(), searchSettingsEntries(context, hint).map { it.labelRes }.toSet())
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) { RewindSettingsCard() }
            }
        }
        notificationLabels.forEach { label ->
            composeRule.onNodeWithText(context.getString(label))
                .assertIsEnabled().assertTextContains(hint, substring = true)
        }
        val before = globalPreferences.all.toMap()
        composeRule.onNodeWithText(context.getString(R.string.rewind_settings_playlists_monthly_notification))
            .performScrollTo().performClick()
        assertEquals(before + (DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_NOTIF_ENABLED to false), globalPreferences.all)
    }

    @Test fun lyricsOnArtworkSearchPointsToBackgroundWhenArtworkVisibilityIsHidden() {
        context.preferences.edit().putBoolean(showthumbnailKey, false).commit()
        assertSearchPrerequisite(
            category = "player",
            target = "appearance.txt_lyrics.show_lyrics_thumbnail",
            prerequisiteTarget = "appearance.colors_and_background.background_colors",
            labelRes = R.string.settings_player_background_colors_label,
            valueRes = R.string.player_background_artwork_blurred_label,
        )
        assertEquals(false, context.preferences.getBoolean(showthumbnailKey, true))
    }

    private fun assertSearchPrerequisite(
        category: String,
        target: String,
        prerequisiteTarget: String,
        labelRes: Int,
        valueRes: Int,
    ) {
        val requirement = "${context.getString(labelRes)} › ${context.getString(valueRes)}"
        assertSearchFeedback(
            category = category,
            target = target,
            highlightedTarget = prerequisiteTarget,
            expectedMessage = context.getString(R.string.settings_target_prerequisite, requirement),
        )
    }

    private fun assertSearchFeedback(
        category: String,
        target: String,
        highlightedTarget: String,
        expectedMessage: String,
    ) {
        val messages = mutableListOf<String>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides appearance,
                LocalSettingsSearchMessage provides { messages.add(it) },
            ) {
                SettingsCategoryPage(categoryId = category, navController = mockk(relaxed = true), target = target)
            }
        }
        pumpSettingsCategoryUntil(composeRule, "the required setting must be highlighted") {
            runCatching {
                composeRule.onNodeWithTag("settings.target.$highlightedTarget", useUnmergedTree = true)
                    .assertIsDisplayed().assert(SemanticsMatcher.expectValue(SettingsTargetHighlighted, true))
            }.isSuccess
        }
        assertEquals(listOf(expectedMessage), messages)
    }

    @Test fun mixedSourceCategoryHasOneScrollContainerAndTargetsTheActualSetting() =
        settingsCategoryScrollScenarios.mixedSourceCategoryHasOneScrollContainerAndTargetsTheActualSetting()

    @Test fun `confirming an unchanged gain keeps its hundredths`() {
        val gain = 5.24f
        context.preferences.edit().putBoolean(volumeNormalizationKey, true).putFloat(loudnessBaseGainKey, gain).commit()
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GeneralAudioEffectsCard(visible = true, onRestartServiceSet = {})
                }
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.settings_loudness_base_gain)).performScrollTo().performClick()
        val expected = NumberFormat.getNumberInstance(context.resources.configuration.locales[0]).format(5.24)
        composeRule.onNode(hasSetTextAction()).assertTextEquals(expected)
        composeRule.onNodeWithText(context.getString(R.string.common_action_save)).performClick()
        composeRule.runOnIdle { assertEquals(gain, context.preferences.getFloat(loudnessBaseGainKey, 0f), 0f) }
    }

}
