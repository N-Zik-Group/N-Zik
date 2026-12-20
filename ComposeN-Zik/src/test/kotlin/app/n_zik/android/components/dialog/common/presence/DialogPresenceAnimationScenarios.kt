package app.n_zik.android.components.dialog.common.presence

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import app.n_zik.android.components.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.components.dialog.common.frame.DialogFrame
import app.n_zik.android.components.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.ColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography

internal class DialogPresenceAnimationScenarios(
    private val compose: ComposeContentTestRule,
) {

    fun content(block: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides Appearance(
                colorPalette = ColorPalette.fallback, typography = Typography.fallback,
                thumbnailShape = RoundedCornerShape(16.dp), uiRoundnessShape = RoundedCornerShape(16.dp),
                artistThumbnailShape = RoundedCornerShape(16.dp)
            )) { block() }
        }
        advance(32)
    }

    fun advance(millis: Long = 400) {
        // The paused clock needs externally written snapshots delivered before frame time moves.
        compose.runOnIdle { Snapshot.sendApplyNotifications() }
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
    }

    fun `whole surface animates and closing retains it until the fade ends`() {
        val visible = mutableStateOf(true)
        var presentation: DialogPresentation? = null
        var disposed = false
        content {
            DialogPresence(visible = visible.value) {
                presentation = LocalDialogPresentation.current
                DisposableEffect(Unit) { onDispose { disposed = true } }
                DialogFrame(onDismiss = {}, title = "Title", footer = { BasicText("Footer") }) {
                    Box(Modifier.height(120.dp))
                }
            }
        }
        assertTrue(dialogFadeAlpha(requireNotNull(presentation).motion.value) < 1f)
        advance()
        val fullBounds = compose.onNodeWithTag("dialogFrameBody").getBoundsInRoot()
        val fullHeight = fullBounds.bottom - fullBounds.top
        assertTrue(fullHeight > 120.dp)
        compose.runOnIdle { visible.value = false }
        advance(160)
        assertFalse(disposed)
        assertFalse(requireNotNull(presentation).interactive)
        val closingAlpha = dialogFadeAlpha(requireNotNull(presentation).motion.value)
        assertTrue(closingAlpha > 0f && closingAlpha < 1f)
        advance(120)
        assertTrue(disposed)
    }

    fun `retired confirmation rejects a captured action`() {
        val visible = mutableStateOf(true)
        val calls = mutableListOf<String>()
        content {
            DialogPresence(visible = visible.value) {
                ConfirmationDialog(
                    title = "Question", text = "Body", confirmText = "Confirm",
                    onConfirm = { calls += "confirm" },
                    onDismiss = { calls += "dismiss"; visible.value = false }
                )
            }
        }
        advance()
        val click = requireNotNull(compose.onNodeWithText("Confirm")
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        compose.runOnIdle {
            click()
            assertEquals(listOf("confirm", "dismiss"), calls)
        }
        advance(16)
        compose.onNodeWithText("Confirm").assertDoesNotExist()
        compose.runOnIdle {
            click()
            assertEquals(listOf("confirm", "dismiss"), calls)
        }
        advance()
        assertEquals(listOf("confirm", "dismiss"), calls)
    }

    fun `nullable payload survives closing and clears after exit`() {
        val target = mutableStateOf<String?>("original")
        var shown: String? = null
        var disposed = false
        content {
            DialogPresence(target = target.value) { payload ->
                shown = payload
                DisposableEffect(Unit) { onDispose { disposed = true } }
                DialogFrame(onDismiss = {}, title = payload, footer = { BasicText("Done") }) {
                    BasicText(payload)
                }
            }
        }
        advance()
        compose.runOnIdle { target.value = null }
        advance(100)
        assertEquals("original", shown)
        assertFalse(disposed)
        advance()
        assertTrue(disposed)
    }

    fun `reopening reverses current window without disposing its content`() {
        val visible = mutableStateOf(true)
        var mounts = 0
        var disposals = 0
        content {
            DialogPresence(visible = visible.value) {
                DisposableEffect(Unit) { mounts++; onDispose { disposals++ } }
                DialogFrame(onDismiss = {}, title = "Title", footer = { BasicText("Done") }) {
                    BasicText("Body")
                }
            }
        }
        advance()
        compose.runOnIdle { visible.value = false }
        advance(100)
        compose.runOnIdle { visible.value = true }
        advance()
        assertEquals(1, mounts)
        assertEquals(0, disposals)
        compose.onNodeWithTag("dialogFrameBody").assertExists()
    }

    fun `frame consumes inherited presentation and nested windows are independent`() {
        val childVisible = mutableStateOf(false)
        var parent: DialogPresentation? = null
        var child: DialogPresentation? = null
        content {
            DialogPresence(visible = true) {
                parent = LocalDialogPresentation.current
                DialogFrame(onDismiss = {}, title = "Parent", footer = { BasicText("Done") }) {
                    DialogPresence(visible = childVisible.value) {
                        child = LocalDialogPresentation.current
                        DialogFrame(onDismiss = {}, title = "Child", footer = { BasicText("Child done") }) {
                            BasicText("Child body")
                        }
                    }
                }
            }
        }
        advance()
        compose.runOnIdle { childVisible.value = true }
        advance()
        assertTrue(parent !== child)
        compose.runOnIdle { childVisible.value = false }
        advance()
        assertTrue(requireNotNull(parent).interactive)
        compose.onNodeWithText("Parent").assertExists()
        compose.onNodeWithText("Child").assertDoesNotExist()
    }

    fun `owner disposal cancels an exit immediately`() {
        val owner = mutableStateOf(true)
        val visible = mutableStateOf(true)
        var disposed = false
        content {
            if (owner.value) {
                DialogPresence(visible = visible.value) {
                    DisposableEffect(Unit) { onDispose { disposed = true } }
                    DialogFrame(onDismiss = {}, title = "Owned", footer = { BasicText("Done") }) {
                        BasicText("Body")
                    }
                }
            }
        }
        advance()
        compose.runOnIdle { visible.value = false }
        advance(32)
        compose.runOnIdle { owner.value = false }
        advance(16)
        assertTrue(disposed)
        compose.onNodeWithText("Owned").assertDoesNotExist()
    }

    fun `missing bands use the same whole surface animation lifetime`() {
        val visible = mutableStateOf(true)
        var disposed = false
        var presentation: DialogPresentation? = null
        content {
            DialogPresence(visible = visible.value) {
                presentation = LocalDialogPresentation.current
                DisposableEffect(Unit) { onDispose { disposed = true } }
                DialogFrame(onDismiss = {}) { BasicText("No bands") }
            }
        }
        advance()
        assertEquals(DIALOG_MOTION_DURATION_MS, requireNotNull(presentation).durationMillis)
        compose.runOnIdle { visible.value = false }
        advance(32)
        assertFalse(disposed)
        advance(240)
        assertTrue(disposed)
    }

    fun `fade and subtle uniform scale share a bounded reversible path`() {
        assertEquals(0f, dialogFadeAlpha(0f), 0f)
        assertEquals(1f, dialogFadeAlpha(1f), 0f)
        assertEquals(.96f, dialogScale(0f), 0f)
        assertEquals(1f, dialogScale(1f), 0f)
        val opening = (0..20).map { dialogFadeAlpha(it / 20f) }
        assertTrue(opening.zipWithNext().all { (previous, next) -> next >= previous })
        val closing = (20 downTo 0).map { dialogFadeAlpha(it / 20f) }
        assertEquals(opening, closing.reversed())
        assertEquals(0f, dialogFadeAlpha(-1f), 0f)
        assertEquals(1f, dialogFadeAlpha(2f), 0f)
        assertTrue(dialogScale(.5f) > .96f && dialogScale(.5f) < 1f)
    }

    fun `retiring content hides accessibility actions immediately`() {
        val visible = mutableStateOf(true)
        content {
            DialogPresence(visible = visible.value) {
                ConfirmationDialog(
                    title = "Question", text = "Body", confirmText = "Confirm",
                    onConfirm = {}, onDismiss = { visible.value = false }
                )
            }
        }
        advance()
        compose.runOnIdle { visible.value = false }
        advance(16)
        compose.onNodeWithText("Confirm").assertDoesNotExist()
    }

    fun `retiring value selector consumes touches at its former row coordinates`() {
        val visible = mutableStateOf(true)
        var selections = 0
        var dismissals = 0
        var disposed = false
        content {
            DialogPresence(visible = visible.value) {
                DisposableEffect(Unit) { onDispose { disposed = true } }
                ValueSelectorDialog(
                    title = "Choose", selectedValue = "First",
                    values = listOf("First", "Second", "Third"),
                    onValueSelected = { selections++ }, onDismiss = { dismissals++ }
                )
            }
        }
        advance()
        val viewport = compose.onNodeWithTag("dialogFrameViewport")
        val rowCenter = compose.onNodeWithText("Second").fetchSemanticsNode().boundsInRoot.center
        val touchPosition = rowCenter - viewport.fetchSemanticsNode().boundsInRoot.topLeft
        compose.runOnIdle { visible.value = false }
        advance(16)
        assertFalse(disposed)
        compose.onNodeWithText("Second").assertDoesNotExist()
        viewport.performTouchInput { click(touchPosition) }
        compose.runOnIdle {
            assertEquals(0, selections)
            assertEquals(0, dismissals)
            assertFalse(disposed)
        }
        advance()
        assertTrue(disposed)
    }

    fun `motion updates layers without recomposing the dialog root`() {
        var compositions = 0
        content {
            DialogPresence(visible = true) {
                SideEffect { compositions++ }
                DialogFrame(onDismiss = {}, title = "Title", footer = { BasicText("Footer") }) {
                    Box(Modifier.height(120.dp))
                }
            }
        }
        val afterInitial = compositions
        advance()
        assertEquals(afterInitial, compositions)
    }

    fun `replacement during retirement can only act on its own payload`() {
        val target = mutableStateOf<String?>("original")
        val calls = mutableListOf<String>()
        var mounts = 0
        content {
            DialogPresence(target = target.value) { payload ->
                DisposableEffect(Unit) { mounts++; onDispose { } }
                ConfirmationDialog(
                    title = payload, text = "Body", confirmText = "Confirm",
                    onConfirm = { calls += payload }, onDismiss = { target.value = null }
                )
            }
        }
        advance()
        compose.runOnIdle { target.value = null }
        advance(100)
        assertTrue(calls.isEmpty())
        compose.runOnIdle { target.value = "replacement" }
        advance()
        compose.onNodeWithText("Confirm").performClick()
        assertEquals(listOf("replacement"), calls)
        assertEquals(1, mounts)
    }

    fun `consecutive payloads fade through the same window with only the current action enabled`() {
        val target = mutableStateOf<String?>("First")
        var shown = ""
        var presentation: DialogPresentation? = null
        var mounts = 0
        val calls = mutableListOf<String>()
        content {
            DialogPresence(target = target.value) { payload ->
                shown = payload
                presentation = LocalDialogPresentation.current
                DisposableEffect(Unit) { mounts++; onDispose { } }
                ConfirmationDialog(title = payload, text = "Body", confirmText = "Confirm",
                    onConfirm = { calls += payload }, onDismiss = {})
            }
        }
        advance()
        val oldClick = requireNotNull(compose.onNodeWithText("Confirm")
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        compose.runOnIdle { target.value = "Second" }
        advance(100)
        assertEquals("First", shown)
        assertFalse(requireNotNull(presentation).interactive)
        assertTrue(requireNotNull(presentation).motion.value > 0f)
        assertTrue(requireNotNull(presentation).motion.value < 1f)
        compose.runOnIdle { oldClick() }
        assertTrue(calls.isEmpty())
        advance(180)
        assertEquals("Second", shown)
        assertTrue(requireNotNull(presentation).interactive)
        assertTrue(requireNotNull(presentation).motion.value > 0f)
        assertTrue(requireNotNull(presentation).motion.value < 1f)
        advance()
        compose.onNodeWithText("Confirm").performClick()
        assertEquals(listOf("Second"), calls)
        assertEquals(1, mounts)
    }

    fun `replacing again or returning during handoff cancels stale payloads`() {
        val target = mutableStateOf<String?>("First")
        var shown = ""
        var presentation: DialogPresentation? = null
        content {
            DialogPresence(target = target.value) { payload ->
                shown = payload
                presentation = LocalDialogPresentation.current
                DialogFrame(onDismiss = {}, title = payload) { BasicText("Body") }
            }
        }
        advance()
        compose.runOnIdle { target.value = "Second" }
        advance(64)
        compose.runOnIdle { target.value = "Third" }
        advance(32)
        compose.runOnIdle { target.value = "First" }
        advance()
        assertEquals("First", shown)
        assertEquals(1f, requireNotNull(presentation).motion.value, 0f)
        assertTrue(requireNotNull(presentation).interactive)
        compose.onNodeWithText("Second").assertDoesNotExist()
        compose.onNodeWithText("Third").assertDoesNotExist()
        compose.runOnIdle { target.value = null }
        advance()
        compose.onNodeWithTag("dialogFrameCard").assertDoesNotExist()
    }

    fun `initially inactive owners do not schedule a no op animation`() {
        var mounts = 0
        content {
            DialogPresence(visible = false) {
                DisposableEffect(Unit) { mounts++; onDispose { } }
            }
        }
        val beforeIdle = compose.mainClock.currentTime
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(0, mounts)
        assertTrue(compose.mainClock.currentTime - beforeIdle <= 32L)
    }
}
