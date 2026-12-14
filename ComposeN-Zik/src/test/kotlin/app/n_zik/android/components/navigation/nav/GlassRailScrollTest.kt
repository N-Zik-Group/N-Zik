package app.n_zik.android.components.navigation.nav

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GlassRailScrollTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `a short rail scrolls past the header to the last control`() {
        var selected = false
        compose.setContent {
            ScrollableNavigationRail(Modifier.height(128.dp)) {
                Spacer(Modifier.height(64.dp))
                repeat(3) { index ->
                    Box(Modifier.size(64.dp).testTag("tab-$index").clickable { selected = index == 2 })
                }
            }
        }
        compose.onNodeWithTag("tab-0").assertIsDisplayed()
        val last = compose.onNodeWithTag("tab-2")
        last.assertIsNotDisplayed()
        last.performScrollTo().assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(selected) }
        compose.onNodeWithTag("tab-0").assertIsNotDisplayed()
    }
}
