package app.n_zik.android.feature.settings.dialog.sync

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SyncStatusDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `status and operation name are exposed together even without detail`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = CircleShape,
            uiRoundnessShape = CircleShape,
            artistThumbnailShape = CircleShape,
        )
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                SyncStatusDialog.DialogBody()
            }
        }
        compose.onNodeWithText(app.getString(R.string.sync_likes)).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, app.getString(R.string.sync_status_idle))
        )
    }

    @Test
    fun `each operation state has a localized accessibility label independent of details`() {
        assertEquals(R.string.sync_running_status, syncItemStateLabel("syncing"))
        assertEquals(R.string.sync_status_idle, syncItemStateLabel("idle"))
        assertEquals(R.string.sync_failed, syncItemStateLabel("error"))
        assertEquals(R.string.common_unknown, syncItemStateLabel("unknown"))
    }
}
