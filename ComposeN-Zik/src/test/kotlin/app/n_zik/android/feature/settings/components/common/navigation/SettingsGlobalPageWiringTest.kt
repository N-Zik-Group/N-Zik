package app.n_zik.android.feature.settings.components.common.navigation

import android.app.Application
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

import app.n_zik.android.Dependencies
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.app.navigation.header.LocalHeaderProfileFace
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.settings.components.common.registry.OrganizedSettingsCategories
import app.n_zik.android.feature.settings.components.common.registry.SettingsPageItem
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsSearchMessage
import app.n_zik.android.feature.settings.components.common.search.parentCard
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries
import app.n_zik.android.feature.settings.components.common.updates.hasAutoUpdate
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.updater.services.Updater
import app.n_zik.android.data.profiles.preferences.FaceAvatar
import app.n_zik.android.data.profiles.preferences.ProfileFace
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile

/** The thematic hub keeps update gating, search callbacks and navigation state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class SettingsGlobalPageWiringTest {

    private val settingsGlobalUpdaterScenarios by lazy {
        SettingsGlobalUpdaterScenarios(
            composeRule, context, appearance, messages, settingsGlobalResultsFixture,
            showGlobalPage = { showGlobalPage() }, selectedItem = { selectedItem },
            onItemSelected = { selectedItem = it }, onCardSelected = { tab, focus -> selectedCard = tab to focus },
        )
    }

    private val settingsGlobalResultsFixture by lazy { SettingsGlobalResultsFixture(composeRule) }

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    private val messages = mutableListOf<String>()
    private var selectedItem: SettingsPageItem? = null
    private var selectedCard: Pair<Int, String>? = null

    @Before
    fun setUp() {
        setActiveProfile("default", context)
        messages.clear()
        context.getSharedPreferences("preferences", Context.MODE_PRIVATE).edit().clear().commit()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns context
        Dependencies.init(mainApplication)
        mockkStatic("app.n_zik.android.feature.settings.components.common.updates.SettingsAutoUpdateKt")
        every { hasAutoUpdate() } returns true
        Updater.githubRelease = null
    }

    @After
    fun tearDown() {
        Updater.githubRelease = null
        unmockkAll()
    }

    // A frozen clock prevents the update marquee from blocking Compose idling.
    private fun showGlobalPage(ready: () -> Boolean = { settingsGlobalResultsFixture.pageIsComposed() }) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance, LocalSettingsSearchMessage provides { messages += it }) {
                SettingsGlobalPage(
                    onItemSelected = { selectedItem = it },
                    onCardSelected = { tab, focus -> selectedCard = tab to focus },
                )
            }
        }
        settingsGlobalResultsFixture.pumpUntil("the global page is composed", 30_000) { ready() }
        settingsGlobalResultsFixture.settle()
    }

    @Test fun activeProfileSharesTheFirstCardWithAboutAndUpdateAndOpensProfiles() {
        val face = mutableStateOf(ProfileFace("First Listener", FaceAvatar.Initials("First Listener")))
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalHeaderProfileFace provides face.value,
            ) {
                SettingsGlobalPage(onItemSelected = { selectedItem = it }, onCardSelected = { _, _ -> })
            }
        }
        settingsGlobalResultsFixture.pumpUntil("profile shortcut", 30_000) {
            runCatching { composeRule.onNodeWithTag("settings_global_profile_open").fetchSemanticsNode() }.isSuccess
        }
        composeRule.onNodeWithText("First Listener").assertIsDisplayed()
        val profile = composeRule.onNodeWithTag("settings_global_profile_open")
        val about = composeRule.onNodeWithTag("settings_global_category_about")
        val update = composeRule.onNodeWithTag("settings_global_update")
        val firstCard = hasAnyAncestor(hasTestTag("settings_global_group_1"))
        listOf(profile, about, update).forEach { it.assert(firstCard) }
        assertTrue(profile.fetchSemanticsNode().boundsInRoot.top < about.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(about.fetchSemanticsNode().boundsInRoot.top < update.fetchSemanticsNode().boundsInRoot.top)
        composeRule.runOnIdle { face.value = ProfileFace("Second Listener", FaceAvatar.Initials("Second Listener")) }
        settingsGlobalResultsFixture.settle()
        settingsGlobalResultsFixture.pumpUntil("updated profile name", 30_000) {
            runCatching { composeRule.onNodeWithText("Second Listener").assertIsDisplayed() }.isSuccess
        }
        profile.performClick()
        settingsGlobalResultsFixture.settle()
        assertEquals("profiles", selectedItem?.categoryId)
    }

    @Test fun searchFocusCollapsesTheTitleAndGroupsWithoutMotionDuringTouchExploration() {
        val accessibility = checkNotNull(context.getSystemService(AccessibilityManager::class.java))
        val shadow = Shadows.shadowOf(accessibility)
        val previous = accessibility.isTouchExplorationEnabled
        shadow.setTouchExplorationEnabled(true)
        try {
            showGlobalPage()
            val title = composeRule.onNodeWithText(context.getString(R.string.settings_global_title))
            title.assertIsDisplayed()

            composeRule.onNodeWithTag("settings_global_search").performClick()
            repeat(4) {
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.waitForIdle()
            }

            title.assertDoesNotExist()
            composeRule.onNodeWithTag("settings_global_group_1", useUnmergedTree = true).assertIsNotDisplayed()
        } finally {
            shadow.setTouchExplorationEnabled(previous)
        }
    }

    @Test fun savedSearchesAppearOnlyWhileFocusedAndFilterWhileTyping() {
        SearchHistoryStore.record(context.preferences, SearchHistoryStore.PAGE_SETTINGS_GLOBAL, "Audio controls")
        SearchHistoryStore.record(context.preferences, SearchHistoryStore.PAGE_SETTINGS_GLOBAL, "Network controls")
        showGlobalPage()
        composeRule.onNodeWithText("Audio controls").assertDoesNotExist()
        composeRule.onNodeWithText("Network controls").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_global_search").performClick()
        settingsGlobalResultsFixture.settle()
        composeRule.onNodeWithTag("settings_global_category_about", useUnmergedTree = true).assertIsNotDisplayed()
        composeRule.onNodeWithTag("settings_global_update", useUnmergedTree = true).assertIsNotDisplayed()
        composeRule.onNodeWithText("Audio controls").assertExists()
        composeRule.onNodeWithText("Network controls").assertExists()
        composeRule.onNodeWithTag("settings_global_search").performTextInput("Audio")
        settingsGlobalResultsFixture.settle()
        composeRule.onNodeWithText("Audio controls").assertExists()
        composeRule.onNodeWithText("Network controls").assertDoesNotExist()
        composeRule.onNodeWithText("Audio controls").performClick()
        settingsGlobalResultsFixture.settle()
        composeRule.onAllNodesWithText("Audio controls").assertCountEquals(1)
        composeRule.onNodeWithTag("settings_global_search").assertTextEquals("Audio controls")
    }

    @Test fun globalListDrawsThroughTheBottomInsetAndKeepsLastContentAboveIt() {
        var expected: Dp = 0.dp
        var expectedPixels = 0f
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance, LocalSettingsSearchMessage provides { messages += it }) {
                expected = Dimensions.bottomSpacer
                expectedPixels = with(androidx.compose.ui.platform.LocalDensity.current) { expected.toPx() }
                SettingsGlobalPage(onItemSelected = {}, onCardSelected = { _, _ -> })
            }
        }
        settingsGlobalResultsFixture.pumpUntil("global page", 30_000) { settingsGlobalResultsFixture.pageIsComposed() }
        val list = composeRule.onNodeWithTag("settings_global_list").fetchSemanticsNode()
        val root = composeRule.onRoot().fetchSemanticsNode()
        assertEquals("navigation/player overlays must not clip the viewport", root.boundsInRoot.bottom, list.boundsInRoot.bottom, 1f)
        assertTrue(expected > 0.dp)
        composeRule.onNodeWithTag("settings_global_bottom_space").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_global_list").performSemanticsAction(SemanticsActions.ScrollBy) {
            it(0f, 100000f)
        }
        settingsGlobalResultsFixture.settle()
        val last = composeRule.onNodeWithTag("settings_global_category_system").fetchSemanticsNode()
        assertTrue("the final row must clear navigation/player overlays", last.boundsInRoot.bottom <= list.boundsInRoot.bottom - expectedPixels + 1f)
    }

    @Test fun focusedBlankAndUnmatchedAndSingleResultSearchesCannotScroll() {
        showGlobalPage()
        composeRule.onNodeWithTag("settings_global_search").performClick()
        settingsGlobalResultsFixture.settle()
        settingsGlobalResultsFixture.assertGlobalCannotScroll()
        composeRule.onNodeWithTag("settings_global_search").performTextInput("zzz_no_match")
        settingsGlobalResultsFixture.settle()
        settingsGlobalResultsFixture.assertGlobalCannotScroll()
        composeRule.onNodeWithTag("settings_global_search").performSemanticsAction(SemanticsActions.SetText) {
            it(androidx.compose.ui.text.AnnotatedString(context.getString(R.string.settings_audio_skip_silence_label)))
        }
        settingsGlobalResultsFixture.settle()
        composeRule.onNodeWithTag("settings_global_entry_general.audio_effects.skip_silence").assertIsDisplayed()
        settingsGlobalResultsFixture.assertGlobalCannotScroll()
    }

    @Test
    fun thePageListsAboutThenUpdateAndEveryThematicDestination() {
        showGlobalPage()
        OrganizedSettingsCategories.forEach { category ->
            composeRule.onNodeWithTag(if (category.id == "profiles") "settings_global_profile_open" else "settings_global_category_${category.id}").assertExists()
        }
        val about = composeRule.onNodeWithTag("settings_global_category_about").fetchSemanticsNode().positionInRoot.y
        val update = composeRule.onNodeWithTag("settings_global_update").fetchSemanticsNode().positionInRoot.y
        val playback = composeRule.onNodeWithTag("settings_global_category_playback").fetchSemanticsNode().positionInRoot.y
        assertTrue(about < update)
        assertTrue(update < playback)
    }

    @Test
    fun theItemsRenderInsideTheirThematicTitlelessGroups() {
        showGlobalPage()
        (1..7).forEach { group -> composeRule.onNodeWithTag("settings_global_group_$group").assertExists() }
        OrganizedSettingsCategories.forEach { category ->
            composeRule.onNodeWithTag(if (category.id == "profiles") "settings_global_profile_open" else "settings_global_category_${category.id}")
                .assert(hasAnyAncestor(hasTestTag("settings_global_group_${category.group}")))
        }
        composeRule.onNodeWithTag("settings_global_update")
            .assert(hasAnyAncestor(hasTestTag("settings_global_group_1")))
    }

    @Test
    fun theRowsAreSingleLineWithoutADisplayedDescription() {
        showGlobalPage()

        // The registry descriptions stay as search keywords only: none of them
        // is rendered on a page row.
        val generalDescription = context.getString(R.string.settings_general_page_description)
        val updateDescription = context.getString(R.string.settings_global_update_description)
        assertTrue(
            "no row may render the General description text",
            composeRule
                .onAllNodesWithText(generalDescription, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isEmpty()
        )
        assertTrue(
            "no row may render the Update description text",
            composeRule
                .onAllNodesWithText(updateDescription, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isEmpty()
        )
    }

    @Test
    fun theUpdateRowShowsTheUnknownStatusAndNeverCheckedWhenNothingIsKnown() =
        settingsGlobalUpdaterScenarios.theUpdateRowShowsTheUnknownStatusAndNeverCheckedWhenNothingIsKnown()

    @Test
    fun theUpdateRowShowsUpToDateAndTheLastCheckDateWhenAStoredCheckIsNotNewer() =
        settingsGlobalUpdaterScenarios.theUpdateRowShowsUpToDateAndTheLastCheckDateWhenAStoredCheckIsNotNewer()

    @Test
    fun theUpdateRowShowsUpdateAvailableWhenAStoredCheckIsNewer() =
        settingsGlobalUpdaterScenarios.theUpdateRowShowsUpdateAvailableWhenAStoredCheckIsNewer()

    @Test
    fun theUpdateRowOpensReleaseNotesWithTheUnsupportedBuildExplanation() =
        settingsGlobalUpdaterScenarios.theUpdateRowOpensReleaseNotesWithTheUnsupportedBuildExplanation()

    @Test
    fun tappingTheUpdateItemReportsTheUpdaterRoute() =
        settingsGlobalUpdaterScenarios.tappingTheUpdateItemReportsTheUpdaterRoute()

    @Test
    fun tappingACategoryItemReportsItsStableCategory() {
        showGlobalPage()

        // Exercise the route callback directly; this is not a scrolling test.
        composeRule.onNodeWithTag("settings_global_category_youtube").performSemanticsAction(SemanticsActions.OnClick) { it() }
        settingsGlobalResultsFixture.settle()

        val item = selectedItem
        assertEquals("youtube", item?.categoryId)
        assertEquals(null, item?.tab)
        assertEquals(null, item?.route)
    }

    @Test
    fun theSearchShowsTheExactSettingAndHidesTheItemList() {
        showGlobalPage()

        composeRule
            .onNodeWithTag("settings_global_search")
            .performTextInput(context.getString(R.string.settings_audio_skip_silence_label))

        val result = composeRule.onNodeWithTag("settings_global_entry_general.audio_effects.skip_silence")
        settingsGlobalResultsFixture.pumpUntil("the exact setting result is composed", 30_000) {
            runCatching { result.fetchSemanticsNode() }.isSuccess
        }
        assertTrue(
            "the default item list must disappear with a non-blank query",
            composeRule.onAllNodesWithTag("settings_global_category_playback").fetchSemanticsNodes().isEmpty()
        )
        // "Skip silence" matches none of the Update item's keywords, so it has
        // no item result either.
        assertTrue(
            "the Update item must not match a non-update query",
            composeRule.onAllNodesWithTag("settings_global_result_update").fetchSemanticsNodes().isEmpty()
        )

        result.performClick()
        settingsGlobalResultsFixture.settle()

        assertEquals("legacy callback fallback must retain the source tab", 0 to "", selectedCard)
    }

    @Test
    fun `search categories display their location`() {
        showGlobalPage()
        composeRule.onNodeWithTag("settings_global_search")
            .performTextInput(context.getString(R.string.common_playback_section_title))
        settingsGlobalResultsFixture.settle()
        val category = hasTestTag("settings_result_category_playback")
        composeRule.onNode(category).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(category) and hasText(context.getString(R.string.settings_title)),
            useUnmergedTree = true,
        ).assertExists()
    }

    @Test
    fun theSearchOpensTheUpdaterFromTheAutomaticCheckLabel() =
        settingsGlobalUpdaterScenarios.theSearchOpensTheUpdaterFromTheAutomaticCheckLabel()

    @Test
    fun betaUpdateLabelFindsTheUpdaterOnlyWhenAvailable() =
        settingsGlobalUpdaterScenarios.betaUpdateLabelFindsTheUpdaterOnlyWhenAvailable()

    @Test
    fun theSearchFindsTranslationAndRedownloadInUpdaterOptions() =
        settingsGlobalUpdaterScenarios.theSearchFindsTranslationAndRedownloadInUpdaterOptions()

    @Test
    fun updaterOptionSearchAcceptsDisplayedStatesAndDisambiguatesCache() =
        settingsGlobalUpdaterScenarios.updaterOptionSearchAcceptsDisplayedStatesAndDisambiguatesCache()

    @Test
    fun theSearchOpensTheThemeStoreCreatorDestination() {
        showGlobalPage()
        val route = "${NavRoutes.themeStore.name}?tab=creator&target=profile"
        val tag = "settings_global_result_$route"

        composeRule.onNodeWithTag("settings_global_search")
            .performTextInput(context.getString(R.string.theme_store_edit_creator))
        settingsGlobalResultsFixture.settle()
        composeRule.onNodeWithTag("settings_global_list").performScrollToKey("item_${R.string.theme_store_edit_creator}")
        settingsGlobalResultsFixture.settle()
        composeRule.onNodeWithTag(tag).assertIsDisplayed().performClick()
        settingsGlobalResultsFixture.settle()

        assertEquals(route, selectedItem?.route)
    }

    @Test
    fun theSearchOpensUpdateWithoutAutoUpdateOrADebugPreference() =
        settingsGlobalUpdaterScenarios.theSearchOpensUpdateWithoutAutoUpdateOrADebugPreference()

    @Test
    fun returningFromADestinationRestoresTheGlobalQuery() {
        lateinit var navigation: NavHostController
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance, LocalSettingsSearchMessage provides { messages += it }) {
                navigation = rememberNavController()
                NavHost(navigation, startDestination = "global") {
                    composable("global") {
                        SettingsGlobalPage(
                            onItemSelected = { navigation.navigate("destination") },
                            onCardSelected = { _, _ -> navigation.navigate("destination") },
                        )
                    }
                    composable("destination") { Text("Destination") }
                }
            }
        }
        settingsGlobalResultsFixture.pumpUntil("global navigation entry", 30_000) { settingsGlobalResultsFixture.pageIsComposed() }
        val query = context.getString(R.string.audio_effects)
        composeRule.onNodeWithTag("settings_global_search").performTextInput(query)
        settingsGlobalResultsFixture.settle()
        settingsGlobalResultsFixture.scrollToGlobalNode("settings_global_result_0_${R.string.audio_effects}")
        val result = composeRule.onNodeWithTag("settings_global_result_0_${R.string.audio_effects}")
        settingsGlobalResultsFixture.pumpUntil("audio result", 30_000) { runCatching { result.fetchSemanticsNode() }.isSuccess }
        result.performSemanticsAction(SemanticsActions.OnClick) { it() }
        settingsGlobalResultsFixture.pumpUntil("destination", 30_000) {
            runCatching { composeRule.onNodeWithText("Destination").fetchSemanticsNode() }.isSuccess
        }
        composeRule.runOnIdle { navigation.popBackStack() }
        settingsGlobalResultsFixture.pumpUntil("restored result", 30_000) { runCatching { result.fetchSemanticsNode() }.isSuccess }
        settingsGlobalResultsFixture.scrollToGlobalNode("settings_global_search")
        composeRule.onNodeWithTag("settings_global_search").assertTextEquals(query)
        composeRule.onNodeWithTag("settings_global_category_playback").assertDoesNotExist()
    }

    @Test
    fun broadSearchComposesOnlyVisibleResultsAndCanReachTheLastEntry() {
        val results = searchSettingsEntries(context, "e")
        assertTrue("query must exercise a large result list", results.size > 30)
        val lastTag = "settings_global_entry_${results.last().id}"
        showGlobalPage()
        composeRule.onNodeWithTag("settings_global_search").performTextInput("e")
        settingsGlobalResultsFixture.settle()
        composeRule.onNodeWithTag("settings_global_entry_${results.first().id}").assertExists()
        composeRule.onNodeWithTag(lastTag).assertDoesNotExist()
        val range = composeRule.onNodeWithTag("settings_global_list").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue("many results must retain genuine scrolling", range.maxValue() > 0f)
        settingsGlobalResultsFixture.scrollToGlobalNode(lastTag)
        composeRule.onNodeWithTag(lastTag).assertIsDisplayed().performClick()
        settingsGlobalResultsFixture.settle()
        assertEquals(results.last().tab to results.last().parentCard().focusId, selectedCard)
    }

    @Test
    fun anUnmatchedQueryShowsTheNoResultsMessage() {
        showGlobalPage()

        composeRule.onNodeWithTag("settings_global_search").performTextInput("zzz_no_match")

        settingsGlobalResultsFixture.pumpUntil("the no-results toast is emitted", 30_000) {
            messages.contains(context.getString(R.string.search_no_results_message))
        }
        composeRule.onNodeWithText(context.getString(R.string.search_no_results_message)).assertDoesNotExist()
        assertTrue(
            "the default item list must disappear with a non-blank query",
            composeRule.onAllNodesWithTag("settings_global_category_playback").fetchSemanticsNodes().isEmpty()
        )
    }
}
