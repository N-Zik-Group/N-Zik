package app.n_zik.android.design.menu.entries

import android.app.Application
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.design.menu.state.LocalMenuBack
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.library.songs.components.PeriodSelector
import app.n_zik.android.app.shell.MenuStackContent
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.library.options.StatisticsType
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.homeSongsTopSortMenuOrderKey
import app.n_zik.android.data.settings.preferences

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class MenuEntryInteractionTest {
    private val menuEntryActionScenarios by lazy { MenuEntryActionScenarios(composeRule) }

    @get:Rule val composeRule = createComposeRule()

    @Test fun directMenuActionsOfferInformationWithoutActivatingTheShortAction() =
        menuEntryActionScenarios.directMenuActionsOfferInformationWithoutActivatingTheShortAction()

    @OptIn(UnstableApi::class)
    @Test fun `download help describes the batch action from the toolbar and both overflow styles`() =
        menuEntryActionScenarios.`download help describes the batch action from the toolbar and both overflow styles`()

    @Test fun holdingNativeDropdownExplainsWithoutRunningTheCommand() =
        menuEntryActionScenarios.holdingNativeDropdownExplainsWithoutRunningTheCommand()

    @Test
    fun `top period retains the hidden active selection in both layouts`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val periodKey = Preference.HOME_SONGS_TOP_PLAYLIST_PERIOD
        context.preferences.edit()
            .putString(periodKey.key, StatisticsType.OneWeek.name)
            .putString(homeSongsTopSortMenuOrderKey, """["OneYear","OneWeek","Today"]""")
            .apply {
                StatisticsType.entries.forEach { period ->
                    putBoolean("top_sort_${period.name}_visible", period == StatisticsType.OneYear)
                }
            }.apply()
        val grid = mutableStateOf(false)
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                val selector = PeriodSelector(periodKey, homeSongsTopSortMenuOrderKey, "top")
                if (grid.value) selector.GridMenu() else selector.ListMenu()
            }
        }
        for (useGrid in listOf(false, true)) {
            composeRule.runOnIdle { grid.value = useGrid }
            composeRule.onNodeWithText(context.getString(StatisticsType.OneWeek.textId)).assertIsSelected()
            composeRule.onNodeWithText(context.getString(StatisticsType.OneYear.textId)).assertExists()
            composeRule.onNodeWithText(context.getString(StatisticsType.Today.textId)).assertDoesNotExist()
        }
    }

    @Test
    fun `touch exploration removes hidden menu controls on the first frame`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val shadow = shadowOf(manager)
        val previous = manager.isTouchExplorationEnabled
        val visible = mutableStateOf(true)
        var disposed = false
        shadow.setTouchExplorationEnabled(true)
        try {
            composeRule.setContent {
                CompositionLocalProvider(LocalContext provides context) {
                    check(manager.isTouchExplorationEnabled)
                    AnimatedMenuContent(visible.value) {
                        DisposableEffect(Unit) { onDispose { disposed = true } }
                        Spacer(Modifier.size(36.dp))
                    }
                }
            }
            composeRule.waitForIdle()
            composeRule.mainClock.autoAdvance = false
            composeRule.runOnIdle {
                visible.value = false
                Snapshot.sendApplyNotifications()
            }
            composeRule.mainClock.advanceTimeBy(48)
            composeRule.runOnIdle { assertTrue(disposed) }
        } finally {
            composeRule.mainClock.autoAdvance = true
            shadow.setTouchExplorationEnabled(previous)
        }
    }

    @Test
    fun `touch exploration replaces menu metadata without keeping the outgoing title for a fade`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val shadow = shadowOf(manager)
        val previous = manager.isTouchExplorationEnabled
        val title = mutableStateOf("Initial playlist title")
        shadow.setTouchExplorationEnabled(true)
        try {
            composeRule.setContent {
                CompositionLocalProvider(LocalContext provides context) {
                    check(manager.isTouchExplorationEnabled)
                    MenuMetadataText(title.value, TextStyle.Default, Modifier.testTag("metadata"))
                }
            }
            val metadata = composeRule.onNodeWithTag("metadata")
            val previousWidth = metadata.fetchSemanticsNode().boundsInRoot.width
            composeRule.mainClock.autoAdvance = false
            composeRule.runOnIdle {
                title.value = "A"
                Snapshot.sendApplyNotifications()
            }
            composeRule.mainClock.advanceTimeBy(48)
            composeRule.onNodeWithText("A").assertExists()
            // A running Crossfade would still measure the wider outgoing title.
            assertTrue(metadata.fetchSemanticsNode().boundsInRoot.width < previousWidth)
        } finally {
            composeRule.mainClock.autoAdvance = true
            shadow.setTouchExplorationEnabled(previous)
        }
    }

    @Test
    fun `collection queue actions disable after an empty result in list and grid`() =
        menuEntryActionScenarios.`collection queue actions disable after an empty result in list and grid`()

    @Test
    fun `no transition replaces a submenu page without retaining the outgoing page`() {
        val menu = MenuState().apply { display { Text("Parent menu") } }
        composeRule.setContent { MenuStackContent(menu, TransitionEffect.None) }
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnIdle {
            menu.display { Text("Child menu") }
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeBy(64)

        composeRule.onNodeWithText("Child menu", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Parent menu", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `sort toolbar names the action that opens criteria`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val menu = MenuState()
        val sort = Sort(menu, mutableStateOf(PlaylistSortBy.Name), mutableStateOf(SortOrder.Ascending), mutableStateOf(MenuStyle.List))
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) { sort.ToolBarButton() }
        }

        val criterion = context.getString(R.string.library_sort_action_choose_criterion)
        composeRule.onNodeWithContentDescription(context.getString(R.string.library_sort_order_title))
            .assert(SemanticsMatcher("sort criteria long press") { node ->
                node.config.getOrNull(SemanticsActions.OnLongClick)?.label == criterion
            })
            .performSemanticsAction(SemanticsActions.OnLongClick)
        composeRule.runOnIdle { assertTrue(menu.isDisplayed) }
    }

    @Test
    fun `outgoing menu action is unavailable while the new page enters and restored on back`() {
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)
        val menuState = MenuState()
        var opened = 0
        menuState.display {
            ListMenu.Entry("Information", icon = { Spacer(Modifier.size(32.dp)) }, onClick = {
                opened++
                menuState.display {
                    ListMenu.Entry("Back", icon = { Spacer(Modifier.size(32.dp)) }, onClick = LocalMenuBack.current)
                }
            })
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Box(Modifier.testTag("menu-stack")) {
                    MenuStackContent(menuState, TransitionEffect.Fade)
                }
            }
        }

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Information").performClick()
        composeRule.runOnIdle { Snapshot.sendApplyNotifications() }
        composeRule.mainClock.advanceTimeBy(64)
        val inaccessible = SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility)
        composeRule.onNode(
            hasText("Information") and hasAnyAncestor(inaccessible),
            useUnmergedTree = true,
        ).assertExists()
        composeRule.onNodeWithTag("menu-stack").performTouchInput {
            click(Offset(width * 0.1f, centerY))
        }
        composeRule.runOnIdle { assertEquals(1, opened) }

        composeRule.onNodeWithText("Back").performClick()
        composeRule.runOnIdle { Snapshot.sendApplyNotifications() }
        composeRule.mainClock.autoAdvance = true
        composeRule.onNodeWithText("Information").performClick()
        composeRule.runOnIdle { assertEquals(2, opened) }
    }

    @Test
    fun `list and grid expose their menu title and section headings`() {
        val useGrid = mutableStateOf(false)
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                if (useGrid.value) {
                    GridMenu.Menu(title = "Track options", showDragHandle = false) {
                        item { Text("Playback", modifier = Modifier.menuSectionHeading()) }
                    }
                } else {
                    ListMenu.Menu(title = "Track options", showDragHandle = false) {
                        Text("Playback", modifier = Modifier.menuSectionHeading())
                    }
                }
            }
        }

        val isHeading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        for (grid in listOf(false, true)) {
            composeRule.runOnIdle { useGrid.value = grid }
            composeRule.onNodeWithText("Track options").assert(isHeading)
            composeRule.onNodeWithText("Playback").assert(isHeading)
        }
    }

    @Test
    fun `conditional list content loses interaction before its exit finishes`() {
        val visible = mutableStateOf(true)
        var clicks = 0
        composeRule.setContent {
            Box(Modifier.testTag("menu")) {
                AnimatedMenuContent(visible = visible.value) {
                    Text("Opacity", modifier = Modifier.size(80.dp, 48.dp).clickable { clicks++ })
                }
            }
        }

        val root = composeRule.onNodeWithTag("menu")
        val itemCenter = composeRule.onNodeWithText("Opacity").fetchSemanticsNode().boundsInRoot.center -
            root.fetchSemanticsNode().boundsInRoot.topLeft
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle {
            visible.value = false
            Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeBy(48)

        val inaccessible = SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility)
        composeRule.onNode(hasText("Opacity") and hasAnyAncestor(inaccessible), useUnmergedTree = true).assertExists()
        root.performTouchInput { click(itemCenter) }
        composeRule.runOnIdle { assertEquals(0, clicks) }

        composeRule.mainClock.autoAdvance = true
        composeRule.onNodeWithText("Opacity", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `conditional grid cell closes its gap while neighboring items retain their identity`() {
        val visible = mutableStateOf(true)
        composeRule.setContent {
            LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.size(200.dp, 120.dp)) {
                if (visible.value) {
                    animatedMenuItem(1) { Spacer(Modifier.size(48.dp).testTag("optional")) }
                }
                animatedMenuItem(2) { Spacer(Modifier.size(48.dp).testTag("first")) }
                animatedMenuItem(3) { Spacer(Modifier.size(48.dp).testTag("second")) }
            }
        }

        val first = composeRule.onNodeWithTag("first")
        val second = composeRule.onNodeWithTag("second")
        val firstId = first.fetchSemanticsNode().id
        val secondId = second.fetchSemanticsNode().id
        assertTrue(first.fetchSemanticsNode().boundsInRoot.top < second.fetchSemanticsNode().boundsInRoot.top)

        composeRule.runOnIdle { visible.value = false }

        composeRule.onNodeWithTag("optional").assertDoesNotExist()
        assertEquals(firstId, first.fetchSemanticsNode().id)
        assertEquals(secondId, second.fetchSemanticsNode().id)
        assertEquals(first.fetchSemanticsNode().boundsInRoot.top, second.fetchSemanticsNode().boundsInRoot.top, .5f)
    }

    @Test
    fun `list and grid expose toggle state and keep informational rows passive`() =
        menuEntryActionScenarios.`list and grid expose toggle state and keep informational rows passive`()

    @Test
    fun `shared menu icons preserve opted in toggle states and long press labels`() =
        menuEntryActionScenarios.`shared menu icons preserve opted in toggle states and long press labels`()

    @Test
    fun `smart shuffle shows checked state and cannot toggle while loading in either menu`() =
        menuEntryActionScenarios.`smart shuffle shows checked state and cannot toggle while loading in either menu`()

    @Test
    fun `repeat announces each of its three modes in either menu`() =
        menuEntryActionScenarios.`repeat announces each of its three modes in either menu`()

    @Test
    fun `retained playlist action enables only when a choice is available`() =
        menuEntryActionScenarios.`retained playlist action enables only when a choice is available`()
}
