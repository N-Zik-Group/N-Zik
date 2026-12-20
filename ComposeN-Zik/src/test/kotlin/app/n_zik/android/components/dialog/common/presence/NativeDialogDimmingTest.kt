package app.n_zik.android.components.dialog.common.presence

import android.app.Application
import android.view.Window
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.components.dialog.common.frame.DialogFrame
import app.n_zik.android.components.glass.dialog.GlassDialogWindow
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.ColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class NativeDialogDimmingTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `fallback dimming obeys Glass area sliders without changing native disabled modes`() {
        val glass = GlassSettings(enabled = true, dialogDimming = .27f, menuDimming = .81f)
        assertEquals(.27f, nativeGlassDialogDimAmount(glass, GlassArea.Dialogs, .6f), 0f)
        assertEquals(.81f, nativeGlassDialogDimAmount(glass, GlassArea.Menus, .6f), 0f)
        assertEquals(.6f, nativeGlassDialogDimAmount(glass.copy(enabled = false), GlassArea.Dialogs, .6f), 0f)
        assertEquals(.6f, nativeGlassDialogDimAmount(glass.copy(areaModes = mapOf(GlassArea.Dialogs to GlassAreaMode.ContourOnly)), GlassArea.Dialogs, .6f), 0f)
    }

    @Test fun `native dialog window updates its dim slider live down to zero`() {
        val settings = mutableStateOf(GlassSettings(enabled = true, dialogDimming = .27f))
        var observedWindow: Window? = null
        compose.setContent {
            CompositionLocalProvider(
                LocalGlassPreviewSettings provides settings.value,
                LocalAppearance provides Appearance(
                    colorPalette = ColorPalette.fallback, typography = Typography.fallback,
                    thumbnailShape = RoundedCornerShape(16.dp), uiRoundnessShape = RoundedCornerShape(16.dp),
                    artistThumbnailShape = RoundedCornerShape(16.dp),
                ),
            ) {
                GlassDialogWindow(false, {}, DialogProperties()) {
                    val window = (LocalView.current.parent as DialogWindowProvider).window
                    SideEffect { observedWindow = window }
                    BasicText("Native fallback")
                }
            }
        }
        compose.waitForIdle()
        val window = requireNotNull(observedWindow)
        compose.runOnIdle {
            assertEquals(.27f, window.attributes.dimAmount, .001f)
            settings.value = settings.value.copy(dialogDimming = .73f)
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(.73f, window.attributes.dimAmount, .001f)
            settings.value = settings.value.copy(dialogDimming = 0f)
        }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(0f, window.attributes.dimAmount, .001f) }
    }

    @Test fun `native window dim follows retained dialog motion on entry and exit`() {
        compose.mainClock.autoAdvance = false
        val visible = mutableStateOf(true)
        var disposed = false
        var observedWindow: Window? = null
        var observedPresentation: DialogPresentation? = null
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides Appearance(
                colorPalette = ColorPalette.fallback, typography = Typography.fallback,
                thumbnailShape = RoundedCornerShape(16.dp), uiRoundnessShape = RoundedCornerShape(16.dp),
                artistThumbnailShape = RoundedCornerShape(16.dp),
            )) {
                DialogPresence(visible.value) {
                    val presentation = requireNotNull(LocalDialogPresentation.current)
                    SideEffect { observedPresentation = presentation }
                    DisposableEffect(Unit) { onDispose { disposed = true } }
                    DialogFrame(onDismiss = {}) {
                        val window = (LocalView.current.parent as DialogWindowProvider).window
                        SideEffect { observedWindow = window }
                        BasicText("Native modal")
                    }
                }
            }
        }
        fun advance(time: Long) {
            compose.runOnIdle { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeBy(time)
            compose.waitForIdle()
        }
        advance(80)
        val window = requireNotNull(observedWindow)
        val enteringDim = window.attributes.dimAmount
        assertTrue("entry must retain a partially dimmed platform window", enteringDim > 0f)
        advance(300)
        val originalNativeDim = window.attributes.dimAmount
        assertTrue("entry reaches the platform's original dim amount", originalNativeDim > enteringDim)
        compose.runOnIdle { visible.value = false }
        advance(80)
        assertFalse("exit retains the native window until its fade completes", disposed)
        val exitDim = window.attributes.dimAmount
        assertTrue("exit must progressively remove the native dim", exitDim > 0f && exitDim < originalNativeDim)
        assertEquals(originalNativeDim * dialogFadeAlpha(requireNotNull(observedPresentation).motion.value), exitDim, .001f)
        advance(300)
        assertTrue(disposed)
        assertEquals("the dismissed window ends without dimming", 0f, window.attributes.dimAmount, .001f)
    }
}
