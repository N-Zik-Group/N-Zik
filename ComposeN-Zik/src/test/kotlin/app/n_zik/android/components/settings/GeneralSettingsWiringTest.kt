package app.n_zik.android.components.settings

import androidx.compose.foundation.layout.WindowInsets
import android.app.Activity
import android.content.pm.PackageManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import app.n_zik.android.compose.persist.findActivityNullable
import app.n_zik.android.components.settings.general.GeneralPipCard
import app.n_zik.android.components.settings.common.LocalSettingsPlayerRestart
import app.n_zik.android.components.settings.common.LocalSettingsPlayerRestartState
import app.n_zik.android.components.settings.common.SettingsPlayerRestartState
import app.n_zik.android.components.settings.common.RestartPlayerService
import app.n_zik.android.components.settings.common.SettingsPlayerRestart

import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.playback.services.PlayerServiceModern

import app.n_zik.android.components.settings.general.GeneralSettingsContent
import app.n_zik.android.components.tab.Search
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ShortcutManager
import android.os.Looper
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.isEditable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.enums.FontType
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.components.settings.general.GeneralSettings
import app.n_zik.android.components.dialog.settings.AppShortcutsSettingsDialog
import app.n_zik.android.shortcuts.SHORTCUT_ALBUMS_ID
import app.n_zik.android.shortcuts.appShortcutsEnabledKey
import app.n_zik.android.shortcuts.launcherShortcutsNeedRetry
import app.n_zik.android.utils.enablePictureInPictureAutoKey
import app.n_zik.android.utils.enablePictureInPictureKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.secondsLabel
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Wiring tests for the n_zik General settings tab (spec-settings-global-page,
 * rows GENERAL_PARITY, GENERAL_SEARCH, ENTRY_DEEPLINK, RESTART_FLAGS, RESET,
 * SHORTCUTS_DIALOG): with an empty search the tab composes its 10 cards; the
 * tab-level search filters the cards through the registry; the `pip` focus
 * scrolls the PiP card into view; toggling a setting that needs a service
 * restart (or tapping the reset) shows the tab-level restart bar, and
 * restarting clears it.
 *
 * JUnit 4 + [RobolectricTestRunner] through the project's junit-vintage-engine
 * on the JUnit 5 platform (`createComposeRule()` only works with JUnit 4),
 * with the plain [Application] so the app's heavy init is skipped. The cards'
 * entry/exit animations are finite, so the clock self-advances and the tests
 * settle with `waitForIdle()`; only the focus-scroll test freezes the clock
 * and pumps it by hand (same harness as
 * [app.n_zik.android.legacyoffmain.ui.screens.settings.BurgerMenuFocusScrollTest]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class GeneralSettingsWiringTest {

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

    @Before
    fun setUp() {
        context.getSharedPreferences("preferences", Context.MODE_PRIVATE).edit().clear().commit()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns context
        Dependencies.init(mainApplication)
    }

    private fun showGeneralTab(
        focus: String = "",
        binder: PlayerServiceModern.Binder? = null,
        restartPlayer: SettingsPlayerRestart? = null,
    ) {
        val restartState = SettingsPlayerRestartState()
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalPlayerServiceBinder provides binder,
                LocalSettingsPlayerRestart provides restartPlayer,
                LocalSettingsPlayerRestartState provides restartState,
                LocalAppearance provides appearance,
            ) {
                GeneralSettings(focus = focus)
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `manual PiP opens from settings when enabled on a supported device`() {
        Shadows.shadowOf(context.packageManager)
            .setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true)
        lateinit var activity: Activity
        composeRule.setContent {
            activity = requireNotNull(LocalContext.current.findActivityNullable())
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GeneralPipCard(true, false, {}, {}, {})
                }
            }
        }

        val open = composeRule.onNodeWithText(context.getString(R.string.settings_picture_in_picture_open))
        open.assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.settings_enable_pip)).performClick()
        open.performScrollTo().performTouchInput { click() }
        composeRule.runOnIdle { assertTrue(activity.isInPictureInPictureMode) }
    }

    @Test
    fun `automatic PiP loses its action while the disabled controls are animating out`() {
        Shadows.shadowOf(context.packageManager)
            .setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true)
        context.preferences.edit().putBoolean(enablePictureInPictureKey, true).commit()
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GeneralPipCard(
                        visible = true,
                        restartActivity = false,
                        onRestartActivitySet = {},
                        onRestartActivityClear = {},
                        onCardTopYChanged = {},
                    )
                }
            }
        }
        val automatic = composeRule.onNodeWithText(context.getString(R.string.settings_enable_pip_auto))
        val position = automatic.fetchSemanticsNode().boundsInRoot.center
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText(context.getString(R.string.settings_enable_pip)).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeRule.mainClock.advanceTimeBy(64)

        automatic.assertDoesNotExist()
        composeRule.onRoot().performTouchInput { click(position) }
        assertFalse(context.preferences.getBoolean(enablePictureInPictureAutoKey, false))
        composeRule.mainClock.advanceTimeBy(250)
    }

    /**
     * Drives the frozen Compose clock and the Robolectric main looper until
     * [condition] holds (or [timeoutMs] elapses). No `waitForIdle` in the loop:
     * on a frozen clock a pending entry animation keeps it from ever settling,
     * so the loop would block forever - advancing the clock IS the pump.
     * [label] is reported on timeout.
     */
    private fun pumpUntil(label: String, timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            composeRule.mainClock.advanceTimeBy(250)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            if (condition()) return
        }
        assertTrue("[$label] not met within ${timeoutMs}ms", condition())
    }

    private val cardTitles: List<Int> = listOf(
        R.string.settings_languages_title,
        R.string.common_playback_section_title,
        R.string.player_controls,
        R.string.settings_queue_management_title,
        R.string.settings_app_behavior_title,
        R.string.audio_effects,
        R.string.settings_gestures_title,
        R.string.settings_picture_in_picture_title,
        R.string.settings_launcher_shortcuts_title,
        R.string.settings_reset,
    )

    private fun cardTitleIsShown(titleRes: Int): Boolean =
        composeRule
            .onAllNodesWithText(context.getString(titleRes), substring = false, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .isNotEmpty()

    /**
     * Clicks the unique row carrying the given description. In the merged
     * tree the clickable row node merges its descendant texts (title +
     * description), and the description strings are unique per row, so the
     * merged node is the row itself. The row can be below the 640px viewport:
     * `performScrollTo` first, otherwise the touch lands outside the window
     * and the click never fires.
     */
    private fun clickRowByDescription(descriptionRes: Int) {
        composeRule
            .onNodeWithText(context.getString(descriptionRes))
            .performScrollTo()
            .performClick()
    }

    @Test
    fun launcherRefusalKeepsSavedChoicesAvailableForRetry() {
        val manager = mockk<ShortcutManager>()
        every { manager.setDynamicShortcuts(any()) } returnsMany listOf(false, true)
        try {
            composeRule.setContent {
                val activity = LocalContext.current
                val launcherContext = androidx.compose.runtime.remember(activity) {
                    object : ContextWrapper(activity) {
                        override fun getSystemService(name: String): Any? =
                            if (name == Context.SHORTCUT_SERVICE) manager else super.getSystemService(name)
                    }
                }
                CompositionLocalProvider(LocalAppearance provides appearance, LocalContext provides launcherContext) {
                    AppShortcutsSettingsDialog.Render()
                }
            }
            composeRule.runOnIdle { AppShortcutsSettingsDialog.showDialog() }
            composeRule.onNodeWithText(context.getString(R.string.library_albums_title)).performClick()
            val apply = composeRule.onNodeWithText(context.getString(R.string.common_action_apply))
            apply.performClick()
            composeRule.runOnIdle {
                assertTrue(AppShortcutsSettingsDialog.isActive)
                assertTrue(launcherShortcutsNeedRetry)
                val saved = requireNotNull(context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
                    .getString(appShortcutsEnabledKey, null))
                assertFalse(SHORTCUT_ALBUMS_ID in saved.split(','))
            }
            apply.performClick()
            composeRule.runOnIdle {
                assertFalse(AppShortcutsSettingsDialog.isActive)
                assertFalse(launcherShortcutsNeedRetry)
            }
            verify(exactly = 2) { manager.setDynamicShortcuts(any()) }
        } finally {
            composeRule.runOnIdle { AppShortcutsSettingsDialog.hideDialog() }
        }
    }

    @Test fun selectedContentDoesNotNestThePageShell() {
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GeneralSettingsContent(
                        search = Search(initialVisible = true),
                        selectedCards = setOf(R.string.common_playback_section_title),
                        cardModifier = { Modifier.testTag("general.selected") },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("general.selected").assertExists()
        val defaultThreshold = secondsLabel(3, context.resources.configuration.locales[0])
        composeRule.onNode(
            hasText(context.getString(R.string.settings_playback_previous_restart_threshold_label)) and
                hasText(context.getString(R.string.settings_current_value, defaultThreshold))
        ).assertExists()
        composeRule.onAllNodes(isEditable()).assertCountEquals(0)
        assertTrue(cardTitleIsShown(R.string.common_playback_section_title))
        assertTrue(!cardTitleIsShown(R.string.settings_languages_title))
        assertTrue(!cardTitleIsShown(R.string.settings_reset))
    }

    @Test
    fun theGeneralTabShowsAllTenCards() {
        showGeneralTab()

        composeRule
            .onNodeWithText(context.getString(R.string.settings_general_title), substring = false)
            .fetchSemanticsNode()
        composeRule
            .onNodeWithText(context.getString(R.string.settings_general_page_description), substring = false)
            .fetchSemanticsNode()

        cardTitles.forEach { titleRes ->
            assertTrue(
                "the card '${context.getString(titleRes)}' must be composed with an empty search",
                cardTitleIsShown(titleRes)
            )
        }
    }

    @Test
    fun theTabSearchFiltersTheCardsToTheMatchingOne() {
        showGeneralTab()

        composeRule
            .onNode(isEditable())
            .performTextInput(context.getString(R.string.settings_audio_skip_silence_label))
        composeRule.waitForIdle()

        assertTrue(
            "the card whose keywords match the query must stay",
            cardTitleIsShown(R.string.audio_effects)
        )
        assertTrue(
            "a non-matching card must be filtered out",
            !cardTitleIsShown(R.string.settings_languages_title)
        )
        assertTrue(
            "a non-matching card must be filtered out",
            !cardTitleIsShown(R.string.common_playback_section_title)
        )
    }

    @Test
    fun thePipFocusScrollsThePipCardIntoView() {
        // The burger long press deep-links to settings?tab=0&focus=pip; the tab
        // must scroll until the PiP card is in view. The frozen clock drives the
        // scroll animation by hand (see the class KDoc).
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                GeneralSettings(focus = "pip")
            }
        }

        val pipTitles = composeRule.onAllNodesWithText(
            context.getString(R.string.settings_picture_in_picture_title),
            substring = false,
            useUnmergedTree = true
        )
        pumpUntil("the focused PiP card is scrolled into the viewport", 30_000) {
            val nodes = runCatching { pipTitles.fetchSemanticsNodes() }.getOrDefault(emptyList())
            nodes.any { it.boundsInRoot.height > 0f && it.boundsInRoot.top in 0f..640f }
        }

        val nodes = pipTitles.fetchSemanticsNodes()
        assertTrue(
            "the focused PiP card must be inside the 640px viewport",
            nodes.any { it.boundsInRoot.top in 0f..640f }
        )
    }

    @Test
    fun restartBarStaysPendingOnFailureAndClearsOnSuccess() {
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        every { binder.canRestartFromSettings } returns true
        lateinit var completeRestart: (Boolean) -> Unit
        showGeneralTab(binder = binder, restartPlayer = { requestedBinder, _, _, onComplete ->
            requestedBinder.restartForegroundOrStop()
            completeRestart = onComplete
        })

        // The auto-load entry sets restartService when toggled.
        clickRowByDescription(R.string.player_auto_load_songs_in_queue_description)
        composeRule.waitForIdle()

        assertTrue(
            "a setting that needs a service restart must show the tab-level restart bar",
            composeRule
                .onAllNodesWithText(context.getString(R.string.settings_player_action_restart_service))
                .fetchSemanticsNodes()
                .isNotEmpty()
        )

        composeRule
            .onAllNodesWithText(context.getString(R.string.settings_player_action_restart_service))[0]
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        verify(exactly = 1) { binder.restartForegroundOrStop() }
        val restartAction = composeRule.onNodeWithText(context.getString(R.string.settings_player_action_restart_service))
        restartAction.assertIsNotEnabled()
        composeRule.runOnIdle { completeRestart(false) }
        restartAction.assertIsEnabled()
        restartAction.performSemanticsAction(SemanticsActions.OnClick)
        restartAction.assertIsNotEnabled()
        verify(exactly = 2) { binder.restartForegroundOrStop() }
        composeRule.runOnIdle { completeRestart(true) }
        composeRule.waitForIdle()
        assertTrue(
            "restarting must clear the restart bar",
            composeRule
                .onAllNodesWithText(context.getString(R.string.settings_player_action_restart_service))
                .fetchSemanticsNodes()
                .isEmpty()
        )
    }

    @Test
    fun theResetEntryRestoresDefaultsAndShowsTheRestartBar() {
        showGeneralTab()

        clickRowByDescription(R.string.settings_restore_default_settings)
        composeRule.onNode(
            hasText(context.getString(R.string.common_action_reset)) and hasClickAction() and
                hasAnyAncestor(hasTestTag("dialogFrameFooter")),
        ).performClick()
        composeRule.waitForIdle()

        assertTrue(
            "the reset must trigger the tab-level restart bar",
            composeRule
                .onAllNodesWithText(context.getString(R.string.settings_player_action_restart_service))
                .fetchSemanticsNodes()
                .isNotEmpty()
        )
    }
    @Test fun autoLoadRemainsFunctionalWhenOnlyQueueManagementIsComposed() {
        showSelectedCard(R.string.settings_queue_management_title)
        composeRule.waitForIdle()
        assertTrue(!cardTitleIsShown(R.string.player_controls))
        clickRowByDescription(R.string.player_auto_load_songs_in_queue_description)
        composeRule.waitForIdle()
        assertTrue(!context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
            .getBoolean(app.n_zik.android.utils.autoLoadSongsInQueueKey, true))
        assertTrue(composeRule.onAllNodesWithText(context.getString(R.string.settings_player_action_restart_service))
            .fetchSemanticsNodes().isNotEmpty())
    }

    private fun showSelectedCard(titleRes: Int) {
        val restartState = SettingsPlayerRestartState()
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides appearance,
                LocalSettingsPlayerRestartState provides restartState,
            ) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GeneralSettingsContent(
                        search = Search(initialVisible = false),
                        selectedCards = setOf(titleRes),
                    )
                    RestartPlayerService()
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun playbackAutomationKeepsDefaultsAndWritesOriginalPreferences() {
        showSelectedCard(R.string.common_playback_section_title)
        val preferences = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        assertTrue(!cardTitleIsShown(R.string.settings_app_behavior_title))
        assertTrue(!cardTitleIsShown(R.string.player_controls))
        clickRowByDescription(R.string.settings_playback_resume_on_connection_description)
        clickRowByDescription(R.string.settings_playback_skip_on_error_description)
        clickRowByDescription(R.string.settings_playback_pause_at_zero_volume_description)
        clickRowByDescription(R.string.settings_playback_pause_on_headphone_disconnect_description)
        composeRule.waitForIdle()
        assertTrue(preferences.getBoolean(app.n_zik.android.utils.resumePlaybackWhenDeviceConnectedKey, false))
        assertTrue(preferences.getBoolean(app.n_zik.android.utils.skipMediaOnErrorKey, false))
        assertTrue(preferences.getBoolean(app.n_zik.android.utils.isPauseOnVolumeZeroEnabledKey, false))
        assertTrue(!preferences.getBoolean(app.n_zik.android.utils.pauseOnHeadphoneDisconnectKey, true))
        composeRule.onAllNodesWithText(context.getString(R.string.settings_player_action_restart_service)).assertCountEquals(1)
    }

    @Test
    fun persistentQueueKeepsResumeOnStartConditionalWithoutResettingItsPreference() {
        showSelectedCard(R.string.settings_queue_management_title)
        val preferences = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        val resumeDescription = context.getString(R.string.settings_playback_resume_on_start_description)
        composeRule.onAllNodesWithText(resumeDescription).assertCountEquals(0)
        clickRowByDescription(R.string.settings_player_persistent_queue_description)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(resumeDescription).assertCountEquals(1)
        clickRowByDescription(R.string.settings_playback_resume_on_start_description)
        composeRule.waitForIdle()
        assertTrue(preferences.getBoolean(app.n_zik.android.utils.persistentQueueKey, false))
        assertTrue(preferences.getBoolean(app.n_zik.android.utils.resumePlaybackOnStartKey, false))
        composeRule.onAllNodesWithText(context.getString(R.string.settings_player_action_restart_service)).assertCountEquals(1)
        clickRowByDescription(R.string.settings_player_persistent_queue_description)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(resumeDescription).assertCountEquals(0)
        assertTrue(!preferences.getBoolean(app.n_zik.android.utils.persistentQueueKey, true))
        assertTrue(preferences.getBoolean(app.n_zik.android.utils.resumePlaybackOnStartKey, false))
    }

}
