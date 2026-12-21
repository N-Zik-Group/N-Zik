package app.n_zik.android.feature.settings.components.common.registry

import java.time.Duration
import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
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
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.navigation.BurgerMenuSettingsDialog
import app.n_zik.android.feature.settings.components.network.OfflineModeSettingsCard
import app.n_zik.android.feature.settings.components.other.RescueCenterSettingsCard
import app.n_zik.android.feature.settings.components.ui.BurgerMenuSettingsCard
import app.n_zik.android.feature.rescue.screen.RescueActivity
import app.n_zik.android.core.network.offline.fullOfflineModeKey
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.app.shortcuts.ACTION_RESCUE
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.data.settings.preferences

/** Checks that menu settings cards open their dialogs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SettingsNewCardsWiringTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Application = ApplicationProvider.getApplicationContext()

    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    @Before
    fun setUp() {
        // MainApplication is final, so Dependencies.application is a mock wired to this
        // Robolectric app (the dialog host resolves app-wide state through the locator).
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns context
        Dependencies.init(mainApplication)
    }

    @After
    fun tearDown() {
        unmockkAll()
        // The dialog is a process-wide singleton: never carry a stale isActive into the
        // next test.
        BurgerMenuSettingsDialog.hideDialog()
        context.preferences.edit().remove(fullOfflineModeKey).commit()
    }

    private fun content(block: @Composable () -> Unit) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                block()
            }
        }
    }

    @Test
    fun theOfflineModeCardEntryPersistsThePerProfileFlag() {
        content { OfflineModeSettingsCard() }
        composeRule.waitForIdle()

        composeRule
            .onNodeWithText(context.getString(R.string.settings_network_offline_mode_description))
            .performClick()
        composeRule.waitForIdle()

        assertTrue(
            "the card entry must persist the per-profile full offline flag",
            context.preferences.getBoolean(fullOfflineModeKey, false)
        )
    }

    @Test
    fun theRescueCenterCardEntryLaunchesTheRescueActivity() {
        content { RescueCenterSettingsCard() }
        composeRule.waitForIdle()

        composeRule
            .onNodeWithText(context.getString(R.string.recovery_center_description))
            .performClick()
        composeRule.waitForIdle()

        val intent = Shadows.shadowOf(context).getNextStartedActivity()
        assertEquals("the entry must start the rescue activity with the rescue action", ACTION_RESCUE, intent.action)
        assertEquals("the entry must target the Rescue Activity", RescueActivity::class.java.name, intent.component?.className)
    }

    @Test
    fun theBurgerMenuCardOpensTheDialogAndClosesItWhenItLeavesComposition() {
        // The rule's setContent is single-shot (Compose 1.12), so the card stays behind
        // an observed test-side flag a helper button flips after the first assertions.
        var showCard by mutableStateOf(true)
        content {
            Column {
                if (showCard) BurgerMenuSettingsCard()
                TextButton(onClick = { showCard = false }) {
                    Text("hide card")
                }
            }
        }
        composeRule.waitForIdle()

        composeRule
            .onNodeWithText(context.getString(R.string.settings_navigation_menu_customization_description))
            .performClick()
        composeRule.waitForIdle()
        assertTrue("the card entry must open the customizer dialog", BurgerMenuSettingsDialog.isActive)

        // Dispatch a semantic click because the animated section leaves no button area.
        composeRule
            .onNode(hasClickAction() and hasText("hide card"))
            .performSemanticsAction(SemanticsActions.OnClick)
        // Advance the frozen clock so removal triggers dialog disposal.
        val deadline = System.currentTimeMillis() + 15_000
        while (BurgerMenuSettingsDialog.isActive && System.currentTimeMillis() < deadline) {
            composeRule.mainClock.advanceTimeBy(250)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
        }
        assertFalse(
            "removing the card from composition must close the dialog (the onDispose contract)",
            BurgerMenuSettingsDialog.isActive
        )
    }
}
