package app.n_zik.android.feature.settings.components.ai

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.R
import app.n_zik.android.feature.rewind.data.scheduleRewindWork
import app.n_zik.android.data.settings.DataStoreUtils
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import app.n_zik.android.feature.settings.components.accounts.AccountsSettingsEmbeddingWiringTest

/**
 * Regression tests for the rewind card overlap (user report, spec-customizable-burger-menu
 * manual testing): when the three cards of [RewindSettingsCard] leaked out as direct
 * children of the host's measurement Box, the Box stacked all three on top of each other
 * and the lower cards bled through the upper one. The cards are now wrapped in their own
 * Column, so the first card's entries must be clickable at their own position: a click on
 * the yearly recap entry must toggle ITS preference, not a covered row of another card.
 *
 * Harness: the real card under Robolectric, appearance provided by the shared
 * [LocalAppearance] (same template as [AccountsSettingsEmbeddingWiringTest]); all
 * preferences read their defaults (feature on, every card visible).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class RewindSettingsCardLayoutTest {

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
    fun stubWorkScheduling() {
        mockkStatic("app.n_zik.android.feature.rewind.data.RewindWorkSchedulingKt")
        every { scheduleRewindWork(any(), any()) } returns Unit
    }

    @After
    fun resetPreferences() {
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, true)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_ENABLED, true)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_ENABLED, true)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, true)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, true)
        unmockkStatic("app.n_zik.android.feature.rewind.data.RewindWorkSchedulingKt")
    }

    private fun advanceExitAfterDisable(key: String) {
        // Deliver the preference listener and publish its snapshot write before the frozen clock ticks.
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.runOnUiThread {
            assertFalse(DataStoreUtils.getBoolean(context, key, true))
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeBy(64)
        composeRule.waitForIdle()
    }

    @Test
    fun `clicking the yearly recap entry toggles its own preference`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RewindSettingsCard()
                }
            }
        }
        composeRule.waitForIdle()

        val monthly = composeRule.onNodeWithText(context.getString(R.string.rewind_settings_monthly))
        val yearly = composeRule.onNodeWithText(context.getString(R.string.rewind_settings_yearly))
        yearly.performScrollTo().assertIsDisplayed()
        assertTrue(monthly.fetchSemanticsNode().positionInRoot.y < yearly.fetchSemanticsNode().positionInRoot.y)
        yearly.performClick()
        composeRule.waitForIdle()

        assertFalse(
            "the yearly recap entry must toggle its own preference; if another card covered " +
                "it, the click lands on the wrong row instead",
            DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_ENABLED, true)
        )
    }

    @Test
    fun `notifications are hidden when no recap or playlist is enabled`() {
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, true)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_ENABLED, false)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_ENABLED, false)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, false)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, false)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RewindSettingsCard()
                }
            }
        }

        val notifications = composeRule.onNodeWithText(context.getString(R.string.rewind_settings_notifications))
        notifications.assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.rewind_settings_monthly))
            .performScrollTo().performClick()
        notifications.performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `monthly playlist notification leaves accessibility during its exit animation`() {
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, true)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, true)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, true)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RewindSettingsCard()
                }
            }
        }

        val monthlyNotification = composeRule.onNodeWithText(
            context.getString(R.string.rewind_settings_playlists_monthly_notification),
        )
        monthlyNotification.performScrollTo().assertIsDisplayed()
        val monthlyPlaylist = composeRule
            .onNodeWithText(context.getString(R.string.rewind_settings_playlists_monthly))
            .performScrollTo()

        composeRule.mainClock.autoAdvance = false
        monthlyPlaylist.performClick()
        advanceExitAfterDisable(DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED)

        monthlyNotification.assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.rewind_settings_playlists_yearly_notification))
            .assertExists()
    }

    @Test
    fun `the open row is absent without the callback and fires it when provided`() {
        // The rule's setContent is single-shot (Compose 1.12), so the callback is an
        // observed state the test flips after the first assertions.
        val callback = mutableStateOf<(() -> Unit)?>(null)
        var opens = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RewindSettingsCard(onOpenRewind = callback.value)
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.modules_open)).assertDoesNotExist()

        callback.value = { opens++ }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.rewind_open_desc)).performScrollTo().assertIsDisplayed()
        composeRule
            .onNodeWithText(context.getString(R.string.modules_open))
            .performClick()
        composeRule.waitForIdle()

        assertEquals("a click on the open row must fire the navigation callback", 1, opens)
    }

    @Test
    fun `disabled rewind can be enabled in place without overwriting playlist choices`() {
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, false)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, false)
        DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, true)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RewindSettingsCard(onOpenRewind = { error("The switch should not open Rewind") })
                }
            }
        }
        composeRule.waitForIdle()

        val toggle = composeRule.onNodeWithText(context.getString(R.string.rewind_settings_enabled))
        val yearly = composeRule.onNodeWithText(context.getString(R.string.rewind_settings_yearly))
        toggle.assertIsDisplayed()
        yearly.assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.rewind_settings_notifications)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.rewind_settings_playlists_title)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.modules_open)).assertDoesNotExist()

        toggle.performClick()
        composeRule.waitForIdle()
        yearly.performScrollTo().assertIsDisplayed()
        composeRule.runOnIdle {
            assertTrue(DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, false))
            assertFalse(DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, true))
            assertTrue(DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, false))
        }

        toggle.performScrollTo()
        composeRule.mainClock.autoAdvance = false
        toggle.performClick()
        advanceExitAfterDisable(DataStoreUtils.KEY_REWIND_ENABLED)
        assertFalse(DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, true))
        yearly.assertDoesNotExist()

        composeRule.mainClock.advanceTimeBy(250)
        yearly.assertDoesNotExist()
        composeRule.runOnIdle {
            assertFalse(DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, true))
            assertFalse(DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, true))
            assertTrue(DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, false))
        }
    }
}
