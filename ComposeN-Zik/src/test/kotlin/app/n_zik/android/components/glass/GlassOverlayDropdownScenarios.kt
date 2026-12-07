package app.n_zik.android.components.glass

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography
import app.n_zik.android.utils.preferences
import app.n_zik.android.R
import app.n_zik.android.components.menu.header.BurgerMenuItem
import app.n_zik.android.components.menu.header.burgerMenuWidth
import app.n_zik.android.components.menu.GlassDropdownMenu
import app.n_zik.android.components.glass.backdrop.Backdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberLayerBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.junit4.ComposeContentTestRule

internal class GlassOverlayDropdownScenarios(
    private val compose: ComposeContentTestRule,
) {

    @Composable
    private fun TestTheme(content: @Composable () -> Unit) {
        val shape = RoundedCornerShape(16.dp)
        CompositionLocalProvider(LocalAppearance provides Appearance(
            colorPalette = DefaultDarkColorPalette, typography = Typography.fallback,
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        )) {
            MaterialTheme(content = content)
        }
    }

    fun assertNativeDropdown(globalGlass: Boolean) {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val preferences = context.preferences
        val glassPreferences = context.getSharedPreferences("nzik_square_glass_v2", android.content.Context.MODE_PRIVATE)
        val previousEnabled = preferences.getBoolean(glassEnabledKey, false)
        val hadDropdowns = glassPreferences.contains(glassDropdownsKey)
        val previousDropdowns = glassPreferences.getBoolean(glassDropdownsKey, true)
        val previousMode = glassPreferences.getString(GlassArea.Dropdowns.preferenceKey, null)
        preferences.edit().putBoolean(glassEnabledKey, globalGlass).commit()
        glassPreferences.edit().putBoolean(glassDropdownsKey, false)
            .putString(GlassArea.Dropdowns.preferenceKey, GlassAreaMode.Disabled.name).commit()
        try {
            val host = GlassMenuHostState()
            val trigger = GlassMenuTriggerState()
            val expanded = mutableStateOf(false)
            val themeColor = Color(0xFF71498B)
            var actions = 0
            compose.setContent {
                TestTheme {
                    CompositionLocalProvider(LocalGlassMenuHost provides host) {
                        Box(Modifier.requiredSize(320.dp, 400.dp)) {
                            Box(Modifier.size(48.dp).glassMenuTrigger(trigger)) {
                                GlassDropdownMenu(expanded.value, { expanded.value = false }, themeColor, RectangleShape,
                                    trigger = trigger) {
                                    Box(Modifier.size(120.dp, 64.dp).testTag("native-menu-body").clickable {
                                        actions++
                                        expanded.value = false
                                    })
                                }
                            }
                            GlassDialogOverlayHost(host)
                            GlassOverlayHost(host)
                        }
                    }
                }
            }
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            compose.runOnIdle {
                expanded.value = true
                Snapshot.sendApplyNotifications()
            }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeBy(GLASS_MENU_OPEN_DURATION_MS / 2L)
            compose.waitForIdle()
            compose.runOnIdle {
                val entry = requireNotNull(host.entry)
                assertFalse(entry.settings.usesGlassMaterial(GlassArea.Dropdowns))
                assertEquals(themeColor, entry.containerColor)
                assertEquals(trigger.bounds, entry.anchor)
                assertSame(trigger, entry.trigger)
                val moving = requireNotNull(trigger.menuBounds)
                assertTrue("native pane is expanding from its trigger", moving.width > trigger.bounds.width)
            }
            compose.mainClock.advanceTimeBy(GLASS_MENU_OPEN_DURATION_MS.toLong())
            compose.waitForIdle()
            val pixels = compose.onNodeWithTag("native-menu-body").captureToImage().toPixelMap()
            val actual = pixels[pixels.width / 2, pixels.height / 2]
            assertEquals(themeColor.red, actual.red, .01f)
            assertEquals(themeColor.green, actual.green, .01f)
            assertEquals(themeColor.blue, actual.blue, .01f)
            compose.mainClock.autoAdvance = true
            compose.onNodeWithTag("native-menu-body").performClick()
            compose.waitForIdle()
            compose.runOnIdle {
                assertEquals(1, actions)
                assertNull(host.entry)
                assertFalse(trigger.isTransferred)
            }
        } finally {
            compose.mainClock.autoAdvance = true
            preferences.edit().putBoolean(glassEnabledKey, previousEnabled).commit()
            glassPreferences.edit().apply {
                if (hadDropdowns) putBoolean(glassDropdownsKey, previousDropdowns) else remove(glassDropdownsKey)
                if (previousMode != null) putString(GlassArea.Dropdowns.preferenceKey, previousMode)
                else remove(GlassArea.Dropdowns.preferenceKey)
            }.commit()
        }
    }

    fun `overlay menu is constrained above dispatched IME insets`() {
        val host = GlassMenuHostState()
        var view: android.view.View? = null
        var viewport = IntSize.Zero
        compose.setContent {
            TestTheme {
                view = androidx.compose.ui.platform.LocalView.current
                Box(Modifier.onSizeChanged { viewport = it }) {
                    GlassOverlayHost(host)
                }
            }
        }
        compose.runOnIdle {
            host.show(GlassMenuEntry(
                id = "ime-menu", anchor = Rect(20f, 620f, 80f, 680f),
                settings = GlassSettings(enabled = true), onDismiss = {}, shape = RectangleShape,
                content = { Box(Modifier.size(120.dp, 300.dp).testTag("ime-options")) },
            ))
        }
        compose.waitForIdle()
        val keyboardHeight = (viewport.height * .6f).toInt()
        val keyboardTop = viewport.height - keyboardHeight
        compose.runOnIdle {
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(requireNotNull(view),
                androidx.core.view.WindowInsetsCompat.Builder()
                    .setInsets(androidx.core.view.WindowInsetsCompat.Type.ime(),
                        androidx.core.graphics.Insets.of(0, 0, 0, keyboardHeight))
                    .setVisible(androidx.core.view.WindowInsetsCompat.Type.ime(), true).build())
        }
        compose.waitForIdle()
        val bounds = compose.onNodeWithTag("ime-options").fetchSemanticsNode().boundsInRoot
        assertTrue("menu options remain above keyboard: $bounds / $keyboardTop", bounds.bottom <= keyboardTop + 1f)
    }

    fun `real dropdown preserves caller locals while host supplies its sampled backdrop`() {
        val host = GlassMenuHostState()
        val expanded = mutableStateOf(false)
        val ownerValue = staticCompositionLocalOf { "host" }
        var capturedValue = ""
        var capturedBackdrop: Backdrop? = null
        var callerBackdrop: Backdrop? = null
        compose.setContent {
            TestTheme {
                val page = rememberLayerBackdrop()
                callerBackdrop = page
                CompositionLocalProvider(
                    LocalGlassMenuHost provides host,
                    LocalGlassPreviewSettings provides GlassSettings(menuDimming = .75f),
                ) {
                    Box {
                        CompositionLocalProvider(ownerValue provides "owner", LocalGlassBackdrop provides page) {
                            Box(Modifier.size(48.dp)) {
                                GlassDropdownMenu(expanded.value, {}, Color.Transparent, RectangleShape) {
                                    capturedValue = ownerValue.current
                                    capturedBackdrop = LocalGlassBackdrop.current
                                    Text("Owner content")
                                }
                            }
                        }
                        GlassDialogOverlayHost(host)
                        GlassOverlayHost(host)
                    }
                }
            }
        }
        compose.runOnIdle { expanded.value = true }
        compose.onNodeWithText("Owner content").assertIsDisplayed()
        compose.runOnIdle {
            assertSame(callerBackdrop, requireNotNull(host.entry).backdrop)
            assertEquals("owner", capturedValue)
            assertTrue("host dimmed source must override captured owner source", capturedBackdrop !== callerBackdrop)
            assertTrue(capturedBackdrop != null)
        }
    }

    fun `RTL menu opens toward the center from a leading physical edge`() {
        val host = GlassMenuHostState()
        val trigger = GlassMenuTriggerState()
        compose.setContent {
            TestTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    GlassOverlayHost(host)
                }
            }
        }
        compose.runOnIdle {
            trigger.bounds = Rect(32f, 20f, 80f, 68f)
            host.show(GlassMenuEntry(
                id = "rtl-menu", anchor = trigger.bounds, trigger = trigger,
                settings = GlassSettings(enabled = false), onDismiss = {}, shape = RectangleShape,
                content = { Box(Modifier.size(120.dp, 48.dp).testTag("rtl-menu-body")) },
            ))
        }
        val entry = compose.onNodeWithTag("rtl-menu-body").assertIsDisplayed().fetchSemanticsNode()
        assertEquals(32f, entry.boundsInRoot.left, 1f)
    }

    fun `dropdown keeps exact themed container color and alpha with native unspecified default`() {
        val host = GlassMenuHostState()
        val expanded = mutableStateOf(false)
        val themedColor = Color(0xFF71498B).copy(alpha = .9f)
        val requested = mutableStateOf(themedColor)
        var nativeDefault = Color.Unspecified
        compose.setContent {
            TestTheme {
                nativeDefault = MenuDefaults.containerColor
                CompositionLocalProvider(
                    LocalGlassMenuHost provides host,
                    LocalGlassPreviewSettings provides GlassSettings(),
                ) {
                    Box(Modifier.size(48.dp)) {
                        GlassDropdownMenu(
                            expanded = expanded.value,
                            onDismissRequest = {},
                            containerColor = requested.value,
                            shape = RectangleShape,
                        ) { }
                    }
                    GlassDialogOverlayHost(host)
                }
            }
        }
        compose.runOnIdle { expanded.value = true }
        compose.runOnIdle {
            assertEquals(themedColor, requireNotNull(host.entry).containerColor)
            requested.value = Color.Transparent
        }
        compose.runOnIdle {
            assertEquals(Color.Transparent, requireNotNull(host.entry).containerColor)
            requested.value = Color.Unspecified
        }
        compose.runOnIdle { assertEquals(nativeDefault, requireNotNull(host.entry).containerColor) }
    }

    fun `pane matches native intrinsic bounds keeps content size during morph and scrolls to last action`() {
        val native = mutableStateOf(true)
        val progress = mutableStateOf(.35f)
        var nativeSize = IntSize.Zero
        var finalSize = IntSize.Zero
        var animatedSize = IntSize.Zero
        var lastAction = false
        compose.setContent {
            TestTheme {
                Box(Modifier.requiredSize(320.dp, 200.dp)) {
                    if (native.value) {
                        DropdownMenu(
                            expanded = true,
                            onDismissRequest = {},
                            modifier = Modifier.heightIn(max = 200.dp).onSizeChanged { nativeSize = it },
                        ) {
                            repeat(12) { index ->
                                DropdownMenuItem(text = { Text("Item $index") }, onClick = {})
                            }
                        }
                    } else {
                        GlassMenuPane(
                            progress = progress.value,
                            anchor = Rect(0f, 0f, 48f, 48f),
                            modifier = Modifier.onSizeChanged { animatedSize = it },
                            onFinalSize = { finalSize = it },
                        ) {
                            repeat(12) { index ->
                                DropdownMenuItem(text = { Text("Item $index") }, onClick = { if (index == 11) lastAction = true })
                            }
                        }
                    }
                }
            }
        }
        compose.runOnIdle {
            assertTrue(nativeSize.width > 0)
            native.value = false
        }
        compose.runOnIdle {
            assertEquals(nativeSize, finalSize)
            assertTrue(animatedSize.height < finalSize.height)
            progress.value = 1f
        }
        compose.runOnIdle {
            assertEquals(nativeSize, finalSize)
            assertEquals(finalSize, animatedSize)
        }
        compose.onNodeWithText("Item 11").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(lastAction) }
    }

    fun `profile row accepts touches across its full width and height as a long label scrolls`() {
        val label = mutableStateOf("Settings")
        var pane = Rect.Zero
        var divider = Rect.Zero
        var taps = 0
        compose.setContent {
            TestTheme {
                GlassMenuPane(
                    progress = 1f,
                    anchor = Rect(0f, 0f, 48f, 48f),
                    modifier = Modifier.onGloballyPositioned { pane = it.boundsInRoot() },
                    contentModifier = Modifier.burgerMenuWidth(),
                ) {
                    GlassHorizontalSeparator(
                        modifier = Modifier.onGloballyPositioned { divider = it.boundsInRoot() },
                        area = GlassArea.Dropdowns,
                    )
                    BurgerMenuItem(
                        iconRes = R.drawable.settings,
                        label = label.value,
                        onShortTap = { taps++ },
                        onLongTap = {},
                    )
                }
            }
        }
        val naturalWidth = compose.runOnIdle { pane.width }
        val longLabel = "Enable debug logs and open the diagnostic settings"
        compose.runOnIdle { label.value = longLabel }
        compose.mainClock.advanceTimeBy(2_000)
        val settings = compose.onNodeWithText(longLabel)
        val row = settings.fetchSemanticsNode().boundsInRoot
        compose.runOnIdle {
            assertEquals(naturalWidth, pane.width, 1f)
            assertEquals(pane.left, row.left, 1f)
            assertEquals(pane.right, row.right, 1f)
            assertEquals(row.left, divider.left, 1f)
            assertEquals(row.right, divider.right, 1f)
            assertEquals(divider.bottom, row.top, 1f)
        }
        settings.performTouchInput {
            click(topLeft + Offset(1f, 1f))
            click(topRight + Offset(-1f, 1f))
            click(bottomLeft + Offset(1f, -1f))
            click(bottomRight - Offset(1f, 1f))
        }
        compose.runOnIdle { assertEquals(4, taps) }
    }

    fun `returning source icon stays centered and moves with the shrinking bubble`() {
        val progress = mutableStateOf(.16f)
        var paneBounds = Rect.Zero
        var iconBounds = Rect.Zero
        compose.setContent {
            TestTheme {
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
            TestTheme {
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
            TestTheme {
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
            TestTheme { GlassOverlayHost(host) }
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
            compose.setContent { TestTheme { GlassOverlayHost(host) } }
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
            TestTheme {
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
