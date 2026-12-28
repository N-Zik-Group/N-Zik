package app.n_zik.android.feature.settings.components.common.controls

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.rail.LocalSideRailContentInsets
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.feature.settings.components.common.navigation.rememberSettingsContentPadding

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SettingsCardSlotTest {
    @get:Rule val composeRule = createComposeRule()
    private val appearance = Appearance(
        DefaultDarkColorPalette, Typography.fallback, CircleShape, CircleShape, CircleShape,
    )

    @Test fun `lazy cards retain one source and shared host with current state captures`() {
        val slots = SettingsCardSlots()
        val value = mutableStateOf("before")
        val mounted = mutableSetOf<Int>()
        var sourceInstances = 0
        composeRule.setContent {
            Column {
                CompositionLocalProvider(LocalSettingsCardSlots provides slots) {
                    DisposableEffect(Unit) {
                        sourceInstances++
                        onDispose { }
                    }
                    Text("shared dialog host")
                    val captured = value.value
                    repeat(20) { card ->
                        SettingsCardSlot(card, modifier = { Modifier.height(400.dp) }) {
                            DisposableEffect(card) {
                                mounted.add(card)
                                onDispose { mounted.remove(card) }
                            }
                            Text("card $card: $captured")
                        }
                    }
                }
                LazyColumn(Modifier.height(300.dp).testTag("cards")) {
                    items((0 until 20).toList(), key = { it }) { card ->
                        val content = slots.content[card]
                        if (content != null) content.value()
                        else Spacer(Modifier.height(400.dp))
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("shared dialog host").assertCountEquals(1)
        composeRule.onNodeWithText("card 0: before").assertExists()
        composeRule.runOnIdle {
            assertEquals(1, sourceInstances)
            assertFalse("Far cards must not be composed eagerly", 19 in mounted)
            value.value = "after"
        }
        composeRule.onNodeWithText("card 0: after").assertExists()
        composeRule.onNodeWithTag("cards").performScrollToIndex(19)
        composeRule.onNodeWithText("card 19: after").assertExists()
        composeRule.onAllNodesWithText("shared dialog host").assertCountEquals(1)
        composeRule.runOnIdle { assertEquals(1, sourceInstances) }
    }

    @Test fun `legacy source hosts render cards directly without a collector`() {
        composeRule.setContent {
            SettingsCardSlot(1) { Text("direct card") }
        }
        composeRule.onNodeWithText("direct card").assertExists()
    }

    @Test fun `conditional sync slots retain their source position when enabled later`() {
        val slots = SettingsCardSlots()
        val enabled = mutableStateOf(false)
        composeRule.setContent {
            CompositionLocalProvider(LocalSettingsCardSlots provides slots) {
                SettingsCardSlot(1, order = 0) { Text("login") }
                if (enabled.value) SettingsCardSlot(2, order = 1) { Text("sync") }
                SettingsCardSlot(3, order = 2) { Text("following card") }
            }
        }
        composeRule.runOnIdle {
            assertEquals(listOf(1, 3), slots.titles.toList())
            enabled.value = true
        }
        composeRule.runOnIdle {
            assertEquals(listOf(1, 2, 3), slots.titles.toList())
            enabled.value = false
        }
        composeRule.runOnIdle { assertEquals(listOf(1, 3), slots.titles.toList()) }
    }

    @Test fun `pinned restart footer stays below the mini player and reserves each inset once`() {
        val warning = mutableStateOf(false)
        val hasFooter = mutableStateOf(false)
        val systemBottomInset = PaddingValues(bottom = 24.dp)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalDensity provides Density(1f),
                LocalPlayerAwareWindowInsets provides WindowInsets(bottom = 140.dp),
                LocalSideRailContentInsets provides WindowInsets(left = 50.dp),
            ) {
                Column(Modifier.size(300.dp, 400.dp).testTag("footer-root")) {
                    LazyColumn(
                        modifier = Modifier.weight(1f).testTag("footer-list"),
                        contentPadding = rememberSettingsContentPadding(
                            base = PaddingValues(bottom = 100.dp),
                            footerBottomInset = systemBottomInset.takeIf { hasFooter.value },
                        ),
                    ) {
                        items(20) { index ->
                            Box(Modifier.fillMaxWidth().height(30.dp).testTag("footer-row-$index"))
                        }
                    }
                    SettingsPinnedFooter(
                        bottomSpacer = 0.dp,
                        contentPadding = rememberPageChromeContentPadding(
                            topInsetProvider = { 0.dp },
                        ).let { chromePadding ->
                            object : PaddingValues by chromePadding {
                                override fun calculateBottomPadding() = systemBottomInset.calculateBottomPadding()
                            }
                        },
                        onVisibilityChanged = { hasFooter.value = it },
                    ) {
                        if (warning.value) Box(Modifier.fillMaxWidth().height(24.dp).testTag("restart-action"))
                    }
                }
            }
        }
        fun scrollToEnd() {
            composeRule.onNodeWithTag("footer-list").performScrollToIndex(19)
            composeRule.waitForIdle()
        }
        fun bounds(tag: String) = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        scrollToEnd()
        val root = bounds("footer-root")
        assertEquals(root.bottom - 140f, bounds("footer-row-19").bottom, 0f)
        composeRule.runOnIdle { warning.value = true }
        scrollToEnd()
        val action = bounds("restart-action")
        assertEquals(root.bottom - 24f, action.bottom, 0f)
        assertEquals(root.left + 50f, action.left, 0f)
        assertEquals(action.top, bounds("footer-list").bottom, 0f)
        assertEquals(action.top - 122f, bounds("footer-row-19").bottom, 0f)
        composeRule.runOnIdle { warning.value = false }
        scrollToEnd()
        assertEquals(root.bottom, bounds("footer-list").bottom, 0f)
        assertEquals(root.bottom - 140f, bounds("footer-row-19").bottom, 0f)
    }

    @Test fun `restart prompt stays accessible after scrolling and releases its inset when dismissed`() {
        val warning = mutableStateOf(false)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.height(300.dp)) {
                    LazyColumn(Modifier.weight(1f).testTag("cards")) {
                        items(20) { Spacer(Modifier.height(400.dp)) }
                    }
                    SettingsPinnedFooter(40.dp) {
                        if (warning.value) Text("restart service")
                    }
                }
            }
        }
        composeRule.onNodeWithTag("cards").performScrollToIndex(19)
        composeRule.onNodeWithText("restart service").assertDoesNotExist()
        val initialHeight = composeRule.onNodeWithTag("cards").fetchSemanticsNode().boundsInRoot.height
        composeRule.runOnIdle { warning.value = true }
        composeRule.onNodeWithText("restart service").assertIsDisplayed()
        composeRule.runOnIdle { warning.value = false }
        composeRule.onNodeWithText("restart service").assertDoesNotExist()
        composeRule.waitForIdle()
        assertEquals(initialHeight, composeRule.onNodeWithTag("cards").fetchSemanticsNode().boundsInRoot.height, 0f)
    }

    @Test
    fun `filtered cards register in requested order and release hidden modifiers`() {
        val slots = SettingsCardSlots()
        val selection = mutableStateOf<Set<Int>?>(emptySet())
        val applied = mutableSetOf<Int>()
        composeRule.setContent {
            CompositionLocalProvider(LocalSettingsCardSlots provides slots) {
                val cardModifier: @Composable (Int) -> Modifier = { id ->
                    DisposableEffect(id) {
                        applied.add(id)
                        onDispose { applied.remove(id) }
                    }
                    Modifier
                }
                SettingsCardSlot(10, selection.value, cardModifier, order = 2) { Text("second") }
                SettingsCardSlot(20, selection.value, cardModifier, order = 1) { Text("first") }
            }
            Column { slots.titles.forEach { id -> key(id) { slots.content[id]?.value?.invoke() } } }
        }
        composeRule.runOnIdle {
            assertEquals(emptyList<Int>(), slots.titles.toList())
            assertEquals(emptySet<Int>(), applied)
            selection.value = setOf(10)
        }
        composeRule.onNodeWithText("second").assertExists()
        composeRule.runOnIdle {
            assertEquals(listOf(10), slots.titles.toList())
            assertEquals(setOf(10), applied)
            selection.value = null
        }
        composeRule.onNodeWithText("first").assertExists()
        composeRule.runOnIdle {
            assertEquals(listOf(20, 10), slots.titles.toList())
            assertEquals(setOf(10, 20), applied)
            selection.value = setOf(20)
        }
        composeRule.onAllNodesWithText("second").assertCountEquals(0)
        composeRule.runOnIdle {
            assertEquals(listOf(20), slots.titles.toList())
            assertEquals(setOf(20), applied)
            assertFalse(10 in slots.content)
            assertFalse(10 in slots.order)
        }
    }
}
