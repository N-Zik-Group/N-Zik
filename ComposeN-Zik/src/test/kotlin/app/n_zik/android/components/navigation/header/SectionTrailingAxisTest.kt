package app.n_zik.android.components.navigation.header

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.components.ui.header.Title
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography
import app.n_zik.android.R
import app.n_zik.android.components.glass.policy.GlassQuality
import app.n_zik.android.components.glass.feedback.GlassRippleProvider
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.components.ui.screens.home.feed.sections.HomeSectionTitle
import app.n_zik.android.components.ui.screens.home.quickpicks.recommendations.QuickPicksHeader
import app.n_zik.android.enums.PlayEventsType

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SectionTrailingAxisTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `standalone arrows grouped actions and header share a trailing center`() {
        val glass = mutableStateOf(false)
        val loading = mutableStateOf(false)
        val clicks = IntArray(2)
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shuffleLabel = app.getString(R.string.home_action_shuffle)
        val playLabel = app.getString(R.string.home_action_play_all)
        val sortLabel = app.getString(R.string.library_sort_order_title)
        compose.setContent {
            val settings = GlassSettings(enabled = glass.value, quality = GlassQuality.Performance)
            val shape = RoundedCornerShape(8.dp)
            CompositionLocalProvider(LocalGlassPreviewSettings provides settings,
                LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, shape, shape, shape)) {
                GlassRippleProvider(settings) {
                    Column(Modifier.width(300.dp)) {
                        QuickPicksHeader(
                            PlayEventsType.MostPlayed, {}, { clicks[0]++ }, { clicks[1]++ },
                            isLoading = loading.value,
                        )
                        HomeSectionTitle("Home section", onClick = {})
                        HomeSectionTitle("Quick access", onClick = {}, settingsAction = true)
                        Title("Other section", onClick = {})
                        Box(Modifier.fillMaxWidth().padding(end = headerActionEndPadding(glass.value)),
                            contentAlignment = Alignment.CenterEnd) {
                            Box(Modifier.size(HeaderActionCanvasSize).testTag("profile-canvas"))
                        }
                    }
                }
            }
        }
        for (enabled in listOf(false, true)) {
            compose.runOnIdle { glass.value = enabled }
            val glyphSize = if (enabled) 20.dp else 24.dp
            for (label in listOf(playLabel, shuffleLabel, sortLabel)) {
                compose.onNodeWithContentDescription(label)
                    .assertWidthIsEqualTo(36.dp).assertHeightIsEqualTo(36.dp)
                compose.onNodeWithContentDescription(label, useUnmergedTree = true)
                    .assertWidthIsEqualTo(glyphSize).assertHeightIsEqualTo(glyphSize)
            }
            compose.onNodeWithContentDescription(shuffleLabel).performTouchInput { click(Offset(width - 1f, center.y)) }
            compose.onNodeWithContentDescription(playLabel).performTouchInput { click(Offset(1f, center.y)) }
            val settings = compose.onNodeWithContentDescription(sortLabel, useUnmergedTree = true).getUnclippedBoundsInRoot()
            val play = compose.onNodeWithContentDescription(playLabel).getUnclippedBoundsInRoot()
            val shuffle = compose.onNodeWithContentDescription(shuffleLabel).getUnclippedBoundsInRoot()
            assertTrue(play.left < shuffle.left && shuffle.left < settings.left)
            val expectedCenter = (settings.left + settings.right) / 2
            for (label in listOf("Home section", "Other section")) {
                val arrow = compose.onNodeWithContentDescription(label, useUnmergedTree = true).getUnclippedBoundsInRoot()
                assertEquals(label, expectedCenter, (arrow.left + arrow.right) / 2)
            }
            val gear = compose.onNodeWithContentDescription(app.getString(R.string.home_shortcuts_edit))
                .getUnclippedBoundsInRoot()
            assertEquals(expectedCenter, (gear.left + gear.right) / 2)
            val header = compose.onNodeWithTag("profile-canvas").getUnclippedBoundsInRoot()
            assertEquals(expectedCenter, (header.left + header.right) / 2)
            compose.runOnIdle { loading.value = true }
            assertEquals(settings,
                compose.onNodeWithContentDescription(sortLabel, useUnmergedTree = true).getUnclippedBoundsInRoot())
            compose.onNodeWithContentDescription(shuffleLabel).assertDoesNotExist()
            compose.onNodeWithContentDescription(playLabel).assertDoesNotExist()
            compose.runOnIdle { loading.value = false }
        }
        compose.runOnIdle { assertEquals(listOf(2, 2), clicks.toList()) }
    }
}
