package app.n_zik.android.feature.settings.components.general

import app.n_zik.android.data.settings.autoLoadSongsInQueueKey
import app.n_zik.android.data.settings.isPauseOnVolumeZeroEnabledKey
import app.n_zik.android.data.settings.pauseOnHeadphoneDisconnectKey
import app.n_zik.android.data.settings.resumePlaybackWhenDeviceConnectedKey
import app.n_zik.android.data.settings.skipMediaOnErrorKey
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.content.pm.ShortcutManager
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEditable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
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
import app.n_zik.android.Dependencies
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.navigation.AppShortcutsSettingsDialog
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.design.state.persist.findActivityNullable
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.app.shortcuts.SHORTCUT_ALBUMS_ID
import app.n_zik.android.app.shortcuts.appShortcutsEnabledKey
import app.n_zik.android.app.shortcuts.launcherShortcutsNeedRetry
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.design.toast.ToastRelay
import app.n_zik.android.data.settings.enablePictureInPictureAutoKey
import app.n_zik.android.data.settings.enablePictureInPictureKey
import app.n_zik.android.data.settings.crossfadeEnabledKey
import app.n_zik.android.data.settings.playbackFadeAudioDurationKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.core.formatting.secondsLabel

/** Checks general settings search and card wiring. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class GeneralSettingsWiringTest {

    private val generalSettingsCardScenarios by lazy {
        GeneralSettingsCardScenarios(
            composeRule,
            context,
            appearance,
        )
    }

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
        val master = composeRule.onNodeWithText(context.getString(R.string.settings_enable_pip))
        composeRule.mainClock.autoAdvance = false
        master.performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        composeRule.runOnUiThread {
            assertFalse(context.preferences.getBoolean(enablePictureInPictureKey, true))
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeBy(64)

        master.assertIsOff()
        automatic.assertDoesNotExist()
        composeRule.onRoot().performTouchInput { click(position) }
        assertFalse(context.preferences.getBoolean(enablePictureInPictureAutoKey, false))
        composeRule.mainClock.advanceTimeBy(250)
    }

    @Test
    fun launcherRefusalKeepsSavedChoicesAvailableForRetry() {
        val manager = mockk<ShortcutManager>()
        every { manager.setDynamicShortcuts(any()) } returnsMany listOf(false, true)
        var refused = false
        val warning = context.getString(R.string.settings_launcher_shortcuts_apply_failed)
        val listener = ToastRelay.Listener {
            if (it.kind == ToastRelay.Kind.WARNING && it.message == warning) refused = true
        }
        ToastRelay.addListener(listener)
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
            val albums = context.getString(R.string.library_albums_title)
            composeRule.waitUntil(5_000) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithText(albums).fetchSemanticsNodes().size == 1
            }
            composeRule.onNodeWithText(albums).performClick()
            val apply = composeRule.onNodeWithText(context.getString(R.string.common_action_apply))
            apply.performClick()
            composeRule.waitUntil(5_000) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                refused
            }
            composeRule.runOnIdle {
                assertTrue(AppShortcutsSettingsDialog.isActive)
                assertTrue(launcherShortcutsNeedRetry)
                val saved = requireNotNull(context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
                    .getString(appShortcutsEnabledKey, null))
                assertFalse(SHORTCUT_ALBUMS_ID in saved.split(','))
            }
            apply.performClick()
            composeRule.waitUntil(5_000) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                !AppShortcutsSettingsDialog.isActive
            }
            composeRule.runOnIdle {
                assertFalse(AppShortcutsSettingsDialog.isActive)
                assertFalse(launcherShortcutsNeedRetry)
            }
            verify(exactly = 2) { manager.setDynamicShortcuts(any()) }
        } finally {
            ToastRelay.removeListener(listener)
            composeRule.runOnIdle { AppShortcutsSettingsDialog.hideDialog() }
        }
    }

    @Test fun pauseResumeFadeDefaultsTo300ms() {
        generalSettingsCardScenarios.showSelectedCard(R.string.common_playback_section_title)
        val duration = context.getString(R.string.common_duration_milliseconds_format, 300L)
        composeRule.onNodeWithText(context.getString(R.string.settings_current_value, duration))
            .performScrollTo().assertExists()
    }

    @Test fun pauseResumeFadeRestoresTheLegacyDurationAndWorksWithoutCrossfade() {
        context.preferences.edit()
            .putString(playbackFadeAudioDurationKey, "500ms")
            .putBoolean(crossfadeEnabledKey, false)
            .commit()
        generalSettingsCardScenarios.showSelectedCard(R.string.common_playback_section_title)
        fun duration(ms: Long) = context.getString(R.string.common_duration_milliseconds_format, ms)
        composeRule.onNodeWithText(context.getString(R.string.settings_current_value, duration(500)))
            .performScrollTo().assertExists()
        generalSettingsCardScenarios.clickRowByDescription(R.string.settings_playback_pause_resume_fade_description)
        composeRule.onNodeWithText(duration(200)).performScrollTo().performClick()
        composeRule.runOnIdle {
            assertTrue(context.preferences.getString(playbackFadeAudioDurationKey, null) == "200ms")
            assertFalse(context.preferences.getBoolean(crossfadeEnabledKey, true))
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
        assertTrue(generalSettingsCardScenarios.cardTitleIsShown(R.string.common_playback_section_title))
        assertTrue(!generalSettingsCardScenarios.cardTitleIsShown(R.string.settings_languages_title))
        assertTrue(!generalSettingsCardScenarios.cardTitleIsShown(R.string.settings_reset))
    }

    @Test
    fun theGeneralTabShowsAllTenCards() {
        generalSettingsCardScenarios.showGeneralTab()

        composeRule
            .onNodeWithText(context.getString(R.string.settings_general_title), substring = false)
            .fetchSemanticsNode()
        composeRule
            .onNodeWithText(context.getString(R.string.settings_general_page_description), substring = false)
            .fetchSemanticsNode()

        generalSettingsCardScenarios.cardTitles.forEach { titleRes ->
            assertTrue(
                "the card '${context.getString(titleRes)}' must be composed with an empty search",
                generalSettingsCardScenarios.cardTitleIsShown(titleRes)
            )
        }
    }

    @Test
    fun theTabSearchFiltersTheCardsToTheMatchingOne() =
        generalSettingsCardScenarios.theTabSearchFiltersTheCardsToTheMatchingOne()

    @Test
    fun thePipFocusScrollsThePipCardIntoView() =
        generalSettingsCardScenarios.thePipFocusScrollsThePipCardIntoView()

    @Test
    fun restartBarStaysPendingOnFailureAndClearsOnSuccess() {
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        every { binder.canRestartFromSettings } returns true
        lateinit var completeRestart: (Boolean) -> Unit
        generalSettingsCardScenarios.showGeneralTab(binder = binder, restartPlayer = { requestedBinder, _, _, onComplete ->
            requestedBinder.restartForegroundOrStop()
            completeRestart = onComplete
        })

        // The auto-load entry sets restartService when toggled.
        generalSettingsCardScenarios.clickRowByDescription(R.string.player_auto_load_songs_in_queue_description)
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
        generalSettingsCardScenarios.showGeneralTab()

        generalSettingsCardScenarios.clickRowByDescription(R.string.settings_restore_default_settings)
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
        generalSettingsCardScenarios.showSelectedCard(R.string.settings_queue_management_title)
        composeRule.waitForIdle()
        assertTrue(!generalSettingsCardScenarios.cardTitleIsShown(R.string.player_controls))
        generalSettingsCardScenarios.clickRowByDescription(R.string.player_auto_load_songs_in_queue_description)
        composeRule.waitForIdle()
        assertTrue(!context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
            .getBoolean(autoLoadSongsInQueueKey, true))
        assertTrue(composeRule.onAllNodesWithText(context.getString(R.string.settings_player_action_restart_service))
            .fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun playbackAutomationKeepsDefaultsAndWritesOriginalPreferences() {
        generalSettingsCardScenarios.showSelectedCard(R.string.common_playback_section_title)
        val preferences = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        assertTrue(!generalSettingsCardScenarios.cardTitleIsShown(R.string.settings_app_behavior_title))
        assertTrue(!generalSettingsCardScenarios.cardTitleIsShown(R.string.player_controls))
        generalSettingsCardScenarios.clickRowByDescription(R.string.settings_playback_resume_on_connection_description)
        generalSettingsCardScenarios.clickRowByDescription(R.string.settings_playback_skip_on_error_description)
        generalSettingsCardScenarios.clickRowByDescription(R.string.settings_playback_pause_at_zero_volume_description)
        generalSettingsCardScenarios.clickRowByDescription(R.string.settings_playback_pause_on_headphone_disconnect_description)
        composeRule.waitForIdle()
        assertTrue(preferences.getBoolean(resumePlaybackWhenDeviceConnectedKey, false))
        assertTrue(preferences.getBoolean(skipMediaOnErrorKey, false))
        assertTrue(preferences.getBoolean(isPauseOnVolumeZeroEnabledKey, false))
        assertTrue(!preferences.getBoolean(pauseOnHeadphoneDisconnectKey, true))
        composeRule.onAllNodesWithText(context.getString(R.string.settings_player_action_restart_service)).assertCountEquals(1)
    }

    @Test
    fun persistentQueueKeepsResumeOnStartConditionalWithoutResettingItsPreference() =
        generalSettingsCardScenarios.persistentQueueKeepsResumeOnStartConditionalWithoutResettingItsPreference()

}
