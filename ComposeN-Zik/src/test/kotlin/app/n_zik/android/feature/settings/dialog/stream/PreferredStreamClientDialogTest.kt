package app.n_zik.android.feature.settings.dialog.stream

import android.app.Application
import android.content.Context
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.data.settings.preferredStreamClientKey
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w400dp-h800dp")
class PreferredStreamClientDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `each client has one radio action and selecting its label only updates the draft`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val prefs = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        prefs.edit().putString(preferredStreamClientKey, "WEB_REMIX").apply()
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = Typography.fallback,
            thumbnailShape = CircleShape,
            artistThumbnailShape = CircleShape,
            uiRoundnessShape = CircleShape,
        )
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                PreferredStreamClientDialog.DialogBody()
            }
        }
        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        compose.onAllNodes(radio, useUnmergedTree = true).assertCountEquals(2)
        val web = compose.onNodeWithText(context.getString(R.string.network_stream_client_web_remix))
        val android = compose.onNodeWithText(context.getString(R.string.network_stream_client_android_vr))
        web.assert(radio).assertIsSelected()
        android.assert(radio).assertIsNotSelected().performClick()
        android.assertIsSelected()
        web.assertIsNotSelected()
        assertEquals("WEB_REMIX", prefs.getString(preferredStreamClientKey, null))
        compose.onNodeWithText(context.getString(R.string.common_action_reset)).performClick()
        web.assertIsSelected()
    }
}
