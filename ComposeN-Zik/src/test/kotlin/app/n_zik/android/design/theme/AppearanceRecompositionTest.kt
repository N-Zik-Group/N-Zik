package app.n_zik.android.design.theme

import android.app.Application
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.glass.artwork.GlassArtworkTint
import app.n_zik.android.design.glass.policy.LocalGlassArtworkTint
import app.n_zik.android.app.navigation.nav.navigationTabInk
import app.n_zik.android.feature.player.components.artwork.LocalPlayerArtworkPaint
import app.n_zik.android.feature.player.components.artwork.LocalPlayerArtworkPaintTarget
import app.n_zik.android.feature.player.components.artwork.PaletteFade
import app.n_zik.android.feature.player.components.background.PlayerArtworkPaint
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.design.loading.LocalShimmerPalette
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@OptIn(ExperimentalMaterial3Api::class)
class AppearanceRecompositionTest {

    private val appearancePaletteTransitionScenarios by lazy {
        AppearancePaletteTransitionScenarios(composeRule, red, blue, green, appearanceAnimationAssertions)
    }
    private val appearanceAnimationAssertions by lazy { AppearanceAnimationAssertions(red, blue, green) }

    @get:Rule val composeRule = createComposeRule()

    private val red = appearance(Color.Red)
    private val blue = appearance(Color.Blue)
    private val green = appearance(Color.Green)

    @Test
    fun miniInsetsChangeWithoutRecomposingUnrelatedContent() {
        val bottom = mutableStateOf(0)
        var commits = 0
        val samples = mutableListOf<Int>()
        val scene: @Composable () -> Unit = {
            SideEffect { commits++ }
            BottomSample(samples)
        }
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(bottom = bottom.value),
                content = scene,
            )
        }
        composeRule.runOnIdle { bottom.value = 64 }
        composeRule.runOnIdle { bottom.value = 0 }
        composeRule.runOnIdle {
            assertEquals(1, commits)
            assertEquals(listOf(0, 64, 0), samples)
        }
    }

    @Composable
    private fun BottomSample(samples: MutableList<Int>) {
        val bottom = LocalPlayerAwareWindowInsets.current.getBottom(LocalDensity.current)
        SideEffect { samples += bottom }
    }

    @Test
    fun artworkFramesKeepGeometryStableAndRespectTheNextTheme() {
        val frame = mutableStateOf(red)
        val target = mutableStateOf(blue)
        val samples = mutableListOf<List<Shape>>()
        val scene: @Composable () -> Unit = {
            val shapes = listOf(thumbnailShape(), artistThumbnailShape(), uiRoundnessShape())
            SideEffect { samples += shapes }
        }
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppearance provides frame.value,
                LocalPaletteFadeTarget provides target.value,
                content = scene,
            )
        }
        composeRule.runOnIdle { frame.value = fadeAppearance(red, blue, .5f) }
        composeRule.runOnIdle { frame.value = blue }
        composeRule.runOnIdle {
            assertEquals(listOf(listOf(CircleShape, CircleShape, CircleShape)), samples)
            target.value = green.copy(thumbnailShape = RectangleShape, uiRoundnessShape = RectangleShape)
            frame.value = target.value
        }
        composeRule.runOnIdle {
            assertEquals(listOf(RectangleShape, CircleShape, RectangleShape), samples.last())
        }
    }

    @Test
    fun shimmerPaletteUpdatesReadersWithoutRecomposingTheWholeScene() {
        val palette = mutableStateOf(red.colorPalette)
        val samples = mutableListOf<Color>()
        var sceneCommits = 0
        val scene: @Composable () -> Unit = {
            SideEffect { sceneCommits++ }
            ShimmerSample(samples)
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalShimmerPalette provides palette.value, content = scene)
        }
        composeRule.runOnIdle { palette.value = blue.colorPalette }
        composeRule.runOnIdle {
            assertEquals(listOf(red.colorPalette.text, blue.colorPalette.text), samples)
            assertEquals(1, sceneCommits)
        }
    }

    @Composable
    private fun ShimmerSample(samples: MutableList<Color>) {
        val color = checkNotNull(LocalShimmerPalette.current).text
        SideEffect { samples += color }
    }

    @Test
    fun `global glass tint and page palette are sampled on the same frame`() {
        val target = mutableStateOf(red)
        val fadeFrom = mutableStateOf<Appearance?>(null)
        val samples = mutableListOf<Triple<Color, Color?, Color>>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val next = target.value
            ProvideAnimatedAppearance(next, fadeFrom.value, 320, {},
                targetArtworkTint = GlassArtworkTint(next.colorPalette.text)) {
                val text = colorPalette().text
                val tint = LocalGlassArtworkTint.current?.value?.color
                val selectedInk = navigationTabInk(updateTransition(0, label = "selected tab"), 0)
                SideEffect { samples += Triple(text, tint, selectedInk) }
            }
        }
        composeRule.runOnIdle {
            fadeFrom.value = red
            target.value = blue
        }
        composeRule.advanceAppearanceFrames(160)
        composeRule.runOnIdle {
            assertTrue(samples.any { (text, _, _) -> text != red.colorPalette.text && text != blue.colorPalette.text })
            assertTrue(samples.all { (text, tint, selectedInk) -> text == tint && text == selectedInk })
        }
    }

    @Test
    fun `taking over from a fixed glass tint during an app fade keeps the visible tint`() {
        val target = mutableStateOf(red)
        val fadeFrom = mutableStateOf<Appearance?>(null)
        val carriedTint = GlassArtworkTint(Color.Cyan)
        val targetTint = mutableStateOf<GlassArtworkTint?>(null)
        val samples = mutableListOf<GlassArtworkTint>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ProvideAnimatedAppearance(target.value, fadeFrom.value, 320, {}, targetArtworkTint = targetTint.value) {
                val scoped = LocalGlassArtworkTint.current?.value
                SideEffect { if (scoped != null) samples += scoped }
            }
        }
        composeRule.runOnIdle { fadeFrom.value = red; target.value = blue }
        composeRule.advanceAppearanceFrames(80)
        composeRule.runOnIdle { targetTint.value = carriedTint }
        composeRule.advanceAppearanceFrames(100)
        composeRule.runOnIdle {
            assertTrue(samples.isNotEmpty())
            assertTrue(samples.all { it == carriedTint })
        }
    }

    @Test
    fun `scoped theme palette starts with the presented artwork paint`() {
        val target = mutableStateOf(red)
        val artworkPalette = mutableStateOf(red.colorPalette)
        val moving = mutableStateOf(false)
        val samples = mutableListOf<Pair<Color, Color>>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val incoming = target.value
            CompositionLocalProvider(LocalAppearance provides incoming) {
                PaletteFade(durationMillis = 320, artworkInMotion = moving) {
                    val localPalette = artworkPalette.value
                    val color = localPalette.text
                    val paint = LocalPlayerArtworkPaintTarget.current
                    SideEffect {
                        paint?.value = PlayerArtworkPaint(color, color, null, null, GlassArtworkTint(color),
                            themePalette = localPalette)
                    }
                    val displayed = LocalPlayerArtworkPaint.current?.value?.accent
                    val text = colorPalette().text
                    SideEffect { if (displayed != null) samples += text to displayed }
                }
            }
        }
        composeRule.advanceAppearanceFrames(96)
        composeRule.runOnIdle { moving.value = true; target.value = green }
        composeRule.advanceAppearanceFrames(160)
        composeRule.runOnIdle {
            assertEquals(red.colorPalette.text to red.colorPalette.text, samples.last())
            artworkPalette.value = blue.colorPalette
        }
        composeRule.advanceAppearanceFrames(180)
        composeRule.runOnIdle {
            assertTrue(samples.any { (text, _) -> text != red.colorPalette.text && text != blue.colorPalette.text })
            assertTrue(samples.all { (text, paint) -> text == paint })
            moving.value = false
        }
        composeRule.advanceAppearanceFrames(220)
        composeRule.runOnIdle { assertEquals(blue.colorPalette.text to blue.colorPalette.text, samples.last()) }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `global frames update palette readers without recomposing content or unrelated children`() {
        val target = mutableStateOf(red)
        val fadeFrom = mutableStateOf<Appearance?>(null)
        val colors = mutableListOf<Appearance>()
        var contentCount = 0
        var unrelatedCount = 0
        var completed = 0
        val completionCounts = mutableListOf<Pair<Int, Int>>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ProvideAnimatedAppearance(target.value, fadeFrom.value, 320, {
                completionCounts += contentCount to unrelatedCount
                completed++
                fadeFrom.value = null
            }) {
                SideEffect { contentCount++ }
                UnrelatedAppearanceChild { unrelatedCount++ }
                ReadAppearancePalette { colors += it }
                Box(Modifier.size(16.dp).testTag("root-background").appearanceBackground())
                AppearanceMenuSheet(
                    showSheet = false,
                    onDismissRequest = {},
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
                ) {}
            }
        }
        assertRenderedColor("root-background", red.colorPalette.background0)
        composeRule.runOnIdle {
            assertEquals(red, colors.last())
            fadeFrom.value = red
            target.value = blue
        }
        composeRule.advanceAppearanceFrames(16)
        assertRenderedColor("root-background", red.colorPalette.background0)
        composeRule.advanceAppearanceFrames(32)
        var stableContentCount = 0
        var stableUnrelatedCount = 0
        composeRule.runOnIdle {
            stableContentCount = contentCount
            stableUnrelatedCount = unrelatedCount
        }
        composeRule.advanceAppearanceFrames(96)
        composeRule.runOnIdle {
            appearanceAnimationAssertions.assertIntermediate(colors.last(), red, blue)
            assertEquals(stableContentCount, contentCount)
            assertEquals(stableUnrelatedCount, unrelatedCount)
        }
        assertRenderedColor("root-background", colors.last().colorPalette.background0)
        composeRule.advanceAppearanceFrames(400)
        composeRule.runOnIdle {
            assertEquals(blue, colors.last())
            assertEquals(stableContentCount to stableUnrelatedCount, completionCounts.last())
            assertTrue(contentCount <= stableContentCount + 1)
            assertTrue(unrelatedCount <= stableUnrelatedCount + 1)
            assertEquals(1, completed)
            assertEquals(null, fadeFrom.value)
        }
        assertRenderedColor("root-background", blue.colorPalette.background0)
        composeRule.runOnIdle {
            fadeFrom.value = blue
            target.value = green
        }
        composeRule.advanceAppearanceFrames(48)
        composeRule.runOnIdle {
            stableContentCount = contentCount
            stableUnrelatedCount = unrelatedCount
        }
        composeRule.advanceAppearanceFrames(400)
        composeRule.runOnIdle {
            assertEquals(green, colors.last())
            assertEquals(2, completed)
            assertEquals(null, fadeFrom.value)
            assertEquals(stableContentCount to stableUnrelatedCount, completionCounts.last())
            stableContentCount = contentCount
            stableUnrelatedCount = unrelatedCount
        }
        assertRenderedColor("root-background", green.colorPalette.background0)
        composeRule.advanceAppearanceFrames(96)
        composeRule.runOnIdle {
            assertEquals(stableContentCount, contentCount)
            assertEquals(stableUnrelatedCount, unrelatedCount)
            assertEquals(2, completed)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `visible menu sheet survives a palette change and dismisses its content`() {
        val target = mutableStateOf(red)
        val fadeFrom = mutableStateOf<Appearance?>(null)
        val showMenu = mutableStateOf(true)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ProvideAnimatedAppearance(target.value, fadeFrom.value, 320, { fadeFrom.value = null }) {
                AppearanceMenuSheet(
                    showSheet = showMenu.value,
                    onDismissRequest = { showMenu.value = false },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
                ) {
                    Box(Modifier.fillMaxWidth().height(160.dp).testTag("menu-content"))
                }
            }
        }
        composeRule.advanceAppearanceFrames(600)
        composeRule.onNodeWithTag("menu-content").assertIsDisplayed()
        composeRule.runOnIdle {
            fadeFrom.value = red
            target.value = blue
        }
        composeRule.advanceAppearanceFrames(400)
        composeRule.onNodeWithTag("menu-content").assertIsDisplayed()
        composeRule.runOnIdle { showMenu.value = false }
        composeRule.advanceAppearanceFrames(600)
        composeRule.onNodeWithTag("menu-content").assertDoesNotExist()
    }

    @Test
    fun `scoped fallback fade invalidates readers only`() {
        val target = mutableStateOf(red)
        val colors = mutableListOf<Appearance>()
        var contentCount = 0
        var unrelatedCount = 0
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides target.value) {
                PaletteFade(durationMillis = 320) {
                    SideEffect { contentCount++ }
                    UnrelatedAppearanceChild { unrelatedCount++ }
                    ReadAppearancePalette { colors += it }
                }
            }
        }
        composeRule.advanceAppearanceFrames(32)
        composeRule.runOnIdle { target.value = blue }
        composeRule.advanceAppearanceFrames(48)
        var stableContentCount = 0
        var stableUnrelatedCount = 0
        composeRule.runOnIdle {
            stableContentCount = contentCount
            stableUnrelatedCount = unrelatedCount
        }
        composeRule.advanceAppearanceFrames(96)
        composeRule.runOnIdle {
            appearanceAnimationAssertions.assertIntermediate(colors.last(), red, blue)
            assertEquals(stableContentCount, contentCount)
            assertEquals(stableUnrelatedCount, unrelatedCount)
        }
        composeRule.advanceAppearanceFrames(400)
        composeRule.runOnIdle {
            assertEquals(blue, colors.last())
            assertEquals(stableContentCount, contentCount)
            assertEquals(stableUnrelatedCount, unrelatedCount)
        }
    }

    @Test
    fun `player palette waits for artwork motion and fades to the latest target`() =
        appearancePaletteTransitionScenarios.`player palette waits for artwork motion and fades to the latest target`()

    @Test
    fun `nested scoped fade keeps a stable target during global frames`() =
        appearancePaletteTransitionScenarios.`nested scoped fade keeps a stable target during global frames`()

    @Test
    fun `immediate application replaces the displayed palette and next fade starts there`() =
        appearancePaletteTransitionScenarios.`immediate application replaces the displayed palette and next fade starts there`()

    @Test
    fun `rapid retarget keeps the currently displayed origin and compatibility callback`() =
        appearancePaletteTransitionScenarios.`rapid retarget keeps the currently displayed origin and compatibility callback`()

    @Test fun hiddenPlayerSettlesAnInterruptedFadeAndReopensAtTheLatestColor() {
        val target = mutableStateOf(red)
        val visible = mutableStateOf(true)
        val displayed = mutableListOf<Appearance>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides target.value) {
                PaletteFade(durationMillis = 320, visible = visible.value) {
                    ReadAppearancePalette { displayed += it }
                }
            }
        }
        composeRule.advanceAppearanceFrames(48)
        composeRule.runOnIdle { target.value = blue }
        composeRule.advanceAppearanceFrames(144)
        composeRule.runOnIdle {
            appearanceAnimationAssertions.assertIntermediate(displayed.last(), red, blue)
            visible.value = false
        }
        composeRule.advanceAppearanceFrames(80)
        composeRule.runOnIdle {
            assertEquals(blue, displayed.last())
            target.value = green
        }
        composeRule.advanceAppearanceFrames(80)
        composeRule.runOnIdle {
            assertEquals(green, displayed.last())
            visible.value = true
        }
        composeRule.advanceAppearanceFrames(128)
        composeRule.runOnIdle { assertEquals(green, displayed.last()) }
    }

    @Test fun paletteChangesInvalidateTargetReadersOnly() {
        val target = mutableStateOf(red)
        var unrelated = 0
        var latest: Appearance? = null
        // Keep both callbacks stable so only the composition local can invalidate a child.
        val countUnrelated: () -> Unit = { unrelated++ }
        val recordPalette: (Appearance?) -> Unit = { latest = it }
        composeRule.setContent {
            CompositionLocalProvider(LocalPaletteFadeTarget provides target.value) {
                UnrelatedAppearanceChild(countUnrelated)
                ReadPaletteTarget(recordPalette)
            }
        }
        val count = composeRule.runOnIdle { unrelated.also { target.value = green } }
        composeRule.runOnIdle {
            assertEquals(green, latest)
            assertEquals(count, unrelated)
        }
    }

    private fun assertRenderedColor(tag: String, expected: Color) {
        val pixels = composeRule.onNodeWithTag(tag).captureToImage().toPixelMap()
        val actual = pixels[pixels.width / 2, pixels.height / 2]
        assertEquals(expected.red, actual.red, 1f / 255f)
        assertEquals(expected.green, actual.green, 1f / 255f)
        assertEquals(expected.blue, actual.blue, 1f / 255f)
        assertEquals(expected.alpha, actual.alpha, 1f / 255f)
    }

    private fun appearance(color: Color) = Appearance(
        colorPalette = ColorPalette.fallback.copy(background0 = color, text = color),
        typography = Typography.fallback.withColor(color),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )
}

@androidx.compose.runtime.Composable
private fun ReadPaletteTarget(record: (Appearance?) -> Unit) {
    val palette = LocalPaletteFadeTarget.current
    SideEffect { record(palette) }
}
