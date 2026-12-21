package app.n_zik.android.design.loading

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ItemTextPlaceholderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `blank or missing titles keep a visible block in the same slot`() {
        val titles = listOf(null, "", "  ")
        val widths = IntArray(titles.size)
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            CompositionLocalProvider(
                LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, shape, shape, shape),
            ) {
                Column(Modifier.width(200.dp)) {
                    titles.forEachIndexed { index, title ->
                        ItemTextPlaceholder(title, TextStyle(fontSize = 16.sp),
                            Modifier.onSizeChanged { widths[index] = it.width })
                    }
                }
            }
        }
        compose.runOnIdle {
            assertTrue(widths[0] > 0)
            assertEquals(listOf(widths[0], widths[0], widths[0]), widths.toList())
        }
    }
}
