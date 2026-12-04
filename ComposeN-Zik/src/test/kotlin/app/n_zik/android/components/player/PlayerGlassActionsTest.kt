package app.n_zik.android.components.player

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.enums.FontType
import app.n_zik.android.enums.PlayerActionBarWidth
import app.n_zik.android.enums.MiniPlayerButton
import app.n_zik.android.ui.screens.player.MiniPlayerSlotButton
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.BoundedCornerSize
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf
import app.n_zik.android.R
import app.n_zik.android.LocalDownloadHelper
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.utils.DOWNLOAD_STATE_ABSENT
import app.n_zik.android.utils.getDownloadState
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassAreaMode
import app.n_zik.android.components.glass.GlassContextArea
import app.n_zik.android.components.glass.GlassScope
import app.n_zik.android.components.glass.GlassSettings
import app.n_zik.android.components.glass.LocalGlassBackdrop
import app.n_zik.android.components.glass.LocalGlassContainerBackdrop
import app.n_zik.android.components.glass.GlassQuality
import app.n_zik.android.components.glass.LocalNeutralForegroundTransition
import app.n_zik.android.components.glass.NeutralForegroundDecision
import app.n_zik.android.components.glass.NeutralForegroundTransition
import app.n_zik.android.components.glass.WeightedNeutralDecision
import app.n_zik.android.components.glass.SurfaceForegroundContent
import app.n_zik.android.components.glass.contrastAgainst
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.components.glass.backdrop.Backdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.TimeUnit
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerGlassActionsTest {
    @get:Rule val compose = createComposeRule()
    private val settings = GlassSettings(film = 0f, rim = 0f, blur = 0f,
        vibrancy = 0f, depth = 0f, amount = 0f)

    @Test fun `missing download shows Download and a completed record only applies to its own song`() {
        val request = DownloadRequest.Builder("saved", Uri.parse("https://example.com/saved")).build()
        val completed = Download(request, Download.STATE_COMPLETED, 0L, 0L, 0L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
        val records = MutableStateFlow(mapOf("saved" to completed))
        val helper = mockk<MyDownloadHelper>()
        every { helper.downloads } returns records
        every { helper.getDownload(any()) } answers {
            val id = firstArg<String>()
            records.map { it[id] }
        }
        val track = mutableStateOf("saved")
        var observed = DOWNLOAD_STATE_ABSENT
        compose.setContent {
            CompositionLocalProvider(LocalDownloadHelper provides helper) {
                AppearanceProvider {
                    val state = getDownloadState(track.value)
                    SideEffect { observed = state }
                    PlayerDownloadAction({}, {}, R.drawable.download, Color.White, downloadState = state)
                }
            }
        }
        val context = ApplicationProvider.getApplicationContext<Application>()
        compose.onNodeWithContentDescription(context.getString(R.string.downloads_action_remove)).assertExists()
        compose.runOnIdle { track.value = "missing" }
        val label = context.getString(R.string.downloads_title)
        compose.onNodeWithContentDescription(label).assert(SemanticsMatcher("hold describes the download action") {
            it.config.getOrNull(SemanticsActions.OnLongClick)?.label == label
        })
        compose.runOnIdle { assertEquals(DOWNLOAD_STATE_ABSENT, observed) }
    }

    @Test fun `player controls only start resumable downloads and keep local actions available offline`() {
        for (canCancel in listOf(false, true)) for (online in listOf(false, true)) {
            for (state in listOf(DOWNLOAD_STATE_ABSENT, Download.STATE_STOPPED, Download.STATE_FAILED)) {
                assertEquals(online, playerDownloadActionEnabled(state, online, canCancelActive = canCancel))
            }
            assertTrue(playerDownloadActionEnabled(Download.STATE_COMPLETED, online, canCancelActive = canCancel))
            assertFalse(playerDownloadActionEnabled(Download.STATE_REMOVING, online, canCancelActive = canCancel))
            for (state in listOf(Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_RESTARTING)) {
                assertEquals(canCancel, playerDownloadActionEnabled(state, online, canCancelActive = canCancel))
            }
        }
    }

    @Test fun `offline mode exposes manual downloads only for a cached track or a completed copy`() {
        val absent = DOWNLOAD_STATE_ABSENT
        assertTrue(playerDownloadActionVisible(absent, offlineMode = false, cached = false))
        assertFalse(playerDownloadActionVisible(absent, offlineMode = true, cached = false))
        assertTrue(playerDownloadActionVisible(absent, offlineMode = true, cached = true))
        assertTrue(playerDownloadActionEnabled(absent, online = false, canCancelActive = false, cached = true))
        assertTrue(playerDownloadActionVisible(Download.STATE_COMPLETED, offlineMode = true, cached = false))
        assertTrue(playerDownloadActionEnabled(Download.STATE_COMPLETED, online = false, canCancelActive = false))
        for (state in listOf(Download.STATE_FAILED, Download.STATE_STOPPED, Download.STATE_REMOVING)) {
            assertFalse(playerDownloadActionVisible(state, offlineMode = true, cached = true))
            assertFalse(playerDownloadActionEnabled(state, online = false, canCancelActive = true, cached = true))
        }
    }

    @Test fun `mini player describes removal and disables a queued download`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val records = MutableStateFlow(listOf("saved" to Download.STATE_COMPLETED, "queued" to Download.STATE_QUEUED)
            .associate { (id, state) ->
                val request = DownloadRequest.Builder(id, Uri.parse("https://example.com/$id")).build()
                id to Download(request, state, 0L, 0L, 0L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
            })
        val helper = mockk<MyDownloadHelper>()
        every { helper.downloads } returns records
        every { helper.getDownload(any()) } answers {
            val id = firstArg<String>()
            records.map { it[id] }
        }
        val player = mockk<Player>(relaxed = true)
        val track = mutableStateOf("saved")
        compose.setContent {
            CompositionLocalProvider(LocalDownloadHelper provides helper) {
                AppearanceProvider {
                    MiniPlayerSlotButton(
                        button = MiniPlayerButton.Download, likeState = null,
                        controlsColorTextState = rememberUpdatedState(Color.White), rotationAngle = 0f,
                        onLikeClick = {}, onAudioOutputClick = {}, onShowPlayer = {},
                        mediaItem = MediaItem.Builder().setMediaId(track.value).build(),
                        context = context, player = player, binder = null, effectRotationEnabled = false,
                        isRotated = false, onRotatedChange = {}, pendingAction = null, navController = null,
                        onClosePlayer = {},
                    )
                }
            }
        }
        val removeLabel = context.getString(R.string.downloads_action_remove)
        compose.onNodeWithContentDescription(removeLabel).assert(SemanticsMatcher("hold describes removal") {
            it.config.getOrNull(SemanticsActions.OnLongClick)?.label == removeLabel
        })
        compose.runOnIdle { track.value = "queued" }
        compose.onNodeWithContentDescription(context.getString(R.string.downloads_state_queued)).assertIsNotEnabled()
    }

    @Test fun `download and cancel keep their press targets and expose state information in each player layout`() {
        val layout = mutableStateOf(0)
        val state = mutableStateOf(Download.STATE_FAILED)
        var starts = 0
        var cancels = 0
        compose.setContent {
            AppearanceProvider(RoundedCornerShape(12.dp)) {
                val action = PlayerActionSlot("download") {
                    PlayerDownloadAction(
                        onClick = { starts++ },
                        onCancelButtonClicked = { cancels++ },
                        icon = R.drawable.download,
                        color = Color.White,
                        modifier = Modifier.size(24.dp),
                        downloadState = state.value,
                    )
                }
                if (layout.value == 0) action.content()
                else PlayerActionToolbar(
                    listOf(action),
                    settings = settings.copy(enabled = layout.value == 2),
                )
            }
        }

        val context = ApplicationProvider.getApplicationContext<Application>()
        for (mode in 0..2) {
            compose.runOnIdle { layout.value = mode; state.value = Download.STATE_FAILED }
            val failed = context.getString(R.string.downloads_failed)
            compose.onNodeWithContentDescription(failed)
                .assert(SemanticsMatcher("download hold shows the failed state") {
                    it.config.getOrNull(SemanticsActions.OnLongClick)?.label == failed
                })
                .performTouchInput { click() }
            compose.runOnIdle { state.value = Download.STATE_QUEUED }
            val queued = context.getString(R.string.downloads_state_queued)
            compose.onNodeWithContentDescription(queued)
                .assert(SemanticsMatcher("download hold shows the queued state") {
                    it.config.getOrNull(SemanticsActions.OnLongClick)?.label == queued
                })
                .performTouchInput { click() }
        }
        assertEquals(3, starts)
        assertEquals(3, cancels)
    }

    @Test fun `changing action releases and restores its slot progressively`() {
        val visibility = MutableTransitionState(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Row {
                PlayerChangingAction(visibility, motionAllowed = true) {
                    Box(Modifier.size(40.dp).background(Color.White))
                }
                Box(Modifier.size(24.dp).testTag("neighbor"))
            }
        }
        fun neighborLeft() =
            compose.onNodeWithTag("neighbor").fetchSemanticsNode().boundsInRoot.left

        fun advanceFrames(count: Int) {
            repeat(count) {
                compose.runOnIdle { Snapshot.sendApplyNotifications() }
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
            }
        }

        val expanded = neighborLeft()
        compose.runOnIdle { visibility.targetState = false }
        advanceFrames(6)
        assertEquals("Reserve the slot throughout the outgoing fade", expanded, neighborLeft(), 0f)
        advanceFrames(13)
        val closing = neighborLeft()
        advanceFrames(15)
        val collapsed = neighborLeft()
        assertTrue("Closing: $expanded -> $closing -> $collapsed", closing > collapsed && closing < expanded)

        compose.runOnIdle { visibility.targetState = true }
        advanceFrames(6)
        val opening = neighborLeft()
        advanceFrames(15)
        assertTrue("Opening: $collapsed -> $opening -> $expanded", opening > collapsed && opening < expanded)
        assertEquals(expanded, neighborLeft(), 1f)
    }

    @Test fun `both player bars wait for artwork and animate only the latest available actions together`() {
        val artworkRunning = mutableStateOf(false)
        val target = mutableStateOf(listOf("video", "download"))
        var clicks = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Column {
                for (atTop in listOf(true, false)) {
                    val actions = target.value.map { id ->
                        PlayerActionSlot(id) {
                            Box(Modifier.size(32.dp).background(Color.White)
                                .clickable(enabled = LocalPlayerActionAvailable.current) { clicks++ }
                                .testTag("$atTop.$id"))
                        }
                    }
                    val slots = rememberPlayerActionSlots(actions, artworkRunning.value, atTop)
                    Row(Modifier.background(Color.Black).testTag("row.$atTop")) {
                        slots.forEach { slot -> key(slot.id) { slot.content() } }
                        Box(Modifier.size(16.dp).testTag("end.$atTop"))
                    }
                }
            }
        }

        fun frames(count: Int) = repeat(count) {
            compose.runOnIdle { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        fun width(atTop: Boolean) = compose.onNodeWithTag("end.$atTop").fetchSemanticsNode().boundsInRoot.left
        val initial = width(true)
        compose.onNodeWithTag("true.video").performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, clicks) }
        compose.runOnIdle {
            artworkRunning.value = true
            target.value = listOf("intermediate")
        }
        frames(20)
        assertEquals(initial, width(true), 0f)
        assertEquals(initial, width(false), 0f)
        compose.onNodeWithTag("true.video").assertDoesNotExist()
        compose.onNodeWithTag("false.intermediate").assertDoesNotExist()
        compose.onNodeWithTag("row.true").performTouchInput { click(Offset(4f, 4f)) }
        compose.runOnIdle { assertEquals(1, clicks) }
        compose.runOnIdle { target.value = emptyList() }
        frames(1)
        compose.runOnIdle { artworkRunning.value = false }
        frames(6)
        assertEquals(initial, width(true), 0f)
        assertEquals(initial, width(false), 0f)
        val top = compose.onNodeWithTag("row.true").captureToImage().toPixelMap()
        val bottom = compose.onNodeWithTag("row.false").captureToImage().toPixelMap()
        assertTrue("Both top actions fade in place", top[4, 4].red in 0.01f..0.99f)
        assertEquals(top[4, 4].red, top[(initial / 2).toInt() + 4, 4].red, 0.01f)
        assertEquals("Both bars use the same outgoing fade", top[4, 4].red, bottom[4, 4].red, .01f)
        frames(25)
        assertEquals(0f, width(true), 0f)
        assertEquals(0f, width(false), 0f)
        compose.runOnIdle {
            artworkRunning.value = true
            target.value = listOf("intermediate")
        }
        frames(20)
        assertEquals(0f, width(false), 0f)
        compose.runOnIdle {
            target.value = listOf("video", "download")
            artworkRunning.value = false
        }
        frames(6)
        assertEquals(initial, width(true), 0f)
        assertTrue(width(false) in 1f..<initial)
        val opening = compose.onNodeWithTag("row.false").captureToImage().toPixelMap()
        assertEquals("The bottom row makes room before the icon appears", 0f, opening[4, 4].red, .01f)
        frames(25)
        assertEquals(initial, width(false), 0f)
        compose.onNodeWithTag("false.intermediate").assertDoesNotExist()
    }

    @Test fun `bottom toolbar neighbors travel with the selector width and stop when it settles`() {
        val showSelector = mutableStateOf(false)
        var clicks = 0
        val modes = listOf(false to true, true to true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AppearanceProvider {
                Column(Modifier.width(350.dp)) {
                    for ((glass, evenly) in modes) {
                        val actions = listOf("first", "selector", "neighbor", "menu").mapNotNull { id ->
                            if (id == "selector") {
                                if (showSelector.value) PlayerActionSlot(id, 40.dp, spansTwoCells = true) {
                                    Box(Modifier.size(96.dp, 40.dp))
                                } else null
                            } else PlayerActionSlot(id) {
                                PlayerActionIcon(R.drawable.play, Color.White, { clicks++ },
                                    Modifier.size(24.dp).testTag("neighbor.$glass.$evenly.$id"))
                            }
                        }
                        PlayerActionToolbar(rememberPlayerActionSlots(actions, false, atTop = false),
                            settings = settings.copy(enabled = glass), horizontalInsets = WindowInsets(0.dp), landscape = false)
                    }
                }
            }
        }
        fun centers() = modes.map { (glass, evenly) ->
            compose.onNodeWithTag("neighbor.$glass.$evenly.neighbor", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot.center.x
        }
        fun frame() {
            compose.runOnIdle { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        val initial = centers()
        for (visible in listOf(true, false)) {
            val positions = mutableListOf(centers())
            compose.runOnIdle { showSelector.value = visible }
            repeat(30) {
                frame()
                positions.add(centers())
            }
            for (index in modes.indices) {
                val travel = positions.map { it[index] }
                val distance = kotlin.math.abs(travel.last() - travel.first())
                assertTrue("Neighbor must move in ${modes[index]}: $travel", distance > 5f)
                assertTrue("A gap must not jump a frame in ${modes[index]}: $travel",
                    travel.zipWithNext().all { (from, to) -> kotlin.math.abs(to - from) <= distance * .35f + 1f })
                val settledFrame = if (visible) 16 else 28
                assertEquals("No trailing spring in ${modes[index]}: $travel", travel.last(), travel[settledFrame], 1f)
                if (!visible) assertEquals(initial[index], travel.last(), 1f)
            }
        }
        for ((glass, evenly) in modes) {
            compose.onNodeWithTag("neighbor.$glass.$evenly.neighbor", useUnmergedTree = true).performTouchInput { click() }
        }
        compose.runOnIdle { assertEquals(modes.size, clicks) }
    }

    @Test fun `only a selector on a rendered toolbar receives the toolbar glass plate`() {
        val showCompanion = mutableStateOf(true)
        val useGlass = mutableStateOf(true)
        var selectorBackdrop: Backdrop? = null
        var siblingBackdrop: Backdrop? = null
        compose.setContent {
            AppearanceProvider(RoundedCornerShape(12.dp)) {
                PlayerActionToolbar(
                    actions = buildList {
                        add(PlayerActionSlot("audioVideo", spansTwoCells = true) {
                            val backdrop = LocalPlayerActionToolbarBackdrop.current
                            SideEffect { selectorBackdrop = backdrop }
                            Box(Modifier.size(96.dp, 44.dp))
                        })
                        if (showCompanion.value) add(PlayerActionSlot("menu") {
                            val backdrop = LocalPlayerActionToolbarBackdrop.current
                            SideEffect { siblingBackdrop = backdrop }
                            Box(Modifier.size(24.dp))
                        })
                    },
                    settings = settings.copy(enabled = useGlass.value),
                )
            }
        }
        compose.runOnIdle {
            assertNotNull(selectorBackdrop)
            assertNull(siblingBackdrop)
            showCompanion.value = false
        }
        compose.runOnIdle {
            assertNotNull(selectorBackdrop)
            showCompanion.value = true
            useGlass.value = false
        }
        compose.runOnIdle { assertNull(selectorBackdrop) }
    }

    @Test fun `simultaneous slot exits settle at sparse anchors without jumping`() {
        val ids = mutableStateOf(listOf("first", "outgoing1", "outgoing2", "last"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AppearanceProvider {
                Box(Modifier.width(300.dp)) {
                    val actions = ids.value.map { id ->
                        PlayerActionSlot(id) {
                            PlayerActionIcon(R.drawable.play, Color.White, {},
                                Modifier.size(24.dp).testTag("reflow.$id"))
                        }
                    }
                    PlayerActionToolbar(rememberPlayerActionSlots(actions, false, atTop = false),
                        settings = settings, horizontalInsets = WindowInsets(0.dp), landscape = false,
                        sparseBottomActionsSpacedEvenly = false)
                }
            }
        }
        val first = compose.onNodeWithTag("reflow.first", useUnmergedTree = true)
        val last = compose.onNodeWithTag("reflow.last", useUnmergedTree = true)
        val surface = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val firstCenters = mutableListOf(first.fetchSemanticsNode().boundsInRoot.center.x)
        compose.runOnIdle { ids.value = listOf("first", "last") }
        repeat(50) {
            compose.runOnIdle { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            firstCenters.add(first.fetchSemanticsNode().boundsInRoot.center.x)
        }
        val maxFrameTravel = with(compose.density) { 18.dp.toPx() }
        assertTrue("The retained action must move continuously: $firstCenters",
            firstCenters.zipWithNext().all { (from, to) -> kotlin.math.abs(from - to) <= maxFrameTravel })
        val startAnchor = surface.left + with(compose.density) { (PlayerActionPanelHorizontalInset + 24.dp).toPx() }
        assertEquals(startAnchor, firstCenters.last(), 1f)
        assertEquals(surface.center.x, last.fetchSemanticsNode().boundsInRoot.center.x, 1f)
    }

    @Test fun `even spacing stays continuous when the fourth slot exits`() {
        val showFourthAction = mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AppearanceProvider {
                Box(Modifier.width(360.dp)) {
                    val actions = List(if (showFourthAction.value) 4 else 3) { index ->
                        PlayerActionSlot(index.toString()) {
                            PlayerActionIcon(R.drawable.play, Color.White, {},
                                Modifier.size(24.dp).testTag("even.reflow.$index"))
                        }
                    }
                    PlayerActionToolbar(rememberPlayerActionSlots(actions, false, atTop = false),
                        settings = settings, horizontalInsets = WindowInsets(0.dp), landscape = false)
                }
            }
        }
        val firstAction = compose.onNodeWithTag("even.reflow.0", useUnmergedTree = true)
        val surface = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val centers = mutableListOf(firstAction.fetchSemanticsNode().boundsInRoot.center.x)
        compose.runOnIdle { showFourthAction.value = false }
        repeat(50) {
            compose.runOnIdle { Snapshot.sendApplyNotifications() }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            centers += firstAction.fetchSemanticsNode().boundsInRoot.center.x
        }
        val maxFrameTravel = with(compose.density) { 12.dp.toPx() }
        assertTrue("The first action must move continuously: $centers",
            centers.zipWithNext().all { (from, to) -> kotlin.math.abs(from - to) <= maxFrameTravel })
        compose.onNodeWithTag("even.reflow.3", useUnmergedTree = true).assertDoesNotExist()
        val inset = with(compose.density) { PlayerActionPanelHorizontalInset.toPx() }
        val cell = with(compose.density) { PlayerBottomActionCellHeight.toPx() }
        val gap = (surface.width - 2 * inset - 3 * cell) / 4f
        assertEquals(surface.left + inset + cell / 2f + gap, centers.last(), 1f)
    }

    @Test fun `actual player action glyphs use their own film during a bright cover transition`() {
        val film = mutableStateOf(1f)
        val single = mutableStateOf(false)
        compose.setContent {
            AppearanceProvider(RoundedCornerShape(12.dp)) {
                val scene = rememberCanvasBackdrop { drawRect(Color.White) }
                val decision = NeutralForegroundDecision(Color.White, Color.Black)
                CompositionLocalProvider(LocalGlassContainerBackdrop provides scene,
                    LocalNeutralForegroundTransition provides rememberUpdatedState(NeutralForegroundTransition(
                        listOf(WeightedNeutralDecision(decision, 1f)), decision, 1f))) {
                    SurfaceForegroundContent(Color.White) {
                        Box(Modifier.size(300.dp, 100.dp).background(Color.White)) {
                            val actions = listOf(PlayerActionSlot("play") {
                                PlayerActionIcon(R.drawable.play, Color.Black, {}, Modifier.size(24.dp))
                            }, PlayerActionSlot("download") {
                                PlayerDownloadAction({}, {}, R.drawable.play, Color.Black,
                                    Modifier.size(24.dp), downloadState = Download.STATE_COMPLETED)
                            })
                            PlayerActionToolbar(if (single.value) actions.take(1) else actions,
                                settings = settings.copy(quality = GlassQuality.Performance, film = film.value),
                                nativeBackground = Color.Black, landscape = true)
                        }
                    }
                }
            }
        }
        for (isSingle in listOf(false, true)) for (opacity in listOf(1f, 0f)) {
            compose.runOnIdle { single.value = isSingle; film.value = opacity }
            val plate = if (opacity == 1f) Color.Black else Color.White
            val expectedGlyph = if (opacity == 1f) Color.White else Color.Black
            repeat(if (isSingle) 1 else 2) { index ->
                val pixels = compose.onAllNodes(hasClickAction())[index].captureToImage().toPixelMap()
                val center = buildList {
                    for (y in pixels.height * 2 / 5 until pixels.height * 3 / 5)
                        for (x in pixels.width * 2 / 5 until pixels.width * 3 / 5) add(pixels[x, y])
                }
                val glyph = if (opacity == 1f) center.maxBy { it.luminance() }
                    else center.minBy { it.luminance() }
                assertEquals("single=$isSingle film=$opacity action=$index", expectedGlyph, glyph)
                assertTrue(contrastAgainst(glyph, plate) >= 3f)
            }
        }
    }

    @Test fun `dragging a single lower action moves the full glass plate with Jelly`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AppearanceProvider(RoundedCornerShape(0.dp)) {
                val scene = rememberCanvasBackdrop { drawRect(Color.Red) }
                CompositionLocalProvider(LocalGlassContainerBackdrop provides scene) {
                    Box(Modifier.size(300.dp, 120.dp).background(Color.Black).testTag("single.toolbar.root"),
                        contentAlignment = Alignment.Center) {
                        PlayerActionToolbar(listOf(PlayerActionSlot("only") {
                            PlayerActionIcon(R.drawable.play, Color.Cyan, {}, Modifier.size(24.dp))
                        }), settings = settings.copy(tintStrength = 0f), landscape = true)
                    }
                }
            }
        }
        val root = compose.onNodeWithTag("single.toolbar.root")
        val surface = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
        val original = surface.assertWidthIsEqualTo(276.dp).fetchSemanticsNode().boundsInRoot
        val origin = root.fetchSemanticsNode().boundsInRoot.topLeft
        val x = (original.right - origin.x + with(compose.density) { 1.dp.toPx() }).toInt()
        val y = (original.center.y - origin.y).toInt()
        val insideX = (original.right - origin.x - with(compose.density) { 12.dp.toPx() }).toInt()
        assertTrue(root.captureToImage().toPixelMap()[insideX, y].red > .7f)
        assertEquals(Color.Black, root.captureToImage().toPixelMap()[x, y])
        val action = compose.onAllNodes(hasClickAction())[0]
        action.performTouchInput { down(center); moveTo(center + Offset(100f, 0f), 200) }
        shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(400)
        val held = root.captureToImage().toPixelMap()[x, y]
        assertTrue("Jelly moves the glass at the far edge away from the single action", held.red > .7f)
        action.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1500)
        val released = root.captureToImage().toPixelMap()
        assertTrue(released[insideX, y].red > .7f)
        assertEquals(Color.Black, released[x, y])
    }

    @Test fun `lower toolbar individual clips follow configured ordinary corners in native and Glass`() {
        val radius = mutableStateOf(0.dp)
        val glass = mutableStateOf(false)
        compose.setContent {
            AppearanceProvider(RoundedCornerShape(BoundedCornerSize(radius.value, .15f))) {
                Box(Modifier.size(300.dp, 100.dp).background(Color.Black)) {
                    PlayerActionToolbar(listOf("first", "second").map { id ->
                        PlayerActionSlot(id, nativeHeight = 48.dp) {
                            // Paint the actual action glyph canvas up to its clip, exposing its corners.
                            PlayerActionIcon(R.drawable.play, Color.White, {},
                                Modifier.size(48.dp).background(Color.White).testTag("corner.glyph.$id"))
                        }
                    }, settings = settings.copy(enabled = glass.value), landscape = true)
                }
            }
        }
        for (value in listOf(0.dp, 4.dp, 50.dp)) {
            compose.runOnIdle { radius.value = value; glass.value = false }
            val native = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
            val glyphs = listOf("first", "second").map {
                compose.onNodeWithTag("corner.glyph.$it", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            }
            for (enabled in listOf(false, true)) {
                compose.runOnIdle { glass.value = enabled }
                assertEquals(native, compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot })
                assertEquals(glyphs, listOf("first", "second").map {
                    compose.onNodeWithTag("corner.glyph.$it", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                })
                val pixels = compose.onAllNodes(hasClickAction())[0].captureToImage().toPixelMap()
                val corner = with(compose.density) { 4.dp.roundToPx() }
                assertEquals("Ordinary corners preserve the glyph canvas at radius=$value glass=$enabled",
                    Color.White, pixels[corner, corner])
                assertEquals(Color.White, pixels[pixels.width / 2, pixels.height / 2])
            }
        }
    }
    @Test fun `upper bubbles keep separate forty dp targets and native twenty four dp glyph targets`() {
        val glass = mutableStateOf(true)
        var closes = 0
        var menus = 0
        var home = 0
        compose.setContent {
            AppearanceProvider {
                Row {
                    PlayerTopAction(R.drawable.chevron_down, Color.White, 180f, { closes++ },
                        settings.copy(enabled = glass.value))
                    PlayerTopAction(R.drawable.ellipsis_vertical, Color.White, 180f, { menus++ },
                        settings.copy(enabled = glass.value))
                    PlayerTopAction(R.drawable.ic_launcher_monochrome, Color.White, 0f, { home++ },
                        settings.copy(enabled = glass.value), contentDescription = "Player home")
                }
            }
        }
        for (enabled in listOf(true, false)) {
            compose.runOnIdle { glass.value = enabled }
            compose.onAllNodes(hasClickAction()).assertCountEquals(3)
            for (i in 0..2) compose.onAllNodes(hasClickAction())[i]
                .assertWidthIsEqualTo(40.dp)
                .assertHeightIsEqualTo(40.dp)
                .performTouchInput { click() }
        }
        compose.runOnIdle { assertEquals(2, closes); assertEquals(2, menus); assertEquals(2, home) }
    }

    @Test fun `upper contour mode keeps native target while material modes use bubbles`() {
        val mode = mutableStateOf(GlassAreaMode.Disabled)
        compose.setContent {
            AppearanceProvider {
                PlayerTopAction(R.drawable.chevron_down, Color.White, 0f, {},
                    settings.copy(areaModes = mapOf(GlassArea.ActionButtons to mode.value)))
            }
        }
        GlassAreaMode.entries.forEach { value ->
            compose.runOnIdle { mode.value = value }
            compose.onAllNodes(hasClickAction()).assertCountEquals(1)
            compose.onAllNodes(hasClickAction())[0].assertWidthIsEqualTo(40.dp)
        }
    }

    @Test fun `visible slots update order and sparse rows without empty surfaces`() {
        val order = mutableStateOf(listOf("lyrics", "download", "menu"))
        val clicked = mutableListOf<String>()
        compose.setContent {
            AppearanceProvider {
                Box(Modifier.width(300.dp)) {
                    PlayerActionToolbar(order.value.map { id -> PlayerActionSlot(id) {
                        PlayerActionIcon(R.drawable.play, Color.White, { clicked.add(id) }, Modifier.size(24.dp))
                    } }, Modifier.testTag("toolbar"), settings)
                }
            }
        }
        compose.onAllNodes(hasClickAction()).assertCountEquals(3)
        compose.onAllNodes(hasClickAction())[0].assertWidthIsEqualTo(48.dp).performTouchInput { click() }
        compose.onAllNodes(hasClickAction())[2].performTouchInput { click() }
        compose.runOnIdle { order.value = listOf("menu") }
        compose.onAllNodes(hasClickAction()).assertCountEquals(1)
        compose.onAllNodes(hasClickAction())[0].assertWidthIsEqualTo(56.dp).assertHeightIsEqualTo(56.dp)
            .performTouchInput { click() }
        compose.runOnIdle { order.value = emptyList() }
        compose.onNodeWithTag("toolbar").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("lyrics", "menu", "menu"), clicked) }
    }

    @Test fun `one ordinary action is centered by default`() {
        compose.setContent {
            AppearanceProvider {
                Box(Modifier.width(300.dp)) {
                    PlayerActionToolbar(listOf(PlayerActionSlot("lyrics") {
                        PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.testTag("default.action"))
                    }), settings = settings, horizontalInsets = WindowInsets(0.dp), landscape = false)
                }
            }
        }
        val surface = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
        val action = compose.onNodeWithTag("default.action", useUnmergedTree = true)
        assertEquals(surface.fetchSemanticsNode().boundsInRoot.center.x,
            action.fetchSemanticsNode().boundsInRoot.center.x, 1f)
    }

    @Test fun `spacing changes one to three ordinary actions in reading order and preserves four and the surface`() {
        val count = mutableStateOf(1)
        val direction = mutableStateOf(LayoutDirection.Ltr)
        val evenlySpaced = mutableStateOf(false)
        compose.setContent {
            AppearanceProvider {
                CompositionLocalProvider(LocalLayoutDirection provides direction.value) {
                    Box(Modifier.width(300.dp)) {
                        PlayerActionToolbar(List(count.value) { index ->
                            PlayerActionSlot(index.toString()) {
                                PlayerActionIcon(R.drawable.play, Color.White, {},
                                    Modifier.size(24.dp).testTag("anchor.$index"))
                            }
                        }, settings = settings, horizontalInsets = WindowInsets(0.dp), landscape = false,
                            sparseBottomActionsSpacedEvenly = evenlySpaced.value)
                    }
                }
            }
        }
        val surface = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
        val contentInset = with(compose.density) { PlayerActionPanelHorizontalInset.toPx() }
        val cell = with(compose.density) { 48.dp.toPx() }
        val outerCellInset = contentInset + cell / 2f
        val initialBounds = surface.fetchSemanticsNode().boundsInRoot
        for (layoutDirection in LayoutDirection.entries) for (actionCount in 1..4) for (evenly in listOf(false, true)) {
            compose.runOnIdle {
                direction.value = layoutDirection
                count.value = actionCount
                evenlySpaced.value = evenly
            }
            val bounds = surface.fetchSemanticsNode().boundsInRoot
            assertEquals(initialBounds, bounds)
            val gap = (bounds.width - 2 * contentInset - actionCount * cell) / (actionCount + 1)
            val centers = if (evenly || actionCount == 4) {
                List(actionCount) { index -> bounds.left + outerCellInset + gap * (index + 1) + cell * index }
            } else {
                listOf(bounds.left + outerCellInset, bounds.center.x, bounds.right - outerCellInset).take(actionCount)
            }
            centers.forEachIndexed { index, center ->
                val expected = if (layoutDirection == LayoutDirection.Ltr) center else bounds.left + bounds.right - center
                val action = compose.onNodeWithTag("anchor.$index", useUnmergedTree = true)
                assertEquals(expected, action.fetchSemanticsNode().boundsInRoot.center.x, 1f)
            }
        }
    }

    @Test fun `spacing leaves wide controls and the scrolling layout in place`() {
        val rowWidth = mutableStateOf(350.dp)
        val wide = mutableStateOf(true)
        val evenlySpaced = mutableStateOf(false)
        val scroll = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)
        compose.setContent {
            AppearanceProvider {
                Box(Modifier.width(rowWidth.value)) {
                    val actions = List(3) { index ->
                        val wideControl = wide.value && index == 1
                        PlayerActionSlot(index.toString(), spansTwoCells = wideControl) {
                            if (wideControl) Box(Modifier.size(96.dp, 24.dp).testTag("spacing.$index"))
                            else PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.testTag("spacing.$index"))
                        }
                    }
                    PlayerActionToolbar(actions, settings = settings, horizontalInsets = WindowInsets(0.dp),
                        landscape = true, sparseBottomActionsSpacedEvenly = evenlySpaced.value)
                }
            }
        }

        fun firstBounds() = compose.onNodeWithTag("spacing.0", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot

        compose.onAllNodes(scroll).assertCountEquals(0)
        val wideBounds = firstBounds()
        compose.runOnIdle { evenlySpaced.value = true }
        assertEquals(wideBounds, firstBounds())
        compose.runOnIdle {
            evenlySpaced.value = false
            wide.value = false
            rowWidth.value = 140.dp
        }
        compose.onAllNodes(scroll).assertCountEquals(1)
        val scrolledLayoutBounds = firstBounds()
        compose.runOnIdle { evenlySpaced.value = true }
        compose.onAllNodes(scroll).assertCountEquals(1)
        assertEquals(scrolledLayoutBounds, firstBounds())
        compose.onNodeWithTag("spacing.2", useUnmergedTree = true).performScrollTo()
    }

    @Test fun `group owns one click long click and disabled target per action in both modes`() {
        val glass = mutableStateOf(true)
        var clicks = 0
        var holds = 0
        var disabled = 0
        var queue = 0
        compose.setContent {
            AppearanceProvider {
                Box(Modifier.width(280.dp).clickable { queue++ }) {
                    PlayerActionToolbar(listOf(
                        PlayerActionSlot("lyrics") { PlayerActionIcon(R.drawable.play, Color.White,
                            { clicks++ }, Modifier.size(24.dp), onLongClick = { holds++ }) },
                        PlayerActionSlot("shuffle") { PlayerActionIcon(R.drawable.shuffle, Color.Gray,
                            { disabled++ }, Modifier.size(24.dp), enabled = false) },
                    ), settings = settings.copy(enabled = glass.value))
                }
            }
        }
        for (enabled in listOf(true, false)) {
            compose.runOnIdle { glass.value = enabled }
            // The first click node is the queue parent. Child presses must not reach it.
            compose.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(3)
            compose.onAllNodes(hasClickAction(), useUnmergedTree = true)[1].performTouchInput { click() }
            compose.onAllNodes(hasClickAction(), useUnmergedTree = true)[1].performTouchInput { longClick() }
            compose.onAllNodes(hasClickAction(), useUnmergedTree = true)[2].assertIsNotEnabled()
                .performTouchInput { click() }
        }
        compose.runOnIdle { assertEquals(2, clicks); assertEquals(2, holds); assertEquals(0, disabled); assertEquals(0, queue) }
    }

    @Test fun `glass action drag stays on its button while outside gesture can open queue`() {
        var queueDrags = 0
        compose.setContent {
            AppearanceProvider {
                Box(Modifier.size(200.dp, 100.dp).testTag("queue.drag.surface").pointerInput(Unit) {
                    detectVerticalDragGestures { change, amount ->
                        change.consume()
                        if (amount < 0f) queueDrags++
                    }
                }) {
                    PlayerActionToolbar(listOf("a", "b").map { id -> PlayerActionSlot(id) {
                        PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.size(24.dp))
                    } }, settings = settings)
                }
            }
        }
        compose.onAllNodes(hasClickAction())[0].performTouchInput { swipeUp() }
        compose.runOnIdle { assertEquals(0, queueDrags) }
        compose.onNodeWithTag("queue.drag.surface").performTouchInput {
            swipe(androidx.compose.ui.geometry.Offset(190f, 95f), androidx.compose.ui.geometry.Offset(190f, 65f), 300)
        }
        compose.runOnIdle { assertTrue(queueDrags > 0) }
    }

    @Test @Config(qualifiers = "w600dp-h900dp")
    fun `toolbar scrolls when the audio video selector consumes a second touch cell`() {
        val glass = mutableStateOf(false)
        val width = mutableStateOf(350.dp)
        val video = mutableStateOf(false)
        val preset = mutableStateOf(PlayerActionBarWidth.Medium)
        val scroll = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)
        compose.setContent { AppearanceProvider {
            Box(Modifier.width(width.value)) {
                val actions = List(5) { index ->
                    val double = index == 2 && video.value
                    PlayerActionSlot(index.toString(), spansTwoCells = double) {
                        if (double) Box(Modifier.size(96.dp, 24.dp))
                        else PlayerActionIcon(R.drawable.play, Color.White, {})
                    }
                } + PlayerActionSlot("menu") {
                    PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.testTag("overflow.menu"))
                }
                PlayerActionToolbar(actions, settings = settings.copy(enabled = glass.value),
                    horizontalInsets = WindowInsets(0.dp), landscape = true, widthPreset = preset.value)
            }
        } }
        for (glassEnabled in listOf(false, true)) {
            compose.runOnIdle { glass.value = glassEnabled; width.value = 350.dp; video.value = false }
            compose.onAllNodes(scroll).assertCountEquals(0)
            compose.runOnIdle { video.value = true }
            compose.onAllNodes(scroll).assertCountEquals(1)
            compose.onNodeWithTag("player.actionToolbar.row", useUnmergedTree = true)
                .assertHeightIsEqualTo(56.dp)
            compose.onNodeWithTag("overflow.menu", useUnmergedTree = true).performScrollTo()
            compose.runOnIdle { width.value = 420.dp }
            compose.onAllNodes(scroll).assertCountEquals(0)
            compose.runOnIdle { width.value = 350.dp; video.value = false; preset.value = PlayerActionBarWidth.Small }
            compose.onAllNodes(scroll).assertCountEquals(1)
            compose.onNodeWithTag("overflow.menu", useUnmergedTree = true).performScrollTo()
            compose.runOnIdle { preset.value = PlayerActionBarWidth.Medium }
            compose.onAllNodes(scroll).assertCountEquals(0)
        }
    }

    @Test @Config(qualifiers = "w600dp-h900dp")
    fun `lower action canvas includes the space beside native glyphs in both modes`() {
        val glass = mutableStateOf(false)
        val clicked = IntArray(6)
        compose.setContent { AppearanceProvider {
            Box(Modifier.size(360.dp, 82.dp), contentAlignment = Alignment.Center) {
                PlayerActionToolbar(List(6) { index -> PlayerActionSlot("action.$index") {
                    PlayerActionIcon(R.drawable.play, Color.White, { clicked[index]++ },
                        Modifier.size(24.dp).testTag("canvas.glyph.$index"))
                } }, settings = settings.copy(enabled = glass.value), landscape = true)
            }
        } }
        var baseline: List<androidx.compose.ui.geometry.Rect>? = null
        for (enabled in listOf(false, true)) {
            compose.runOnIdle { glass.value = enabled }
            val glyphs = (0..5).map { compose.onNodeWithTag("canvas.glyph.$it", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot }
            if (baseline == null) baseline = glyphs else assertEquals("Glyph bounds stay native", baseline, glyphs)
            compose.onAllNodes(hasClickAction()).assertCountEquals(6)
            val surface = compose.onNodeWithTag(if (enabled) "player.actionToolbar.material" else "player.actionToolbar.native",
                useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            for (index in 0..5) {
                val target = compose.onAllNodes(hasClickAction())[index]
                    .assertHeightIsEqualTo(48.dp)
                val bounds = target.fetchSemanticsNode().boundsInRoot
                assertTrue("Every action canvas stays within the toolbar's side margins glass=$enabled index=$index surface=$surface bounds=$bounds",
                    bounds.left >= surface.left - 1f && bounds.right <= surface.right + 1f)
                assertTrue("The capsule contains its full canvas glass=$enabled index=$index surface=$surface bounds=$bounds",
                    bounds.top >= surface.top - 1f && bounds.bottom <= surface.bottom + 1f)
                val availableWidth = minOf(with(compose.density) { 48.dp.toPx() },
                    if (index > 0) glyphs[index].center.x - glyphs[index - 1].center.x else Float.POSITIVE_INFINITY,
                    if (index < glyphs.lastIndex) glyphs[index + 1].center.x - glyphs[index].center.x else Float.POSITIVE_INFINITY)
                assertEquals("Canvas fills available space without overlapping its neighbor", availableWidth, bounds.width, 1f)
                assertEquals(glyphs[index].center.x, bounds.center.x, .5f)
                assertTrue("Canvas extends beyond the original glyph", bounds.left < glyphs[index].left)
                target.performTouchInput { click(androidx.compose.ui.geometry.Offset(2f, center.y)) }
                target.performTouchInput { click(androidx.compose.ui.geometry.Offset(center.x, 2f)) }
            }
        }
        compose.runOnIdle { clicked.forEach { assertEquals("Exactly one action owns both sides of each expanded canvas", 4, it) } }
    }

    @Test fun `queue tap feedback keeps each toolbar button clickable in both modes`() {
        val glass = mutableStateOf(false)
        val interaction = MutableInteractionSource()
        var opens = 0
        var buttonClicks = 0
        compose.setContent { AppearanceProvider {
            Box(Modifier.size(300.dp, 100.dp).background(Color.Black)
                .playerActionQueueTap(true, interaction) { opens++ }.testTag("queue.canvas"),
                contentAlignment = Alignment.Center) {
                PlayerActionToolbar(listOf("lyrics", "menu").map { id -> PlayerActionSlot(id) {
                    PlayerActionIcon(R.drawable.play, Color.White, { buttonClicks++ },
                        Modifier.size(24.dp).testTag("queue.button.$id"))
                } }, settings = settings.copy(enabled = glass.value), landscape = true, queueTapInteraction = interaction)
            }
        } }
        for (enabled in listOf(false, true)) {
            compose.runOnIdle { glass.value = enabled }
            compose.onNodeWithTag("queue.button.lyrics", useUnmergedTree = true).performTouchInput { click() }
            compose.onNodeWithTag("queue.button.menu", useUnmergedTree = true).performTouchInput { click() }
            val host = compose.onNodeWithTag("queue.canvas")
            val before = host.captureToImage().toPixelMap()
            host.performTouchInput { down(androidx.compose.ui.geometry.Offset(center.x, 2f)) }
            compose.mainClock.advanceTimeBy(200)
            val pressed = host.captureToImage().toPixelMap()
            for (x in 0 until before.width) for (y in 0 until minOf(10, before.height))
                assertEquals("Empty-space press paints no full-width queue indication glass=$enabled", before[x, y], pressed[x, y])
            host.performTouchInput { up() }
        }
        compose.runOnIdle {
            assertEquals(2, opens)
            assertEquals(4, buttonClicks)
        }
    }

    @Test fun `download queues and active progress cancel once while completed icon invokes download`() {
        val state = mutableStateOf(Download.STATE_QUEUED)
        val glass = mutableStateOf(true)
        var downloads = 0
        var cancellations = 0
        compose.setContent {
            AppearanceProvider {
                PlayerActionToolbar(listOf(PlayerActionSlot("download") {
                    PlayerDownloadAction({ downloads++ }, { cancellations++ }, R.drawable.download,
                        Color.White, Modifier.size(24.dp), downloadState = state.value)
                }), settings = settings.copy(enabled = glass.value))
            }
        }
        for (enabled in listOf(true, false)) {
            compose.runOnIdle { glass.value = enabled }
            for (value in listOf(Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_RESTARTING,
                Download.STATE_COMPLETED)) {
                compose.runOnIdle { state.value = value }
                compose.onAllNodes(hasClickAction()).assertCountEquals(1)
                compose.onAllNodes(hasClickAction())[0].performTouchInput { click() }
            }
        }
        compose.runOnIdle { assertEquals(2, downloads); assertEquals(6, cancellations) }
    }

    @Test @Config(qualifiers = "w800dp-h1200dp")
    fun `both fifty six dp toolbars preserve glyphs distribution and safe margins`() {
        val glass = mutableStateOf(false)
        val width = mutableStateOf(360.dp)
        val count = mutableStateOf(6)
        val nextSongs = mutableStateOf(false)
        val downloadState = mutableStateOf(Download.STATE_COMPLETED)
        val safeInsets = mutableStateOf(WindowInsets(0.dp))
        compose.setContent {
            AppearanceProvider {
                val currentSettings = settings.copy(enabled = glass.value)
                val layout = rememberPlayerActionToolbarLayout(currentSettings)
                Column(Modifier.requiredWidth(width.value)) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Row(Modifier.padding(safeInsets.value.asPaddingValues())
                            .fillMaxWidth(PlayerControlsWidthFraction).height(40.dp).testTag("top.row")) {}
                    }
                    Column(Modifier.fillMaxWidth()
                        .height(layout.hostHeight(if (nextSongs.value) 90.dp else 50.dp))
                        .testTag("geometry.host"), verticalArrangement = Arrangement.SpaceAround) {
                        if (nextSongs.value) Box(Modifier.fillMaxWidth().height(50.dp).testTag("next.preview"))
                        PlayerActionToolbar(List(count.value) { index -> PlayerActionSlot(
                            if (index == 5) "arrow" else index.toString(), nativeHeight = if (index == 1) 20.dp else 24.dp,
                        ) {
                            if (index == 2) PlayerDownloadAction({}, {}, R.drawable.download, Color.White,
                                Modifier.size(24.dp).testTag("glyph.$index"), downloadState = downloadState.value)
                            else PlayerActionIcon(R.drawable.play, Color.White, {},
                                Modifier.size(if (index == 1) 20.dp else 24.dp).testTag("glyph.$index"))
                        } }, Modifier.testTag("geometry"), currentSettings, layout,
                            horizontalInsets = safeInsets.value, landscape = false)
                    }
                }
            }
        }
        for (viewport in listOf(400.dp, 720.dp))
            for (actionCount in listOf(1, 6)) for (state in listOf(Download.STATE_COMPLETED, Download.STATE_QUEUED))
            for (showNext in listOf(false, true)) for (inset in listOf(false, true)) {
            compose.runOnIdle {
                width.value = viewport; count.value = actionCount
                downloadState.value = state; nextSongs.value = showNext; glass.value = false
                safeInsets.value = if (inset) WindowInsets(left = 20.dp, right = 30.dp) else WindowInsets(0.dp)
            }
            val native = (0 until actionCount).map { compose.onNodeWithTag("glyph.$it", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot }
            compose.onNodeWithTag("player.actionToolbar.native", useUnmergedTree = true)
                .assertHeightIsEqualTo(56.dp)
            val preview = if (showNext) compose.onNodeWithTag("next.preview").fetchSemanticsNode().boundsInRoot else null
            compose.onNodeWithTag("geometry.host").assertHeightIsEqualTo(if (showNext) 122.dp else 82.dp)
            compose.runOnIdle { glass.value = true }
            val decorated = (0 until actionCount).map { compose.onNodeWithTag("glyph.$it", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot }
            val top = compose.onNodeWithTag("top.row").fetchSemanticsNode().boundsInRoot
            val host = compose.onNodeWithTag("geometry.host").fetchSemanticsNode().boundsInRoot
            val materialNode = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
            val material = materialNode.assertHeightIsEqualTo(56.dp).fetchSemanticsNode().boundsInRoot
            compose.onNodeWithTag("geometry.host").assertHeightIsEqualTo(if (showNext) 122.dp else 82.dp)
            assertEquals(top.left, material.left, .5f)
            assertEquals(top.right, material.right, .5f)
            val actualRow = compose.onNodeWithTag("player.actionToolbar.row", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            val rowLeft = actualRow.left
            val rowRight = actualRow.right
            val slots = List(actionCount) { index -> compose.onNodeWithTag("player.actionSlot.$index", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot }
            val context = "viewport=$viewport count=$actionCount state=$state preview=$showNext " +
                "inset=$inset row=$actualRow canvas=$material slots=$slots"
            assertEquals("Both modes keep the glyphs aligned $context", native, decorated)
            if (actionCount > 1) {
                slots.zipWithNext().forEach { (left, right) ->
                    assertTrue("Configured action order and nonoverlapping slots are retained $context", left.right <= right.left + 1f)
                }
                assertTrue("SpaceEvenly leaves space at both row ends $context",
                    slots.first().left > rowLeft && slots.last().right < rowRight)
            }
            compose.onAllNodes(hasClickAction()).assertCountEquals(actionCount)
            val targets = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
            targets.forEach { target ->
                assertTrue("Full interaction canvas stays inside the capsule $context target=$target",
                    target.left >= material.left - 1f && target.right <= material.right + 1f &&
                        target.top >= material.top - 1f && target.bottom <= material.bottom + 1f)
            }
            targets.zipWithNext().forEach { (left, right) ->
                assertTrue("Adjacent interaction canvases do not overlap $context", left.right <= right.left + 1f)
            }
            if (showNext) assertEquals(preview, compose.onNodeWithTag("next.preview").fetchSemanticsNode().boundsInRoot)
            assertTrue("material top fits enlarged container", material.top >= host.top - .5f)
            assertTrue("material bottom fits enlarged container", material.bottom <= host.bottom + .5f)
        }
    }

    @Test fun `landscape panels consume safe insets once and retain twelve dp margins`() {
        val width = mutableStateOf(720.dp)
        val glass = mutableStateOf(true)
        val safeInsets = WindowInsets(left = 20.dp, right = 30.dp)
        compose.setContent {
            AppearanceProvider {
                Row(Modifier.requiredWidth(width.value).windowInsetsPadding(safeInsets)) {
                    Box(Modifier.weight(1f).height(82.dp))
                    Box(Modifier.weight(1f).height(82.dp).testTag("landscape.panel")) {
                        PlayerActionToolbar(List(3) { index -> PlayerActionSlot(index.toString()) {
                            PlayerActionIcon(R.drawable.play, Color.White, {},
                                Modifier.size(24.dp).testTag("landscape.glyph.$index"))
                        } }, settings = settings.copy(enabled = glass.value),
                            horizontalInsets = safeInsets, landscape = true)
                    }
                }
            }
        }
        for (viewport in listOf(440.dp, 720.dp)) {
            compose.runOnIdle { width.value = viewport; glass.value = false }
            val original = (0..2).map { compose.onNodeWithTag("landscape.glyph.$it", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot }
            compose.runOnIdle { glass.value = true }
            val panel = compose.onNodeWithTag("landscape.panel").fetchSemanticsNode().boundsInRoot
            val material = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
                .assertHeightIsEqualTo(56.dp).fetchSemanticsNode().boundsInRoot
            val margin = with(compose.density) { 12.dp.toPx() }
            assertEquals(panel.left + margin, material.left, .5f)
            assertEquals(panel.right - margin, material.right, .5f)
            original.forEachIndexed { index, before ->
                val after = compose.onNodeWithTag("landscape.glyph.$index", useUnmergedTree = true)
                    .fetchSemanticsNode().boundsInRoot
                assertEquals("native panel action center", before.center.x, after.center.x, .5f)
                assertEquals(before.width, after.width, .5f)
            }
        }
    }

    @Test fun `host height uses exact twenty dp slots for both presentations and has no empty increment`() {
        val layout = PlayerActionToolbarLayout()
        assertEquals(82.dp, layout.hostHeight(50.dp))
        layout.reconcile(listOf(PlayerActionSlot("equalizer", 20.dp) {}))
        assertEquals(86.dp, layout.hostHeight(50.dp))
        layout.configure(settings)
        assertEquals(86.dp, layout.hostHeight(50.dp))
        layout.reconcile(emptyList())
        assertEquals(50.dp, layout.hostHeight(50.dp))
    }

    @Test fun `scoped disabled and master off restore native padding through mode and visibility toggles`() {
        val mode = mutableStateOf(GlassAreaMode.Disabled)
        val master = mutableStateOf(true)
        val visible = mutableStateOf(true)
        val next = mutableStateOf(false)
        compose.setContent {
            AppearanceProvider {
                val configured = settings.copy(enabled = master.value,
                    areaModes = mapOf(GlassArea.ActionButtons to GlassAreaMode.GlassAndContour),
                    contextModes = mapOf(GlassContextArea(GlassScope.PlayerActions, GlassArea.ActionButtons) to mode.value))
                val layout = rememberPlayerActionToolbarLayout(configured)
                Column(Modifier.width(300.dp).height(layout.hostHeight(if (next.value) 90.dp else 50.dp))
                    .testTag("padding.host"), verticalArrangement = Arrangement.SpaceAround) {
                    if (next.value) Box(Modifier.height(40.dp))
                    PlayerActionToolbar(if (visible.value) listOf(PlayerActionSlot("action") {
                        PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.size(24.dp).testTag("padding.glyph"))
                    }) else emptyList(), settings = configured, layout = layout)
                }
            }
        }
        for (upcoming in listOf(false, true)) for (enabled in listOf(true, false, true)) {
            for (treatment in GlassAreaMode.entries + GlassAreaMode.Disabled) {
                compose.runOnIdle { next.value = upcoming; master.value = enabled; mode.value = treatment }
                compose.onNodeWithTag("padding.host").assertHeightIsEqualTo(
                    (if (upcoming) 90.dp else 50.dp) + 32.dp)
                compose.onNodeWithTag(if (enabled && treatment.hasMaterial) "player.actionToolbar.material"
                    else "player.actionToolbar.native", useUnmergedTree = true)
                    .assertHeightIsEqualTo(56.dp)
                compose.onNodeWithTag("padding.glyph", useUnmergedTree = true).assertHeightIsEqualTo(24.dp)
            }
        }
        compose.runOnIdle { mode.value = GlassAreaMode.GlassAndContour; visible.value = false }
        compose.onNodeWithTag("padding.host").assertHeightIsEqualTo(90.dp)
        compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun `top and lower materials reflect changing background only sources`() {
        val background = mutableStateOf(Color.Red)
        compose.setContent {
            val scene = rememberCanvasBackdrop { drawRect(background.value) }
            AppearanceProvider {
                CompositionLocalProvider(LocalGlassBackdrop provides scene, LocalGlassContainerBackdrop provides scene) {
                    Column {
                        Box(Modifier.testTag("top")) { PlayerTopAction(R.drawable.chevron_down, Color.White, 0f, {}, settings) }
                        PlayerActionToolbar(listOf("a", "menu").map { id -> PlayerActionSlot(id) {
                            PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.size(24.dp))
                        } }, Modifier.testTag("bottom"), settings)
                    }
                }
            }
        }
        fun assertSamples(expected: Color) {
            for (tag in listOf("top", "bottom")) {
                val pixels = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
                val x = pixels.width / 2
                val actual = pixels[x, pixels.height / 8]
                assertEquals(expected.red, actual.red, .08f)
                assertEquals(expected.blue, actual.blue, .08f)
            }
        }
        assertSamples(Color.Red)
        compose.runOnIdle { background.value = Color.Blue }
        assertSamples(Color.Blue)
    }

    @Composable private fun AppearanceProvider(shape: Shape = RoundedCornerShape(16.dp),
        content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalAppearance provides Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        ), content = content)
    }
    @Test fun `queue swipe respects changes while tap remains available`() {
        val swipeEnabled = mutableStateOf(false)
        var taps = 0
        var swipes = 0
        compose.setContent {
            Box(Modifier.size(160.dp)
                .playerActionQueueTap(enabled = true) { taps++ }
                .playerActionQueueSwipe(swipeEnabled.value) { swipes++ }
                .testTag("queue-gestures"),
            )
        }
        val panel = compose.onNodeWithTag("queue-gestures")
        panel.performTouchInput { swipeUp() }
        compose.runOnIdle {
            assertEquals(0, taps)
            assertEquals(0, swipes)
            swipeEnabled.value = true
        }
        panel.performTouchInput { swipeUp() }
        compose.runOnIdle {
            assertEquals(0, taps)
            assertEquals(1, swipes)
            swipes = 0
            swipeEnabled.value = false
        }
        panel.performTouchInput { swipeUp() }
        panel.performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, taps)
            assertEquals(0, swipes)
        }
    }

}
