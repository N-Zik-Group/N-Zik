package app.n_zik.android.components.glass.overlay

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.menu.GLASS_MENU_CLOSE_DURATION_MS
import app.n_zik.android.components.glass.menu.GLASS_MENU_OPEN_DURATION_MS
import app.n_zik.android.components.glass.menu.GlassMenuTriggerState
import app.n_zik.android.components.glass.menu.glassMenuFrame
import app.n_zik.android.components.glass.menu.glassMenuSourceAlpha
import app.n_zik.android.components.glass.menu.glassMenuTrigger
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography

internal class GlassOverlayDropdownLifecycleScenarios(
    private val compose: ComposeContentTestRule,
) {

    fun `returning source icon stays centered and moves with the shrinking bubble`() {
        val progress = mutableStateOf(.16f)
        var paneBounds = Rect.Zero
        var iconBounds = Rect.Zero
        compose.setContent {
            GlassOverlayTestTheme {
                Box(Modifier.requiredSize(320.dp, 400.dp)) {
                    GlassMenuPane(
                        progress = progress.value,
                        anchor = Rect(0f, 0f, 48f, 48f),
                        modifier = Modifier.onGloballyPositioned { paneBounds = it.boundsInRoot() },
                        triggerContent = {
                            Box(Modifier.size(8.dp).onGloballyPositioned { iconBounds = it.boundsInRoot() })
                        },
                    ) {
                        repeat(3) { DropdownMenuItem(text = { Text("Action $it") }, onClick = {}) }
                    }
                }
            }
        }
        var expandedIconBounds = Rect.Zero
        compose.runOnIdle {
            assertTrue(glassMenuSourceAlpha(progress.value) > 0f)
            assertEquals(paneBounds.center.x, iconBounds.center.x, 1f)
            assertEquals(paneBounds.center.y, iconBounds.center.y, 1f)
            expandedIconBounds = iconBounds
            progress.value = .05f
        }
        compose.runOnIdle {
            assertEquals(paneBounds.center.x, iconBounds.center.x, 1f)
            assertEquals(paneBounds.center.y, iconBounds.center.y, 1f)
            assertTrue(iconBounds.center.x < expandedIconBounds.center.x)
            assertTrue(iconBounds.center.y < expandedIconBounds.center.y)
        }
    }

    fun `source glyph starts at own button and follows the same pane arc back home`() {
        val progress = mutableStateOf(0f)
        var iconBounds = Rect.Zero
        val anchor = Rect(200f, 40f, 248f, 88f)
        val target = Rect(100f, 88f, 248f, 280f)
        compose.setContent {
            GlassOverlayTestTheme {
                Box(Modifier.requiredSize(320.dp, 400.dp)) {
                    val frame = glassMenuFrame(anchor, target, progress.value).bounds
                    GlassMenuSource(progress.value, anchor, frame) {
                        Box(Modifier.size(8.dp).onGloballyPositioned { iconBounds = it.boundsInRoot() })
                    }
                }
            }
        }
        var initialIcon = Rect.Zero
        compose.runOnIdle {
            assertEquals(anchor.center.x, iconBounds.center.x, 1f)
            assertEquals(anchor.center.y, iconBounds.center.y, 1f)
            initialIcon = iconBounds
            progress.value = .16f
        }
        compose.runOnIdle {
            val frame = glassMenuFrame(anchor, target, .16f).bounds
            assertEquals(frame.center.x, iconBounds.center.x, 1f)
            assertEquals(frame.center.y, iconBounds.center.y, 1f)
            assertTrue(iconBounds.center.x < initialIcon.center.x)
            assertTrue(iconBounds.center.y > initialIcon.center.y)
            progress.value = 0f
        }
        compose.runOnIdle {
            assertEquals(initialIcon, iconBounds)
        }
    }

    fun `tall transferred menu scrolls below its own button instead of moving above it`() {
        val host = GlassMenuHostState()
        val trigger = GlassMenuTriggerState()
        var viewport = IntSize.Zero
        compose.setContent {
            GlassOverlayTestTheme {
                Box(Modifier.requiredSize(320.dp, 400.dp).onSizeChanged { viewport = it }) {
                    GlassOverlayHost(host)
                }
            }
        }
        compose.runOnIdle {
            trigger.bounds = Rect(200f, 40f, 248f, 88f)
            host.show(GlassMenuEntry(
                id = "tall-transferred", anchor = trigger.bounds, trigger = trigger,
                settings = GlassSettings(), onDismiss = {}, shape = RectangleShape,
                modifier = Modifier.testTag("below-options"),
                content = { repeat(30) { DropdownMenuItem(text = { Text("Option $it") }, onClick = {}) } },
            ))
        }
        compose.waitForIdle()
        val bounds = compose.onNodeWithTag("below-options").fetchSemanticsNode().boundsInRoot
        assertEquals(trigger.bounds.bottom, bounds.top, 1f)
        assertTrue("the menu scrolls within the remaining viewport", bounds.bottom <= viewport.height + 1f)
    }

    fun `animated close remains mounted and reopening cancels its removal`() {
        val host = GlassMenuHostState()
        val source = GlassMenuTriggerState()
        val entry = GlassMenuEntry(Any(), Rect(20f, 20f, 68f, 68f), GlassSettings(), {}, {
            DropdownMenuItem(text = { Text("Action") }, onClick = {})
        }, trigger = source, shape = RectangleShape)
        host.show(entry)
        compose.setContent {
            GlassOverlayTestTheme { GlassOverlayHost(host) }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        fun applyStateChange(change: () -> Unit) {
            compose.runOnIdle {
                change()
                Snapshot.sendApplyNotifications()
            }
            // Recompose and launch the animation before advancing its own clock.
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        applyStateChange { host.hide(entry.id) }
        compose.mainClock.advanceTimeBy(32)
        compose.waitForIdle()
        compose.runOnIdle {
            assertFalse(requireNotNull(host.entry).visible)
            assertEquals(entry.id, source.owner)
        }
        applyStateChange { host.show(entry) }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(GLASS_MENU_OPEN_DURATION_MS.toLong())
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue(requireNotNull(host.entry).visible)
            assertEquals(entry.id, source.owner)
        }
        applyStateChange { host.hide(entry.id) }
        // Animatable's first frame establishes time zero before the finite close/settle duration.
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(GLASS_MENU_CLOSE_DURATION_MS.toLong())
        compose.waitForIdle()
        compose.runOnIdle {
            assertNull(host.entry)
            assertNull(source.owner)
        }
    }

    fun `disabled motion removes a dismissed pane immediately`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        try {
            val host = GlassMenuHostState()
            val id = Any()
            host.show(GlassMenuEntry(id, Rect(20f, 20f, 68f, 68f), GlassSettings(), {}, {
                DropdownMenuItem(text = { Text("Action") }, onClick = {})
            }, shape = RectangleShape))
            compose.setContent { GlassOverlayTestTheme { GlassOverlayHost(host) } }
            compose.runOnIdle { host.hide(id) }
            compose.runOnIdle { assertNull(host.entry) }
        } finally {
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }

    fun `only the owning source transfers to the menu and closing restores its unchanged hit target`() {
        val host = GlassMenuHostState()
        val source = GlassMenuTriggerState()
        val other = GlassMenuTriggerState()
        val id = Any()
        var clicks = 0
        val sourceShape = RoundedCornerShape(7.dp)
        source.shape = sourceShape
        source.content = { Text("Transferred source") }
        compose.setContent {
            GlassOverlayTestTheme {
                Box {
                    Column {
                        Box(Modifier.size(48.dp).glassMenuTrigger(source).clickable { clicks++ }) { Text("Source") }
                        Box(Modifier.size(48.dp).glassMenuTrigger(other)) { Text("Other") }
                    }
                    GlassOverlayHost(host)
                }
            }
        }
        var initialBounds = Rect.Zero
        compose.runOnIdle {
            initialBounds = source.bounds
            host.show(GlassMenuEntry(id, source.bounds, GlassSettings(), {}, {
                DropdownMenuItem(text = { Text("Shared action") }, onClick = {})
            }, trigger = source, shape = RectangleShape))
            assertEquals(id, source.owner)
            assertNull(other.owner)
        }
        compose.waitForIdle()
        compose.onNodeWithText("Source").assertDoesNotExist()
        compose.onNodeWithText("Other").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(initialBounds, source.bounds)
            host.hide(id)
            assertEquals("the surface stays transferred throughout the exit", id, source.owner)
            host.clear(Any())
            assertEquals(id, source.owner)
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertNull(host.entry)
            assertNull(source.owner)
            assertEquals(initialBounds, source.bounds)
            assertSame(sourceShape, source.shape)
        }
        compose.onNodeWithText("Source").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, clicks) }
    }
}

@Composable
internal fun GlassOverlayTestTheme(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    CompositionLocalProvider(LocalAppearance provides Appearance(
        colorPalette = DefaultDarkColorPalette, typography = Typography.fallback,
        thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
    )) {
        MaterialTheme(content = content)
    }
}
