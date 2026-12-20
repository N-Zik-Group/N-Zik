package app.n_zik.android.components.glass.dialog

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.components.dialog.common.frame.DialogFrame
import app.n_zik.android.components.dialog.common.presence.AboveMenuDialogPresence
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.components.glass.menu.nativeGlassSheetScrimColor
import app.n_zik.android.components.glass.overlay.GlassMenuHostState
import app.n_zik.android.components.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassRenderer
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.components.ui.app.AppAppearanceMenu

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class GlassDialogHostTest {
    private val glassDialogPointerScenarios by lazy { GlassDialogPointerScenarios(composeRule) }

    @get:Rule val composeRule = createComposeRule()

    @Test fun `native sheet scrim respects menu dimming and explicit native overrides`() {
        val glass = GlassSettings(enabled = true, menuDimming = .23f)
        val native = Color.Black.copy(alpha = .6f)
        assertEquals(Color.Black.copy(alpha = .23f), nativeGlassSheetScrimColor(glass, Color.Unspecified, native))
        assertEquals(Color.Transparent, nativeGlassSheetScrimColor(glass, Color.Transparent, native))
        assertEquals(native, nativeGlassSheetScrimColor(glass.copy(enabled = false), Color.Unspecified, native))
        assertEquals(native, nativeGlassSheetScrimColor(glass.copy(menus = false), Color.Unspecified, native))
        assertEquals(native, nativeGlassSheetScrimColor(glass.copy(areaModes = mapOf(GlassArea.Menus to GlassAreaMode.ContourOnly)), Color.Unspecified, native))
    }

    @Test fun `native dialog tracks its own pointer even with dialog material disabled`() {
        glassDialogPointerScenarios.assertNativeWindowTracksPointer(sheet = false)
    }

    @Test fun `native sheet tracks its own pointer even with menu material disabled`() {
        glassDialogPointerScenarios.assertNativeWindowTracksPointer(sheet = true)
    }

    @Test fun `secure policy uses native window and leaves activity flags unchanged`() {
        val host = GlassMenuHostState()
        var policy by mutableStateOf(androidx.compose.ui.window.SecureFlagPolicy.SecureOn)
        var window: android.view.Window? = null
        var activityWindow: android.view.Window? = null
        glassDialogPointerScenarios.showContent {
            val activity = androidx.compose.ui.platform.LocalContext.current as android.app.Activity
            activityWindow = activity.window
            CompositionLocalProvider(LocalGlassMenuHost provides host) {
                GlassDialogWindow(true, {}, DialogProperties(securePolicy = policy)) {
                    val view = androidx.compose.ui.platform.LocalView.current
                    window = (view.parent as androidx.compose.ui.window.DialogWindowProvider).window
                    BasicText("Native secure content")
                }
                GlassDialogOverlayHost(host)
            }
        }
        composeRule.waitForIdle()
        val secure = android.view.WindowManager.LayoutParams.FLAG_SECURE
        composeRule.runOnIdle {
            assertFalse(host.dialogs.hasDialogs)
            assertTrue(requireNotNull(window).attributes.flags and secure != 0)
            assertEquals(0, requireNotNull(activityWindow).attributes.flags and secure)
            policy = androidx.compose.ui.window.SecureFlagPolicy.SecureOff
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertFalse(host.dialogs.hasDialogs)
            assertEquals(0, requireNotNull(window).attributes.flags and secure)
            assertEquals(0, requireNotNull(activityWindow).attributes.flags and secure)
        }
    }

    @Test fun `unsupported rendering or missing backdrop keeps platform dialog`() {
        val enabled = GlassSettings(enabled = true, menus = true)
        assertTrue(canHostGlassDialog(enabled, GlassRenderer.Refraction, true))
        assertTrue(canHostGlassDialog(enabled, GlassRenderer.Blur, true))
        assertFalse(canHostGlassDialog(enabled, GlassRenderer.Tint, true))
        assertFalse(canHostGlassDialog(enabled, GlassRenderer.Refraction, false))
        assertFalse(canHostGlassDialog(enabled.copy(enabled = false), GlassRenderer.Refraction, true))
        assertFalse(canHostGlassDialog(enabled.copy(dialogs = false), GlassRenderer.Refraction, true))
        assertTrue(canHostGlassDialog(enabled.copy(menus = false), GlassRenderer.Refraction, true))
        assertTrue(canHostGlassMenuSheet(enabled.copy(dialogs = false), GlassRenderer.Refraction, true))
        assertFalse(canHostGlassMenuSheet(enabled.copy(menus = false), GlassRenderer.Refraction, true))
        assertFalse(canHostGlassMenuSheet(enabled.copy(enabled = false), GlassRenderer.Refraction, true))
        assertFalse(canHostGlassMenuSheet(enabled, GlassRenderer.Tint, true))
        assertFalse(canHostGlassMenuSheet(enabled, GlassRenderer.Refraction, false))
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun `screen owned glass dialog opens above native menu and returns to it`() {
        val host = GlassMenuHostState()
        val menuState = MenuState()
        val settings = GlassSettings(enabled = true, menus = false, dialogs = true)
        var showDialog by mutableStateOf(false)
        var sharesActivityWindow: Boolean? = null
        menuState.display {
            ListMenu.Menu(title = "Overflow") {
                ListMenu.Entry("Export cached tracks", icon = {}, onClick = { showDialog = true })
            }
        }
        glassDialogPointerScenarios.showContent {
            val root = LocalView.current.rootView
            val backdrop = rememberCanvasBackdrop { drawRect(Color.Black) }
            SideEffect { host.backdrop = backdrop }
            CompositionLocalProvider(
                LocalGlassMenuHost provides host,
                LocalGlassPreviewSettings provides settings,
            ) {
                AppAppearanceMenu(menuState, rememberModalBottomSheetState(skipPartiallyExpanded = false))
                AboveMenuDialogPresence(menuState, visible = showDialog) {
                    DialogFrame(title = "Export", onDismiss = { showDialog = false }) {
                        val sameWindow = LocalView.current.rootView === root
                        SideEffect { sharesActivityWindow = sameWindow }
                        TextButton(onClick = { showDialog = false }) { BasicText("Cancel export") }
                    }
                }
                GlassDialogOverlayHost(host)
            }
        }
        composeRule.onNodeWithText("Export cached tracks").performClick()
        composeRule.onNodeWithText("Cancel export").assertExists()
        composeRule.runOnIdle {
            assertEquals(false, sharesActivityWindow)
            assertFalse(host.dialogs.hasDialogs)
            assertEquals(2, host.nativeOverlays.size)
        }
        composeRule.onNodeWithText("Cancel export").performClick()
        composeRule.onNodeWithText("Cancel export").assertDoesNotExist()
        composeRule.onNodeWithText("Export cached tracks").assertExists()
        composeRule.runOnIdle {
            assertTrue(menuState.isDisplayed)
            assertEquals(1, host.nativeOverlays.size)
            menuState.hide()
        }
        composeRule.onNodeWithText("Export cached tracks").assertDoesNotExist()
        composeRule.runOnIdle { showDialog = true }
        composeRule.onNodeWithText("Cancel export").assertExists()
        composeRule.runOnIdle {
            assertEquals(true, sharesActivityWindow)
            assertTrue(host.dialogs.hasDialogs)
        }
    }

    @Test fun `shared dialog accepts text while covered page is inaccessible and outside dismisses once`() {
        val host = GlassMenuHostState()
        var visible by mutableStateOf(true)
        var text by mutableStateOf("")
        var dismissals = 0
        glassDialogPointerScenarios.showContent {
            CompositionLocalProvider(LocalGlassMenuHost provides host) {
                Box {
                    GlassModalContent(host) {
                        BasicText("Covered page")
                        if (visible) GlassDialogWindow(true, { dismissals++; visible = false }, DialogProperties()) {
                            BasicTextField(text, { text = it }, Modifier.size(180.dp, 60.dp).testTag("input"))
                        }
                    }
                    GlassDialogOverlayHost(host)
                }
            }
        }
        composeRule.onNodeWithText("Covered page").assertDoesNotExist()
        composeRule.onNodeWithTag("input").performTextInput("Glass input")
        composeRule.onNodeWithTag("input").assertTextEquals("Glass input")
        composeRule.onNodeWithTag("glassDialogOverlay").performTouchInput { click(topLeft) }
        composeRule.onNodeWithTag("input").assertDoesNotExist()
        composeRule.onNodeWithText("Covered page").assertExists()
        assertEquals(1, dismissals)
        assertFalse(host.dialogs.hasDialogs)
    }

    @Test fun `outside policy and owner disposal preserve dialog lifetime`() {
        val host = GlassMenuHostState()
        var mounted by mutableStateOf(true)
        var dismissals = 0
        glassDialogPointerScenarios.showContent {
            CompositionLocalProvider(LocalGlassMenuHost provides host) {
                Box {
                    if (mounted) GlassDialogWindow(true, { dismissals++ },
                        DialogProperties(dismissOnClickOutside = false)) {
                        BasicText("Modal", Modifier.testTag("modal"))
                    }
                    GlassDialogOverlayHost(host)
                }
            }
        }
        composeRule.onNodeWithTag("glassDialogOverlay").performTouchInput { click(topLeft) }
        composeRule.onNodeWithTag("modal").assertExists()
        assertEquals(0, dismissals)
        composeRule.runOnIdle { mounted = false }
        composeRule.onNodeWithTag("glassDialogOverlay").assertDoesNotExist()
        assertFalse(host.dialogs.hasDialogs)
    }

    @Test fun `missing shared host composes fallback content`() {
        glassDialogPointerScenarios.showContent {
            GlassDialogWindow(true, {}, DialogProperties()) { BasicText("Fallback") }
        }
        composeRule.onNodeWithText("Fallback").assertExists()
        composeRule.onNodeWithTag("glassDialogOverlay").assertDoesNotExist()
    }

    @Test fun `live dialog locals update without replacing reordering or resetting retained content`() {
        val local = staticCompositionLocalOf { "initial" }
        val value = mutableStateOf("initial")
        val host = GlassMenuHostState()
        var mounts = 0
        glassDialogPointerScenarios.showContent {
            CompositionLocalProvider(LocalGlassMenuHost provides host, local provides value.value) {
                Box {
                    GlassDialogWindow(true, {}, DialogProperties()) {
                        val retained = remember { ++mounts }
                        BasicText("${local.current}:$retained", Modifier.testTag("live-local"))
                    }
                    GlassDialogWindow(true, {}, DialogProperties()) { BasicText("top") }
                    GlassDialogOverlayHost(host)
                }
            }
        }
        val entries = host.dialogs.entries.toList()
        composeRule.runOnIdle { value.value = "updated" }
        composeRule.runOnIdle {
            assertEquals(entries, host.dialogs.entries.toList())
            assertEquals(1, mounts)
            host.dialogs.remove(entries.last().id)
        }
        composeRule.onNodeWithTag("live-local").assertTextEquals("updated:1")
        assertEquals(1, mounts)
    }

    @Test fun `closing nested dialog reveals retained parent content`() {
        val host = GlassMenuHostState()
        var childVisible by mutableStateOf(true)
        glassDialogPointerScenarios.showContent {
            CompositionLocalProvider(LocalGlassMenuHost provides host) {
                Box {
                    GlassDialogWindow(true, {}, DialogProperties()) {
                        BasicText("Parent", Modifier.testTag("parent"))
                        if (childVisible) GlassDialogWindow(true, { childVisible = false }, DialogProperties()) {
                            BasicText("Child", Modifier.testTag("child"))
                        }
                    }
                    GlassDialogOverlayHost(host)
                }
            }
        }
        composeRule.onNodeWithTag("child").assertExists()
        composeRule.onNodeWithTag("parent").assertDoesNotExist()
        assertEquals(2, host.dialogs.entries.size)
        composeRule.runOnIdle { childVisible = false }
        composeRule.onNodeWithTag("child").assertDoesNotExist()
        composeRule.onNodeWithTag("parent").assertExists()
        assertEquals(1, host.dialogs.entries.size)
    }

    @Test fun `dismissal never invents focus or focuses a search field on a new page`() {
        val host = GlassMenuHostState()
        var visible by mutableStateOf(false)
        var session by mutableStateOf("home")
        glassDialogPointerScenarios.showContent {
            CompositionLocalProvider(LocalGlassMenuHost provides host) {
                Box {
                    GlassModalContent(host, focusSessionKey = session) {
                        key(session) { BasicTextField("", {}, Modifier.testTag("search.$session")) }
                        if (visible) GlassDialogWindow(true, {}, DialogProperties()) { BasicText("Modal") }
                    }
                    GlassDialogOverlayHost(host)
                }
            }
        }
        composeRule.onNodeWithTag("search.home").assertIsNotFocused()
        composeRule.runOnIdle { visible = true }
        composeRule.waitForIdle()
        composeRule.runOnIdle { visible = false }
        composeRule.onNodeWithTag("search.home").assertIsNotFocused()
        composeRule.onNodeWithTag("search.home").performClick().assertIsFocused()
        composeRule.runOnIdle { visible = true }
        composeRule.waitForIdle()
        composeRule.runOnIdle { session = "settings"; visible = false }
        composeRule.onNodeWithTag("search.settings").assertIsNotFocused()
    }

    @Test fun `nested and final dismissal restore the previously focused input`() {
        val host = GlassMenuHostState()
        var parentVisible by mutableStateOf(false)
        var childVisible by mutableStateOf(false)
        glassDialogPointerScenarios.showContent {
            CompositionLocalProvider(LocalGlassMenuHost provides host) {
                Box {
                    GlassModalContent(host) {
                        BasicTextField("Page", {}, Modifier.testTag("pageInput"))
                        if (parentVisible) GlassDialogWindow(true, { parentVisible = false }, DialogProperties()) {
                            BasicTextField("Parent", {}, Modifier.testTag("parentInput"))
                            if (childVisible) GlassDialogWindow(true, { childVisible = false }, DialogProperties()) {
                                BasicTextField("Child", {}, Modifier.testTag("childInput"))
                            }
                        }
                    }
                    GlassDialogOverlayHost(host)
                }
            }
        }
        composeRule.onNodeWithTag("pageInput").performClick().assertIsFocused()
        composeRule.runOnIdle { parentVisible = true }
        composeRule.onNodeWithTag("parentInput").performClick().assertIsFocused()
        composeRule.runOnIdle { childVisible = true }
        composeRule.onNodeWithTag("childInput").performClick().assertIsFocused()
        composeRule.runOnIdle { childVisible = false }
        composeRule.onNodeWithTag("parentInput").assertIsFocused()
        composeRule.runOnIdle { parentVisible = false }
        composeRule.onNodeWithTag("pageInput").assertIsFocused()
    }

    @Test fun `nested return animates retained parent without exposing covered page input`() {
        val host = GlassMenuHostState()
        var childVisible by mutableStateOf(false)
        composeRule.mainClock.autoAdvance = false
        glassDialogPointerScenarios.showContent {
            CompositionLocalProvider(LocalGlassMenuHost provides host) {
                Box {
                    GlassModalContent(host) {
                        BasicTextField("", {}, Modifier.testTag("search"))
                        GlassDialogWindow(true, {}, DialogProperties()) {
                            BasicText("Parent", Modifier.testTag("parent"))
                            if (childVisible) GlassDialogWindow(true, { childVisible = false }, DialogProperties()) {
                                BasicText("Child", Modifier.testTag("child"))
                            }
                        }
                    }
                    GlassDialogOverlayHost(host)
                }
            }
        }
        fun advance(millis: Long) {
            composeRule.runOnIdle { Snapshot.sendApplyNotifications() }
            composeRule.mainClock.advanceTimeBy(millis)
            composeRule.waitForIdle()
        }
        advance(300)
        val parent = host.dialogs.entries.single()
        composeRule.runOnIdle { childVisible = true }
        advance(300)
        assertEquals(0f, parent.exposure.value, 0f)
        composeRule.onNodeWithTag("parent").assertDoesNotExist()
        composeRule.onNodeWithTag("child").assertExists()
        assertEquals(2, host.dialogs.entries.size)
        composeRule.runOnIdle { childVisible = false }
        advance(96)
        assertTrue(parent.exposure.value > 0f && parent.exposure.value < 1f)
        composeRule.onNodeWithTag("parent").assertExists()
        composeRule.onNodeWithTag("child").assertDoesNotExist()
        composeRule.onNodeWithTag("search").assertDoesNotExist()
        assertEquals(1, host.dialogs.entries.size)
        advance(300)
        assertEquals(1f, parent.exposure.value, 0f)
    }
}
