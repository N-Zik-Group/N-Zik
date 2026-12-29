package app.n_zik.android.feature.player.components.layout

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.feature.player.components.actions.PlayerActionSlot
import app.n_zik.android.feature.player.components.actions.PlayerActionToolbar
import app.n_zik.android.feature.player.components.actions.rememberPlayerActionToolbarLayout
import app.n_zik.android.feature.player.components.controls.LocalPlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.PlayerTransportCenter
import app.n_zik.android.feature.player.components.controls.PlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.playerTransportGeometryHost
import app.n_zik.android.feature.player.components.information.PlayerInformationGlassBlock
import app.n_zik.android.feature.player.components.information.PlayerInformationGlassRegion
import app.n_zik.android.feature.player.screen.controls.PlayerPortraitTransportStack

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class, qualifiers = "w420dp-h960dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerGlassTransportCenterTest {
    @get:Rule val compose = createComposeRule()
    private val preferences get() = ApplicationProvider.getApplicationContext<Application>().preferences
    private val sizes = listOf(46.dp, 46.dp, 100.dp, 46.dp, 46.dp)

    @After fun cleanup() {
        preferences.edit().clear().commit()
    }

    @Test
    fun fiveTouchTargetsCenterBetweenTheGlassEdgesEvenWhenArtworkUsesAllRemainingSpace() {
        preferences.edit().clear().putBoolean(glassEnabledKey, true).commit()
        val height = mutableStateOf(560.dp)
        compose.setContent {
            PortraitArtworkAppearance { PlayerScene(height.value) }
        }
        for (available in listOf(560.dp, 900.dp, 620.dp)) {
            compose.runOnIdle { height.value = available }
            compose.waitForIdle()
            val above = bounds("player.informationBlock.surface").bottom
            val below = bounds("player.actionToolbar.material").top
            val row = bounds("transport")
            assertTrue("The whole touch row clears the plate at $available", row.top >= above - 1f)
            assertTrue("The toolbar stays clear at $available", row.bottom <= below + 1f)
            assertEquals("Visible margins at $available", row.top - above, below - row.bottom, 2f)
            sizes.forEachIndexed { index, side ->
                val tag = "button.$index"
                compose.onNodeWithTag(tag, useUnmergedTree = true).assertHasClickAction()
                val button = bounds(tag)
                val px = with(compose.density) { side.toPx() }
                assertEquals("Tap width $tag", px, button.width, 1f)
                assertEquals("Tap height $tag", px, button.height, 1f)
                assertEquals("Center $tag", (above + below) / 2f, button.center.y, 1.5f)
            }
        }
    }

    private fun bounds(tag: String) =
        compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    @Composable
    private fun PlayerScene(height: Dp) {
        CompositionLocalProvider(LocalPlayerTransportGeometry provides remember { PlayerTransportGeometry() }) {
            PlayerGlassBudgetLayout(
                enabled = true,
                prioritizeArtwork = true,
                informationGap = playerPortraitInformationGap(),
                modifier = Modifier.size(360.dp, height).playerTransportGeometryHost(),
                header = { Spacer(Modifier.height(56.dp)) },
                artwork = { Spacer(Modifier.fillMaxSize()) },
                information = {
                    PlayerInformationGlassBlock {
                        PlayerPortraitInformationLayout(
                            artworkPrioritized = true,
                            weightedControls = true,
                            above = {},
                            controls = { TestControls() },
                            below = {
                                PlayerActionToolbar(
                                    actions = listOf(PlayerActionSlot("menu") { Box(Modifier.size(24.dp)) }),
                                    layout = rememberPlayerActionToolbarLayout(standalonePortrait = true),
                                    landscape = false,
                                )
                            },
                        )
                    }
                },
            )
        }
    }

    @Composable
    private fun TestControls() {
        PlayerPortraitTransportStack(
            modifier = Modifier.padding(vertical = 4.dp),
            timelineInset = 12.dp,
            swapped = false,
            information = {
                PlayerInformationGlassRegion("info") { Spacer(Modifier.fillMaxWidth().height(96.dp)) }
            },
            timeline = {
                PlayerInformationGlassRegion("timeline") { Spacer(Modifier.fillMaxWidth().height(45.dp)) }
            },
            transport = {
                PlayerTransportCenter {
                    Row(
                        Modifier.fillMaxWidth().testTag("transport"),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        sizes.forEachIndexed { index, side ->
                            Box(Modifier.size(side).testTag("button.$index").clickable {})
                        }
                    }
                }
            },
        )
    }
}
