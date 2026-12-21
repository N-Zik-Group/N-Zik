package app.n_zik.android.feature.settings.screen

import java.time.Duration

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.unmockkAll
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassStore
import app.n_zik.android.feature.settings.components.common.updates.hasAutoUpdate
import app.n_zik.android.app.navigation.policy.SettingsBackNavigation
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.updater.services.Updater
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile

/** Freezes the Compose clock so the update row marquee cannot prevent idling. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class SettingsScreenHostWiringTest {

    private val settingsPredictiveBackScenarios by lazy {
        SettingsPredictiveBackScenarios(composeRule, context, navController, testActivity, appearance, settingsScreenHostFixture)
    }

    private val settingsScreenHostFixture by lazy {
        SettingsScreenHostFixture(
            composeRule,
            context,
            navController,
            backNavigation,
            testActivity,
            appearance,
        )
    }

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val navController = mockk<NavController>()
    private val backNavigation = SettingsBackNavigation { "settings" }

    // The test-rule interface does not expose the activity.
    private val testActivity: ComponentActivity
        get() = (composeRule as AndroidComposeTestRule<*, *>).activity

    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    @Before
    fun setUp() {
        setActiveProfile("default", context)
        context.preferences.edit().clear().commit()
        context.getSharedPreferences("nzik_square_glass_v2", Context.MODE_PRIVATE).edit().clear().commit()
        GlassStore(context).setProfile(GlassQuality.Performance)
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns context
        Dependencies.init(mainApplication)
        // The embedded legacy tab reads the keystore-backed prefs
        // (isYouTubeLoginEnabled); AndroidKeyStore is unavailable on the JVM,
        // so stub the extension away (same pattern as
        // AccountsSettingsEmbeddingWiringTest).
        mockkStatic("app.n_zik.android.data.settings.EncryptedPreferencesKt")
        every { any<Context>().encryptedPreferences } returns mockk<SharedPreferences>(relaxed = true)
        // The host composes the global page; the debug build has
        // IS_AUTOUPDATE=false, whose blocked Update row marquee is an infinite
        // animation that would keep the frozen clock from ever settling.
        mockkStatic("app.n_zik.android.feature.settings.components.common.updates.SettingsAutoUpdateKt")
        every { hasAutoUpdate() } returns true
        Updater.githubRelease = null
        every { navController.navigate(any<String>()) } just runs
        every { navController.popBackStack(NavRoutes.home.name, false) } returns true
    }

    @After
    fun tearDown() {
        Updater.githubRelease = null
        unmockkAll()
    }

    @Test
    fun glassGlobalEntryUsesInnerNavigationAndToolbarBackReturnsToGlobal() {
        settingsScreenHostFixture.showHost()
        settingsScreenHostFixture.scrollGlobalToGlassEntry()
        composeRule.onNodeWithTag("settings_global_category_settingsGlass", useUnmergedTree = true).performClick()
        settingsScreenHostFixture.pumpUntil("Glass page opened", 30_000) { settingsScreenHostFixture.glassPageIsComposed() && settingsScreenHostFixture.globalPageIsGone() }
        composeRule.onNodeWithTag("settings.glass.master").assertExists()
        composeRule.runOnIdle { assertTrue(backNavigation.handleBack()) }
        settingsScreenHostFixture.pumpUntil("Global restored", 30_000) { settingsScreenHostFixture.globalPageIsComposed() && !settingsScreenHostFixture.glassPageIsComposed() }
        verify(exactly = 0) { navController.navigate("settingsGlass") }
    }

    @Test
    fun glassSearchOpensDedicatedPageAndSystemBackRestoresQuery() {
        settingsScreenHostFixture.showHost()
        val query = context.getString(R.string.glass_effect_title)
        composeRule.onNodeWithTag("settings_global_search").performTextInput(query)
        composeRule.mainClock.advanceTimeBy(500)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        composeRule.onNodeWithTag("settings_global_list").performScrollToKey("item_${R.string.glass_effect_title}")
        settingsScreenHostFixture.pumpUntil("Glass search result", 30_000) {
            composeRule.onAllNodesWithTag("settings_global_result_settingsGlass").fetchSemanticsNodes().size == 1
        }
        composeRule.onNodeWithTag("settings_global_result_settingsGlass").performClick()
        settingsScreenHostFixture.pumpUntil("Glass page opened", 30_000) { settingsScreenHostFixture.glassPageIsComposed() && settingsScreenHostFixture.globalPageIsGone() }
        testActivity.onBackPressedDispatcher.onBackPressed()
        settingsScreenHostFixture.pumpUntil("search restored", 30_000) {
            composeRule.onAllNodesWithTag("settings_global_search").fetchSemanticsNodes().size == 1 && !settingsScreenHostFixture.glassPageIsComposed()
        }
        composeRule.onNodeWithTag("settings_global_search").assertTextEquals(query)
        verify(exactly = 0) { navController.navigate("settingsGlass") }
        verify(exactly = 0) { navController.popBackStack(NavRoutes.home.name, false) }
    }

    @Test
    fun rootBackRetainsSettingsContentDuringOuterNavigation() {
        settingsScreenHostFixture.showHost()
        composeRule.runOnIdle { assertTrue(backNavigation.handleBack()) }
        composeRule.mainClock.advanceTimeBy(1000)
        assertTrue("Outgoing Settings root remains composed until the outer host leaves", settingsScreenHostFixture.globalPageIsComposed())
        verify(exactly = 1) { navController.popBackStack(NavRoutes.home.name, false) }
    }

    @Test
    fun categoryGlassSearchUsesInnerGraphAndBackRetainsQuery() {
        settingsScreenHostFixture.categoryExactSearchUsesInnerGraph(
            category = "interface",
            targetId = "glass.ripple.enabled",
            destinationTag = "settings.glass.ripple.enabled",
        )
    }

    @Test
    fun categoryOrdinarySearchUsesInnerGraphAndBackRetainsQuery() {
        settingsScreenHostFixture.categoryExactSearchUsesInnerGraph(
            category = "audio",
            targetId = "general.audio_effects.skip_silence",
            destinationTag = "settings.target.general.audio_effects.skip_silence",
        )
    }

    @Test
    fun legacyGlassDeepLinkReturnsToGlobal() {
        settingsScreenHostFixture.showHost(initialTab = 1, focus = "glass")
        composeRule.onNodeWithTag("settings.glass.preview").assertIsDisplayed()
        composeRule.runOnIdle { assertTrue(backNavigation.handleBack()) }
        settingsScreenHostFixture.pumpUntil("Global restored from Glass deep link", 30_000) { settingsScreenHostFixture.globalPageIsComposed() && !settingsScreenHostFixture.glassPageIsComposed() }
    }

    @Test
    fun restoredGlassShortcutReturnsToGlobalWithOneBack() {
        val restoration = StateRestorationTester(composeRule)
        settingsScreenHostFixture.showHost(initialTab = 1, focus = "glass", restoration = restoration)
        restoration.emulateSavedInstanceStateRestore()
        settingsScreenHostFixture.pumpUntil("Restored Glass shortcut", 30_000) { settingsScreenHostFixture.glassPageIsComposed() && settingsScreenHostFixture.globalPageIsGone() }

        composeRule.runOnIdle { assertTrue(backNavigation.handleBack()) }
        settingsScreenHostFixture.pumpUntil("One Back returns to the settings hub", 30_000) { settingsScreenHostFixture.globalPageIsComposed() && !settingsScreenHostFixture.glassPageIsComposed() }
        verify(exactly = 0) { navController.popBackStack(NavRoutes.home.name, false) }
    }

    @Test
    fun enteringWithoutADeepLinkShowsTheGlobalPage() {
        settingsScreenHostFixture.showHost(initialTab = 0, focus = "")

        composeRule.onNodeWithTag("settings_global_update").fetchSemanticsNode()
        composeRule.onNodeWithTag("settings_global_category_about").fetchSemanticsNode()
    }

    @Test
    fun theDeepLinkOpensTheTabDirectlyWithoutTheGlobalPage() {
        settingsScreenHostFixture.showHost(initialTab = 0, focus = "pip")

        assertTrue("the global page must not stay composed once the tab is open", settingsScreenHostFixture.globalPageIsGone())
        assertTrue("the General tab's PiP card must be composed", settingsScreenHostFixture.tabIsComposed())
    }

    @Test
    fun tappingACategoryFromTheGlobalPageOpensItsThematicContent() {
        settingsScreenHostFixture.showHost(initialTab = 0, focus = "")

        composeRule.onNodeWithTag("settings_global_category_playback").performClick()
        settingsScreenHostFixture.pumpUntil("the Playback category is composed", 30_000) {
            // The global page and the tab overlap during the 350 ms
            // transition: pump until the page is fully gone too
            settingsScreenHostFixture.categoryIsComposed() && settingsScreenHostFixture.globalPageIsGone()
        }

        assertTrue("the global page must not stay composed once the tab is open", settingsScreenHostFixture.globalPageIsGone())
    }

    @Test
    fun disabledAnimationsDoNotAddASettingsSpecificFade() {
        context.getSharedPreferences("preferences", Context.MODE_PRIVATE).edit()
            .putString(app.n_zik.android.data.settings.transitionEffectKey, "None").commit()
        settingsScreenHostFixture.showHost()
        composeRule.onNodeWithTag("settings_global_category_playback").performClick()
        repeat(4) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
        assertTrue(settingsScreenHostFixture.globalPageIsGone())
        assertTrue(settingsScreenHostFixture.categoryIsComposed())
    }

    @Test
    fun forwardFadeKeepsBothPagesDuringOneTransitionThenOnlyTheCategory() {
        context.getSharedPreferences("preferences", Context.MODE_PRIVATE).edit()
            .putString(app.n_zik.android.data.settings.transitionEffectKey, "Fade").commit()
        settingsScreenHostFixture.showHost()
        composeRule.onNodeWithTag("settings_global_category_playback").performClick()
        repeat(5) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
        assertTrue("Global remains during the shared fade", settingsScreenHostFixture.globalPageIsComposed())
        assertTrue("The category enters during the same fade", settingsScreenHostFixture.categoryIsComposed())
        repeat(30) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
        assertTrue("One 350ms transition removes Global", settingsScreenHostFixture.globalPageIsGone())
        assertTrue(settingsScreenHostFixture.categoryIsComposed())
    }

    @Test
    fun backFromACategoryReturnsToTheGlobalPage() {
        settingsScreenHostFixture.showHost(initialTab = 0, focus = "")

        composeRule.onNodeWithTag("settings_global_category_playback").performClick()
        settingsScreenHostFixture.pumpUntil("the Playback category is composed", 30_000) {
            // The global page and the tab overlap during the 350 ms
            // transition: pump until the page is fully gone too
            settingsScreenHostFixture.categoryIsComposed() && settingsScreenHostFixture.globalPageIsGone()
        }
        assertTrue("the global page must not stay composed once the tab is open", settingsScreenHostFixture.globalPageIsGone())

        // The tab is its own destination: the native back pops it and returns
        // to the global page (the standard screen transition plays).
        testActivity.onBackPressedDispatcher.onBackPressed()
        settingsScreenHostFixture.pumpUntil("the global page is back after the tab pop", 30_000) {
            settingsScreenHostFixture.globalPageIsComposed() && !settingsScreenHostFixture.categoryIsComposed()
        }

        assertTrue("the tab must not stay composed after back", !settingsScreenHostFixture.categoryIsComposed())
    }

    @Test
    fun predictiveBackPreviewsGlobalAndCancellationKeepsTheCategory() =
        settingsPredictiveBackScenarios.predictiveBackPreviewsGlobalAndCancellationKeepsTheCategory()

    @Test
    fun focusedCategorySearchConsumesPredictiveBackBeforeNestedNavigation() =
        settingsPredictiveBackScenarios.focusedCategorySearchConsumesPredictiveBackBeforeNestedNavigation()

    @Test
    fun realParentHostPreviewsPreviousRouteAndKeepsItsStackOnCancelledRootBack() =
        settingsPredictiveBackScenarios.realParentHostPreviewsPreviousRouteAndKeepsItsStackOnCancelledRootBack()

    @Test
    fun backFromTheGlobalPageReturnsHome() {
        settingsScreenHostFixture.showHost(initialTab = 0, focus = "")

        testActivity.onBackPressedDispatcher.onBackPressed()
        verify(exactly = 1) { navController.popBackStack(NavRoutes.home.name, false) }
    }

    @Test
    fun backToHomeEnabledStillReturnsFromDeepLinkedTabToGlobalFirst() {
        settingsScreenHostFixture.showHost(initialTab = 0, focus = "pip")
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!backNavigation.handleBack()) {
                    navController.popBackStack(NavRoutes.home.name, false)
                }
            }
        }
        testActivity.onBackPressedDispatcher.addCallback(callback)
        try {
            testActivity.onBackPressedDispatcher.onBackPressed()
            settingsScreenHostFixture.pumpUntil("deep link returns to global", 30_000) {
                settingsScreenHostFixture.globalPageIsComposed() && !settingsScreenHostFixture.tabIsComposed()
            }
            verify(exactly = 0) { navController.popBackStack(NavRoutes.home.name, false) }
            testActivity.onBackPressedDispatcher.onBackPressed()
            verify(exactly = 1) { navController.popBackStack(NavRoutes.home.name, false) }
        } finally {
            callback.remove()
        }
    }

    @Test
    fun toolbarBackReturnsToGlobalBeforeLeavingSettings() {
        settingsScreenHostFixture.showHost(initialTab = 0, focus = "pip")
        composeRule.runOnIdle { assertTrue(backNavigation.handleBack()) }
        settingsScreenHostFixture.pumpUntil("toolbar returns to global", 30_000) {
            settingsScreenHostFixture.globalPageIsComposed() && !settingsScreenHostFixture.tabIsComposed()
        }
        verify(exactly = 0) { navController.popBackStack(NavRoutes.home.name, false) }
        composeRule.runOnIdle { assertTrue(backNavigation.handleBack()) }
        verify(exactly = 1) { navController.popBackStack(NavRoutes.home.name, false) }
    }

    @Test
    fun tappingTheUpdateItemNavigatesToTheUpdaterRoute() {
        settingsScreenHostFixture.showHost(initialTab = 0, focus = "")

        composeRule.onNodeWithTag("settings_global_update").performClick()
        composeRule.mainClock.advanceTimeBy(250)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))

        verify { navController.navigate(NavRoutes.updater.name) }
    }

    @Test
    fun theCardSearchResultOpensItsCategoryAndScrollsToTheCard() {
        settingsScreenHostFixture.showHost(initialTab = 0, focus = "")
        composeRule.onNodeWithTag("settings_global_search")
            .performTextInput(context.getString(R.string.settings_queue_management_title))
        val result = composeRule.onNodeWithTag("settings_global_result_0_${R.string.settings_queue_management_title}")
        settingsScreenHostFixture.pumpUntil("the card result is composed", 30_000) {
            runCatching { result.fetchSemanticsNode() }.isSuccess
        }
        result.performSemanticsAction(SemanticsActions.OnClick) { it() }
        settingsScreenHostFixture.pumpUntil("the Playback category is composed", 30_000) {
            settingsScreenHostFixture.categoryIsComposed() && settingsScreenHostFixture.globalPageIsGone()
        }
        settingsScreenHostFixture.pumpUntil("the searched card is visible", 30_000) {
            runCatching {
                composeRule.onNodeWithTag("settings.target.card.0.queue_management", useUnmergedTree = true)
                    .assertIsDisplayed()
            }.isSuccess
        }
        // New category navigation must remain inside Settings, not the outer app controller.
        verify(exactly = 0) { navController.navigate(any<String>()) }
    }
}
