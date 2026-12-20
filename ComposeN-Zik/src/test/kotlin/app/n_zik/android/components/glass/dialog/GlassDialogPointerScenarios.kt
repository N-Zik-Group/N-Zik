package app.n_zik.android.components.glass.dialog

import java.util.concurrent.TimeUnit
import android.os.Looper
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.flow.collect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.components.glass.feedback.GlassHighlightNode
import app.n_zik.android.components.glass.feedback.GlassRippleProvider
import app.n_zik.android.components.glass.menu.CustomModalBottomSheet
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.ColorPalette
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography

internal class GlassDialogPointerScenarios(
    private val composeRule: ComposeContentTestRule,
) {

    fun showContent(content: @Composable () -> Unit) {
        composeRule.setContent {
            val shape = RoundedCornerShape(12.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                colorPalette = DefaultDarkColorPalette, typography = Typography.fallback,
                thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
            )) { content() }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    fun assertNativeWindowTracksPointer(sheet: Boolean) {
        val settings = GlassSettings(enabled = true, dialogs = false, menus = false)
        lateinit var node: GlassHighlightNode
        var activityIndication: IndicationNodeFactory? = null
        val source = MutableInteractionSource()
        val interactions = mutableListOf<String>()
        var bounds = Rect.Zero
        var sheetState: SheetState? = null
        composeRule.mainClock.autoAdvance = false
        showContent {
            LaunchedEffect(source) {
                source.interactions.collect { interaction ->
                    interactions += when (interaction) {
                        is PressInteraction.Press -> "press(${interaction.pressPosition})"
                        is PressInteraction.Release -> "release"
                        is PressInteraction.Cancel -> "cancel"
                        else -> interaction.toString()
                    }
                }
            }
            val nativeSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            sheetState = nativeSheetState
            val shape = RoundedCornerShape(12.dp)
            CompositionLocalProvider(
                LocalGlassPreviewSettings provides settings,
                LocalAppearance provides Appearance(
                    colorPalette = ColorPalette.fallback, typography = Typography.fallback,
                    thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
                ),
            ) {
                GlassRippleProvider(settings) {
                    activityIndication = LocalIndication.current as IndicationNodeFactory
                    val content: @androidx.compose.runtime.Composable () -> Unit = {
                        val supplied = LocalIndication.current as IndicationNodeFactory
                        assertNotSame("The native window must own a separate tracker", activityIndication, supplied)
                        val indication = remember(supplied) {
                            object : IndicationNodeFactory {
                                override fun equals(other: Any?) = other === this
                                override fun hashCode() = System.identityHashCode(this)
                                override fun create(interactionSource: InteractionSource): DelegatableNode =
                                    supplied.create(interactionSource).also { node = it as GlassHighlightNode }
                            }
                        }
                        Box(Modifier.size(160.dp, 64.dp).testTag("native.row")
                            .onGloballyPositioned { bounds = it.boundsInWindow() }
                            .combinedClickable(
                                interactionSource = source, indication = indication, onClick = {},
                            ))
                    }
                    if (sheet) CustomModalBottomSheet(true, {}, sheetState = nativeSheetState, dragHandle = null) { content() }
                    else GlassDialogWindow(false, {}, DialogProperties()) { content() }
                }
            }
        }
        // The sheet launches show() only after its first layout supplies draggable anchors.
        repeat(3) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
        composeRule.mainClock.advanceTimeBy(600)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        if (sheet) composeRule.runOnIdle {
            assertEquals("The native sheet must finish entering before pointer injection", SheetValue.Expanded,
                requireNotNull(sheetState).currentValue)
        }
        val row = composeRule.onNodeWithTag("native.row").assertIsDisplayed()
        row.performTouchInput { down(Offset(20f, 20f)) }
        shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
        // Sheet clickables defer PressInteraction inside their scroll container using Compose time.
        composeRule.mainClock.advanceTimeBy(150)
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertTrue("Native row must receive a press: bounds=$bounds interactions=$interactions",
                interactions.any { it.startsWith("press(") })
            assertFalse("Native row press cancelled before movement: $interactions", interactions.contains("cancel"))
        }
        row.performTouchInput { moveTo(Offset(22f, 20f)) }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals("bounds=$bounds interactions=$interactions pressProgress=${node.highlight?.pressProgress} " +
                "sheet=${sheetState?.currentValue}/${sheetState?.targetValue}",
                Offset(2f, 0f), node.highlight?.offset)
        }
        row.performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(1600)
    }
}
