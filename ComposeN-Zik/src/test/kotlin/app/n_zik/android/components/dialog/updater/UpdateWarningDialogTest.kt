package app.n_zik.android.components.dialog.updater

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresenceTestBase

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
internal class UpdateWarningDialogTest : DialogPresenceTestBase() {
    private val previousTransition = BuildTransitionWarningDialog.transitionType
    private val previousTransitionActive = BuildTransitionWarningDialog.isActive
    private val previousMajorActive = MajorUpdateWarningDialog.isActive

    @After
    fun restoreWarnings() {
        BuildTransitionWarningDialog.transitionType = previousTransition
        BuildTransitionWarningDialog.isActive = previousTransitionActive
        MajorUpdateWarningDialog.isActive = previousMajorActive
    }

    @Test
    fun `the transition warning requires a payload and confirms only after closing`() {
        val activeAtConfirmation = mutableListOf<Boolean>()
        BuildTransitionWarningDialog.transitionType = null
        BuildTransitionWarningDialog.isActive = true
        dialogPresenceAnimationScenarios.content {
            BuildTransitionWarningDialog.Render { activeAtConfirmation += BuildTransitionWarningDialog.isActive }
        }
        compose.onNodeWithTag("dialogFrameCard").assertDoesNotExist()
        compose.runOnIdle { BuildTransitionWarningDialog.transitionType = "stable-to-beta" }
        dialogPresenceAnimationScenarios.advance()
        compose.onNodeWithText(context.getString(R.string.updates_stable_to_beta_warning_title)).assertExists()
        compose.onNodeWithText(context.getString(R.string.updates_stable_to_beta_warning_message)).assertExists()

        compose.runOnIdle { BuildTransitionWarningDialog.transitionType = "beta-to-stable" }
        dialogPresenceAnimationScenarios.advance(600)
        compose.onNodeWithText(context.getString(R.string.updates_beta_to_stable_warning_title)).assertExists()
        compose.onNodeWithText(context.getString(R.string.updates_beta_to_stable_warning_message)).assertExists()
        compose.onNodeWithText(context.getString(R.string.updates_warning_acknowledge)).performClick()
        compose.runOnIdle { assertEquals(listOf(false), activeAtConfirmation) }
        dialogPresenceAnimationScenarios.advance()
        compose.onNodeWithTag("dialogFrameCard").assertDoesNotExist()
        assertEquals(listOf(false), activeAtConfirmation)
    }

    @Test
    fun `dismissing the major update warning deactivates it before confirming once`() {
        val activeAtConfirmation = mutableListOf<Boolean>()
        MajorUpdateWarningDialog.isActive = true
        dialogPresenceAnimationScenarios.content {
            MajorUpdateWarningDialog.Render { activeAtConfirmation += MajorUpdateWarningDialog.isActive }
        }
        dialogPresenceAnimationScenarios.advance()
        compose.onNodeWithText(context.getString(R.string.updates_major_warning_title, BuildConfig.VERSION_NAME))
            .assertExists()
        compose.onNodeWithText(context.getString(R.string.updates_major_warning_message)).assertExists()
        compose.onNodeWithTag("dialogFrameViewport").performTouchInput { click(Offset(1f, center.y)) }
        compose.runOnIdle { assertEquals(listOf(false), activeAtConfirmation) }
        dialogPresenceAnimationScenarios.advance()
        compose.onNodeWithTag("dialogFrameCard").assertDoesNotExist()
        assertEquals(listOf(false), activeAtConfirmation)
    }
}
