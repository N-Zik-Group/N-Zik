package app.n_zik.android.design.menu.entries

import android.app.Application
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.actions.collectionQueueActions
import app.n_zik.android.design.menu.dropdown.DropdownMenu
import app.n_zik.android.feature.library.playlists.menu.actions.CollectionImportStatus
import app.n_zik.android.feature.library.playlists.menu.actions.rememberCollectionAddAction
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.menu.state.withMenuClick
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.app.navigation.tabs.playback.SmartShuffle
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.navigation.tabs.toolbar.StatefulMenuIcon
import app.n_zik.android.design.collection.collectionToolbarAction
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.models.Song
import app.n_zik.android.feature.player.screen.queue.Repeat
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.queueLoopTypeKey

internal class MenuEntryActionScenarios(
    private val composeRule: ComposeContentTestRule,
) {

    fun directMenuActionsOfferInformationWithoutActivatingTheShortAction() {
        val grid = mutableStateOf(false)
        val shape = RoundedCornerShape(8.dp)
        var clicks = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)) {
                if (grid.value) GridMenu.Entry("Option", icon = {}, subtitle = "What it does", onClick = { clicks++ })
                else ListMenu.Entry("Option", icon = {}, subtitle = "What it does", onClick = { clicks++ })
            }
        }
        mockkObject(Toaster)
        try {
            every { Toaster.i("What it does", any()) } just Runs
            for (useGrid in listOf(false, true)) {
                composeRule.runOnIdle { grid.value = useGrid }
                val entry = composeRule.onNodeWithText("Option")
                assertEquals("What it does", entry.fetchSemanticsNode().config[SemanticsActions.OnLongClick].label)
                entry.performSemanticsAction(SemanticsActions.OnLongClick)
            }
            verify(exactly = 2) { Toaster.i("What it does", any()) }
            assertEquals(0, clicks)
        } finally {
            unmockkObject(Toaster)
        }
    }

    @OptIn(UnstableApi::class)
    fun `download help describes the batch action from the toolbar and both overflow styles`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val shape = RoundedCornerShape(8.dp)
        val placement = mutableStateOf("toolbar")
        val pendingSongs = mutableStateOf<List<Song>?>(null)
        val song = Song.makePlaceholder("online-track")
        val download = DownloadAllSongsDialog(pendingSongs, { listOf(song) }, null, unavailableIds = { emptySet() })
        val helpId = R.string.downloads_action_download_all
        val help = context.getString(helpId)
        val title = context.getString(R.string.downloads_title)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)) {
                val menuAction = collectionToolbarAction(
                    ToolbarAction.DOWNLOAD, label = R.string.downloads_title,
                    dismissMenu = false, helpFrom = download, onClick = download::onShortClick,
                )
                when (placement.value) {
                    "toolbar" -> menuAction.ToolBarButton()
                    "list" -> ListMenu.Menu(showDragHandle = false) { menuAction.ListMenuItem() }
                    "grid" -> GridMenu.Menu(showDragHandle = false) { item { menuAction.GridMenuItem() } }
                }
            }
        }
        mockkObject(Toaster) {
            every { Toaster.i(helpId, duration = any()) } just Runs
            for (surface in listOf("toolbar", "list", "grid")) {
                composeRule.runOnIdle { placement.value = surface }
                val action = if (surface == "toolbar") composeRule.onNodeWithContentDescription(title)
                    else composeRule.onNodeWithText(title)
                assertEquals(help, action.fetchSemanticsNode().config[SemanticsActions.OnLongClick].label)
                action.performSemanticsAction(SemanticsActions.OnLongClick)
            }
            verify(exactly = 3) { Toaster.i(helpId, duration = any()) }
        }
        assertEquals(null, pendingSongs.value)
    }

    fun holdingNativeDropdownExplainsWithoutRunningTheCommand() {
        val shape = RoundedCornerShape(8.dp)
        var clicks = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)) {
                DropdownMenu.Item(iconId = R.drawable.search, customText = "Find music") { clicks++ }.Draw()
            }
        }
        mockkObject(Toaster) {
            every { Toaster.i("Find music", any()) } just Runs
            val item = composeRule.onNodeWithText("Find music")
            item.performTouchInput { longClick() }
            composeRule.runOnIdle { assertEquals(0, clicks) }
            verify(exactly = 1) { Toaster.i("Find music", any()) }
            item.performTouchInput { click() }
            composeRule.runOnIdle { assertEquals(1, clicks) }
        }
    }

    fun `collection queue actions disable after an empty result in list and grid`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val menu = MenuState()
        val songs = mutableStateOf<List<Song>?>(null)
        val useGrid = mutableStateOf(false)
        val failed = mutableStateOf(false)
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                val (next, enqueue) = collectionQueueActions(context, menu, { null }, songs.value, failed.value) {
                    error("No queue mutation expected")
                }
                if (useGrid.value) {
                    GridMenu.Menu(showDragHandle = false) {
                        item { next.GridMenuItem() }
                        item { enqueue.GridMenuItem() }
                    }
                } else {
                    ListMenu.Menu(showDragHandle = false) {
                        next.ListMenuItem()
                        enqueue.ListMenuItem()
                    }
                }
            }
        }
        val next = composeRule.onNodeWithText(context.getString(R.string.player_action_play_next))
        val enqueue = composeRule.onNodeWithText(context.getString(R.string.player_action_enqueue))
        for (grid in listOf(false, true)) {
            composeRule.runOnIdle {
                useGrid.value = grid
                songs.value = null
                failed.value = false
            }
            next.assertIsEnabled()
            enqueue.assertIsEnabled()
            composeRule.runOnIdle { failed.value = true }
            next.assertIsEnabled()
            enqueue.assertIsEnabled()
            composeRule.runOnIdle {
                failed.value = false
                songs.value = emptyList()
            }
            next.assertIsNotEnabled()
            enqueue.assertIsNotEnabled()
            composeRule.runOnIdle { songs.value = listOf(Song.makePlaceholder("playable")) }
            next.assertIsEnabled()
            enqueue.assertIsEnabled()
        }
    }

    fun `list and grid expose toggle state and keep informational rows passive`() {
        val useGrid = mutableStateOf(false)
        val checked = mutableStateOf(false)
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                val toggle = Modifier.menuToggleSemantics(checked.value)
                val toggleClick = { checked.value = !checked.value }
                if (useGrid.value) {
                    GridMenu.Menu(showDragHandle = false) {
                        item { GridMenu.Entry("Listener", icon = {}) }
                        item {
                            GridMenu.Entry("Sync volume", icon = {}, modifier = toggle, onClick = toggleClick)
                        }
                    }
                } else {
                    ListMenu.Menu(showDragHandle = false) {
                        ListMenu.Entry("Listener", icon = {})
                        ListMenu.Entry("Sync volume", icon = {}, modifier = toggle, onClick = toggleClick)
                    }
                }
            }
        }

        val toggle = composeRule.onNodeWithText("Sync volume")
        val switchRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        val noClick = SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick)
        for (grid in listOf(false, true)) {
            composeRule.runOnIdle {
                useGrid.value = grid
                checked.value = false
            }
            composeRule.onNodeWithText("Listener").assert(noClick)
            toggle.assert(switchRole).assertIsOff().performClick().assertIsOn()
        }
    }

    fun `shared menu icons preserve opted in toggle states and long press labels`() {
        val useGrid = mutableStateOf(false)
        val checked = mutableStateOf(false)
        var longPressCount = 0
        val toggle = StatefulMenuIcon(
            menuState = MenuState(),
            messageId = R.string.sync_action_sync,
            readActive = { checked.value },
            readIcon = { R.drawable.sync },
            readTitle = { R.string.sync_action_sync },
            performAction = { checked.value = !checked.value },
        ).withMenuClick { checked.value = !checked.value }
        val action = object : MenuIcon {
            override val iconId: Int = R.drawable.sync
            @get:Composable
            override val menuIconTitle: String get() = "Sync likes"
            override val menuLongClick: () -> Unit get() = { longPressCount++ }
            @get:Composable
            override val menuLongClickLabel: String get() = "Remove from favorites"
            override fun onShortClick() = Unit
        }
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                if (useGrid.value) {
                    GridMenu.Menu(showDragHandle = false) {
                        item { toggle.GridMenuItem() }
                        item { action.GridMenuItem() }
                    }
                } else {
                    ListMenu.Menu(showDragHandle = false) {
                        toggle.ListMenuItem()
                        action.ListMenuItem()
                    }
                }
            }
        }

        val switch = composeRule.onNodeWithText("Sync")
        val switchRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        val noToggleState = SemanticsMatcher.keyNotDefined(SemanticsProperties.ToggleableState)
        val describesSync = SemanticsMatcher("informational sync long press") {
            it.config.getOrNull(SemanticsActions.OnLongClick)?.label == "Sync"
        }
        val removesFavorites = SemanticsMatcher("Remove from favorites long press label") {
            it.config.getOrNull(SemanticsActions.OnLongClick)?.label == "Remove from favorites"
        }
        for (grid in listOf(false, true)) {
            composeRule.runOnIdle {
                useGrid.value = grid
                checked.value = false
            }
            composeRule.onNodeWithText("Sync likes")
                .assert(noToggleState)
                .assert(removesFavorites)
                .performSemanticsAction(SemanticsActions.OnLongClick)
            switch.assert(switchRole).assert(describesSync).assertIsOff().performClick().assertIsOn()
        }
        assertEquals(2, longPressCount)
    }

    fun `smart shuffle shows checked state and cannot toggle while loading in either menu`() {
        val useGrid = mutableStateOf(false)
        val active = mutableStateOf(false)
        val loading = mutableStateOf(false)
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)
        lateinit var toggle: SmartShuffle
        lateinit var label: String

        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                val action = SmartShuffle(
                    isRecommendationEnabled = { active.value },
                    isRecommendationsLoading = { loading.value },
                    onToggleRecommendation = { active.value = !active.value },
                )
                val title = action.menuIconTitle
                SideEffect {
                    toggle = action
                    label = title
                }
                if (useGrid.value) {
                    GridMenu.Menu(showDragHandle = false) { item { action.GridMenuItem() } }
                } else {
                    ListMenu.Menu(showDragHandle = false) { action.ListMenuItem() }
                }
            }
        }

        val switchRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        for (grid in listOf(false, true)) {
            composeRule.runOnIdle {
                useGrid.value = grid
                active.value = false
                loading.value = false
            }
            val row = composeRule.onNodeWithText(label)
            row.assert(switchRole).assertIsOff().performClick().assertIsOn()
            composeRule.runOnIdle { loading.value = true }
            row.assertIsNotEnabled().assertIsOn()
            composeRule.runOnIdle {
                toggle.onShortClick()
                assertTrue(active.value)
            }
        }
    }

    fun `repeat announces each of its three modes in either menu`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        context.preferences.edit().putString(queueLoopTypeKey, QueueLoopType.Default.name).apply()
        val useGrid = mutableStateOf(false)
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                val repeat = Repeat.init()
                if (useGrid.value) {
                    GridMenu.Menu(showDragHandle = false) { item { repeat.GridMenuItem() } }
                } else {
                    ListMenu.Menu(showDragHandle = false) { repeat.ListMenuItem() }
                }
            }
        }

        fun state(resId: Int) = SemanticsMatcher.expectValue(
            SemanticsProperties.StateDescription,
            context.getString(resId),
        )
        val row = composeRule.onNodeWithText(context.getString(R.string.player_action_repeat))
        mockkObject(Toaster) {
            every { Toaster.s(any<Int>()) } just Runs
            for (grid in listOf(false, true)) {
                composeRule.runOnIdle { useGrid.value = grid }
                row.assert(state(R.string.player_repeat_mode_off)).performClick()
                row.assert(state(R.string.player_repeat_mode_one)).performClick()
                row.assert(state(R.string.player_repeat_mode_all)).performClick()
                row.assert(state(R.string.player_repeat_mode_off))
            }
            // The state description announces each change without a second toast.
            verify(exactly = 0) { Toaster.s(any<Int>()) }
        }
    }

    fun `retained playlist action enables only when a choice is available`() {
        val addAvailable = mutableStateOf(false)
        val importStatus = mutableStateOf(CollectionImportStatus.Unavailable)
        val exportVisible = mutableStateOf(false)
        val exportSupported = mutableStateOf(false)
        val menuState = MenuState()
        var initialAction: MenuIcon? = null

        composeRule.setContent {
            val action = rememberCollectionAddAction(
                sourceId = "collection",
                menuState = menuState,
                canImportCollection = importStatus.value.canOpenImport,
                hasTracks = addAvailable.value,
                openImport = {},
                openPicker = {},
                canExport = exportVisible.value,
                openExport = if (exportSupported.value) ({}) else null,
            )
            SideEffect { if (initialAction == null) initialAction = action }
        }

        fun checkAvailability(expected: Boolean) {
            composeRule.runOnIdle { assertEquals(expected, checkNotNull(initialAction).isEnabled) }
        }
        checkAvailability(false)
        composeRule.runOnIdle { importStatus.value = CollectionImportStatus.Loading }
        checkAvailability(true)
        composeRule.runOnIdle {
            importStatus.value = CollectionImportStatus.Empty
            exportVisible.value = true
        }
        checkAvailability(false)
        composeRule.runOnIdle { exportSupported.value = true }
        checkAvailability(true)
        composeRule.runOnIdle {
            exportVisible.value = false
            addAvailable.value = true
        }
        checkAvailability(true)
        composeRule.runOnIdle { addAvailable.value = false }
        checkAvailability(false)
    }
}
