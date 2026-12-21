package app.n_zik.android.design.theme

import java.time.Duration

import android.os.Looper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import org.junit.Assert.assertEquals
import org.robolectric.Shadows

import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.player.components.artwork.PaletteFade
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance

@OptIn(ExperimentalMaterial3Api::class)
internal class AppearancePaletteTransitionScenarios(
    private val composeRule: ComposeContentTestRule,
    private val red: Appearance,
    private val blue: Appearance,
    private val green: Appearance,
    private val appearanceAnimationAssertions: AppearanceAnimationAssertions,
) {

    fun `player palette waits for artwork motion and fades to the latest target`() {
        val target = mutableStateOf(red)
        val artworkInMotion = mutableStateOf(false)
        val displayed = mutableListOf<Appearance>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides target.value) {
                PaletteFade(durationMillis = 320, artworkInMotion = artworkInMotion) {
                    ReadAppearancePalette { displayed += it }
                }
            }
        }
        composeRule.advanceAppearanceFrames(32)
        composeRule.runOnIdle {
            artworkInMotion.value = true
            target.value = blue
        }
        composeRule.advanceAppearanceFrames(400)
        composeRule.runOnIdle {
            assertEquals(red, displayed.last())
            artworkInMotion.value = false
        }
        composeRule.advanceAppearanceFrames(180)
        composeRule.runOnIdle { appearanceAnimationAssertions.assertIntermediate(displayed.last(), red, blue) }
        composeRule.advanceAppearanceFrames(400)
        composeRule.runOnIdle { assertEquals(blue, displayed.last()) }
    }

    fun `nested scoped fade keeps a stable target during global frames`() {
        val target = mutableStateOf(red)
        val fadeFrom = mutableStateOf<Appearance?>(null)
        val globalColors = mutableListOf<Appearance>()
        val scopedColors = mutableListOf<Appearance>()
        var unrelatedCount = 0
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ProvideAnimatedAppearance(target.value, fadeFrom.value, 320, {}) {
                ReadAppearancePalette { globalColors += it }
                PaletteFade(durationMillis = 320) {
                    UnrelatedAppearanceChild { unrelatedCount++ }
                    ReadAppearancePalette { scopedColors += it }
                }
            }
        }
        composeRule.advanceAppearanceFrames(32)
        composeRule.runOnIdle {
            fadeFrom.value = red
            target.value = blue
        }
        composeRule.advanceAppearanceFrames(48)
        var stableCount = 0
        composeRule.runOnIdle { stableCount = unrelatedCount }
        repeat(3) {
            composeRule.advanceAppearanceFrames(32)
            composeRule.runOnIdle {
                appearanceAnimationAssertions.assertIntermediate(globalColors.last(), red, blue)
                appearanceAnimationAssertions.assertPaletteColorsNear(globalColors.last(), scopedColors.last())
                assertEquals(stableCount, unrelatedCount)
            }
        }
        var origin: Appearance? = null
        composeRule.runOnIdle {
            origin = scopedColors.last()
            globalColors.clear()
            scopedColors.clear()
            target.value = green
        }
        composeRule.advanceAppearanceFrames(16)
        composeRule.runOnIdle {
            appearanceAnimationAssertions.assertRetargetContinuity(requireNotNull(origin), globalColors.first(), blue)
            appearanceAnimationAssertions.assertRetargetContinuity(requireNotNull(origin), scopedColors.first(), blue)
            appearanceAnimationAssertions.assertPaletteColorsNear(globalColors.first(), scopedColors.first())
            stableCount = unrelatedCount
        }
        repeat(9) {
            composeRule.advanceAppearanceFrames(32)
            composeRule.runOnIdle {
                appearanceAnimationAssertions.assertPaletteColorsNear(globalColors.last(), scopedColors.last())
                assertEquals(stableCount, unrelatedCount)
            }
        }
        composeRule.advanceAppearanceFrames(48)
        composeRule.runOnIdle {
            assertEquals(green, globalColors.last())
            assertEquals(green, scopedColors.last())
            assertEquals(stableCount, unrelatedCount)
        }
    }

    fun `immediate application replaces the displayed palette and next fade starts there`() {
        val target = mutableStateOf(red)
        val fadeFrom = mutableStateOf<Appearance?>(null)
        val colors = mutableListOf<Appearance>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ProvideAnimatedAppearance(target.value, fadeFrom.value, 320, {}) {
                ReadAppearancePalette { colors += it }
            }
        }
        composeRule.advanceAppearanceFrames(32)
        composeRule.runOnIdle {
            fadeFrom.value = red
            target.value = blue
        }
        composeRule.advanceAppearanceFrames(112)
        composeRule.runOnIdle { appearanceAnimationAssertions.assertIntermediate(colors.last(), red, blue) }
        composeRule.runOnIdle {
            fadeFrom.value = null
            target.value = green
        }
        composeRule.advanceAppearanceFrames(16)
        composeRule.runOnIdle {
            assertEquals(green, colors.last())
            fadeFrom.value = green
            target.value = red
        }
        composeRule.advanceAppearanceFrames(16)
        composeRule.runOnIdle { assertEquals(green, colors.last()) }
        composeRule.advanceAppearanceFrames(400)
        composeRule.runOnIdle { assertEquals(red, colors.last()) }
    }

    fun `rapid retarget keeps the currently displayed origin and compatibility callback`() {
        val target = mutableStateOf(red)
        val fadeFrom = mutableStateOf<Appearance?>(null)
        val colors = mutableListOf<Appearance>()
        var completed = 0
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            AnimatedAppearance(target.value, fadeFrom.value, 320, { completed++ }) {
                SideEffect { colors += it }
            }
        }
        composeRule.advanceAppearanceFrames(32)
        composeRule.runOnIdle {
            fadeFrom.value = red
            target.value = blue
        }
        composeRule.advanceAppearanceFrames(112)
        var origin: Appearance? = null
        composeRule.runOnIdle {
            origin = colors.last()
            appearanceAnimationAssertions.assertIntermediate(requireNotNull(origin), red, blue)
            colors.clear()
            target.value = green
        }
        composeRule.advanceAppearanceFrames(16)
        composeRule.runOnIdle {
            appearanceAnimationAssertions.assertRetargetContinuity(requireNotNull(origin), colors.first(), blue)
        }
        composeRule.advanceAppearanceFrames(400)
        composeRule.runOnIdle {
            assertEquals(green, colors.last())
            assertEquals(1, completed)
        }
    }
}

@Composable
internal fun ReadAppearancePalette(onRead: (Appearance) -> Unit) {
    val appearance = LocalAppearance.current
    val helperPalette = colorPalette()
    val helperTypography = typography()
    SideEffect {
        assertEquals(appearance.colorPalette, helperPalette)
        assertEquals(appearance.typography, helperTypography)
        onRead(appearance)
    }
}

@Composable
internal fun UnrelatedAppearanceChild(onCompose: () -> Unit) {
    SideEffect(onCompose)
}

internal fun ComposeContentTestRule.advanceAppearanceFrames(durationMillis: Long) {
    repeat(((durationMillis + 15) / 16).toInt()) {
        mainClock.advanceTimeByFrame()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        waitForIdle()
    }
}
