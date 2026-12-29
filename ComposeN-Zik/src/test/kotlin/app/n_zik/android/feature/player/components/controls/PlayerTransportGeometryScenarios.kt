package app.n_zik.android.feature.player.components.controls

import java.io.File
import java.util.concurrent.TimeUnit

import android.app.Application
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Looper
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf

import app.n_zik.android.R
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.policy.GlassStore
import app.n_zik.android.design.glass.policy.glassAmountKey
import app.n_zik.android.design.glass.policy.glassBlurKey
import app.n_zik.android.design.glass.policy.glassDepthKey
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.glass.policy.glassFilmKey
import app.n_zik.android.design.glass.policy.glassRimKey
import app.n_zik.android.design.glass.policy.glassTintStrengthKey
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.feature.player.options.PlayerPlayButtonType
import app.n_zik.android.feature.player.screen.components.controls.ControlsEssential
import app.n_zik.android.feature.player.screen.components.controls.ControlsModern
import app.n_zik.android.playback.services.PlayerServiceModern

@AndroidOptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class)
internal class PlayerTransportGeometryScenarios(
    private val compose: ComposeContentTestRule,
    private val player: Player,
    private val binder: PlayerServiceModern.Binder,
    private val preferences: SharedPreferences,
    private val playerTransportMaterialScenarios: PlayerTransportMaterialScenarios,
) {

    fun `actual transport variants pull their pane and glyph together across every style`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val store = GlassStore(context)
        store.reset()
        for (key in listOf(glassFilmKey, glassRimKey, glassTintStrengthKey,
            glassBlurKey, glassDepthKey, glassAmountKey)) store.setFloat(key, 0f)
        preferences.edit().putBoolean(glassEnabledKey, true).commit()
        val modern = mutableStateOf(false)
        val style = mutableStateOf(PlayerPlayButtonType.Default)
        val palette = DefaultDarkColorPalette.copy(text = Color.Cyan, accent = Color.Cyan,
            red = Color.Cyan, background1 = Color.Red, background2 = Color.Red, background4 = Color.Red)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            playerTransportMaterialScenarios.AppearanceProvider(palette) {
                val scene = rememberCanvasBackdrop { drawRect(Color.Red) }
                CompositionLocalProvider(LocalGlassContainerBackdrop provides scene) {
                    Box(Modifier.requiredSize(600.dp, 200.dp).background(Color.Black).testTag("actualTransport"),
                        contentAlignment = Alignment.Center) {
                        Row(Modifier.width(560.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically) {
                            if (modern.value) ControlsModern(binder.player, binder, 1f, false, false,
                                style.value, {}, palette)
                            else ControlsEssential(binder.player, binder, 1f, false, null,
                                style.value, false, false, {}, palette)
                        }
                    }
                }
            }
        }
        val root = compose.onNodeWithTag("actualTransport")
        for (variant in listOf(false, true)) for (type in PlayerPlayButtonType.entries) {
            compose.runOnIdle { modern.value = variant; style.value = type }
            // Apply composition and Android placement before recording this style's pixels.
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(1800)
            compose.waitForIdle()
            val count = if (variant) 3 else 5
            checkPlayDimensions(variant, type)
            for (index in 0 until count) {
                checkDraggedControl(root, index, variant, type)
            }
        }
        store.reset()
    }

    fun `both actual variants retain native bounds and gesture owners across five styles`() {
        val strings = ApplicationProvider.getApplicationContext<Application>().resources
        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        val transportLabels = listOf(
            R.string.player_action_previous,
            R.string.player_notification_pause,
            R.string.player_action_next,
        ).map(strings::getString)
        val modern = mutableStateOf(false)
        val style = mutableStateOf(PlayerPlayButtonType.Default)
        val buffering = mutableStateOf(false)
        var holds = 0
        compose.setContent {
            playerTransportMaterialScenarios.AppearanceProvider {
                Row(Modifier.width(360.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically) {
                    if (modern.value) ControlsModern(binder.player, binder, 1.5f, true, buffering.value,
                        style.value, { holds++ }, DefaultDarkColorPalette)
                    else ControlsEssential(binder.player, binder, 1.5f, true, null,
                        style.value, buffering.value, false, { holds++ }, DefaultDarkColorPalette)
                }
            }
        }
        for (variant in listOf(false, true)) {
            compose.runOnIdle { modern.value = variant }
            for (type in PlayerPlayButtonType.entries) {
                compose.runOnIdle { style.value = type; preferences.edit().putBoolean(glassEnabledKey, false).commit() }
                checkNativeAndGlassBounds(variant, type, transportLabels, button)
                checkTransportGestures(variant, type, transportLabels, button, buffering)
            }
        }
        verify(exactly = 10) { binder.gracefulPause() }
        assertEquals(10, holds)
    }

    private fun checkPlayDimensions(
        variant: Boolean,
        type: PlayerPlayButtonType,
    ) {
        val play = compose.onAllNodes(hasClickAction())[if (variant) 1 else 2]
        // Modern keeps its native 44dp disabled glyph target and 115dp ribbed shadow host.
        val playWidth = when {
            variant && type == PlayerPlayButtonType.Disabled -> 44.dp
            variant && type == PlayerPlayButtonType.CircularRibbed -> 115.dp
            else -> type.width.dp
        }
        val playHeight = if (variant && type in listOf(PlayerPlayButtonType.Disabled,
            PlayerPlayButtonType.CircularRibbed)) playWidth else type.height.dp
        play.assertWidthIsEqualTo(playWidth).assertHeightIsEqualTo(playHeight)
    }

    private fun checkDraggedControl(
        root: SemanticsNodeInteraction,
        index: Int,
        variant: Boolean,
        type: PlayerPlayButtonType,
    ) {
        val action = compose.onAllNodes(hasClickAction())[index]
        val bounds = action.fetchSemanticsNode().boundsInRoot
        val rootBounds = root.fetchSemanticsNode().boundsInRoot
        val region = bounds.translate(-rootBounds.topLeft).inflate(20f)
        val before = root.captureToImage().toPixelMap()
        action.performTouchInput { down(center); moveTo(center + Offset(70f, 0f), 200) }
        shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(400)
        val held = root.captureToImage().toPixelMap()
        val label = "$variant $type control $index"
        saveTransportImages(variant, type, index, before, held)
        val glyphBefore = centerOf(before, region, false)
        val glyphHeld = centerOf(held, region, false)
        assertTrue("$label glyph moves with its spring: $glyphBefore -> $glyphHeld",
            glyphHeld > glyphBefore + .5f)
        val hasPane = !(type == PlayerPlayButtonType.Disabled && (variant || index == 2))
        if (hasPane) assertTrue("$label pane moves with the glyph",
            centerOf(held, region, true) > centerOf(before, region, true) + .5f)
        action.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1800)
    }

    private fun checkNativeAndGlassBounds(
        variant: Boolean,
        type: PlayerPlayButtonType,
        transportLabels: List<String>,
        button: SemanticsMatcher,
    ) {
        val native = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
        for ((left, right) in native.zipWithNext()) assertTrue("$variant $type native canvases cannot overlap",
            left.right <= right.left)
        if (!variant) compose.onAllNodes(hasTestTag("player.transport.smallGlyph"), useUnmergedTree = true)
            .fetchSemanticsNodes().forEach { glyph ->
                assertEquals(with(compose.density) { 26.dp.toPx() }, glyph.boundsInRoot.width, .01f)
                assertEquals(with(compose.density) { 26.dp.toPx() }, glyph.boundsInRoot.height, .01f)
            }
        compose.onAllNodes(hasClickAction()).assertCountEquals(if (variant) 3 else 5)
        for (label in transportLabels) {
            compose.onAllNodes(hasClickAction() and button and hasContentDescription(label))
                .assertCountEquals(1)
        }
        compose.runOnIdle { preferences.edit().putBoolean(glassEnabledKey, true).commit() }
        val glass = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
        assertEquals("$variant $type", native, glass)
    }

    private fun checkTransportGestures(
        variant: Boolean,
        type: PlayerPlayButtonType,
        transportLabels: List<String>,
        button: SemanticsMatcher,
        buffering: MutableState<Boolean>,
    ) {
        val playIndex = if (variant) 1 else 2
        compose.onAllNodes(hasClickAction())[playIndex].performTouchInput { click() }
        compose.onAllNodes(hasClickAction())[playIndex].performTouchInput { longClick() }
        if (variant && type in listOf(PlayerPlayButtonType.CircularRibbed, PlayerPlayButtonType.Disabled))
            compose.onNodeWithText("1.5x").assertDoesNotExist()
        else compose.onNodeWithText("1.5x").assertExists()
        compose.runOnIdle { buffering.value = true }
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .assertCountEquals(if (variant && type == PlayerPlayButtonType.Disabled) 0 else 1)
        compose.onAllNodes(hasClickAction()).assertCountEquals(if (variant) 3 else 5)
        compose.onAllNodes(hasClickAction() and button and hasContentDescription(transportLabels[1]))
            .assertCountEquals(1)
        compose.runOnIdle { buffering.value = false }
    }

    private fun centerOf(pixels: PixelMap, region: Rect, pane: Boolean): Float {
        val points = buildList {
            for (y in region.top.toInt().coerceAtLeast(0) until region.bottom.toInt().coerceAtMost(pixels.height)) {
                for (x in region.left.toInt().coerceAtLeast(0) until region.right.toInt().coerceAtMost(pixels.width)) {
                    val color = pixels[x, y]
                    if (if (pane) color.red > .5f && color.green < .4f && color.blue < .4f
                        else color.red < .4f && color.green > .6f && color.blue > .6f) add(x)
                }
            }
        }
        assertTrue("Actual ${if (pane) "pane" else "glyph"} must be visible in $region", points.isNotEmpty())
        return points.average().toFloat()
    }

    private fun saveTransportImages(
        variant: Boolean,
        type: PlayerPlayButtonType,
        index: Int,
        before: PixelMap,
        held: PixelMap,
    ) {
        val directory = File("build/reports/player-transport-pixels").apply { mkdirs() }
        for ((name, image) in listOf("idle" to before, "held" to held)) {
            val bitmap = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
            for (y in 0 until image.height) for (x in 0 until image.width)
                bitmap.setPixel(x, y, image[x, y].toArgb())
            File(directory, "$variant-$type-$index-$name.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

}
