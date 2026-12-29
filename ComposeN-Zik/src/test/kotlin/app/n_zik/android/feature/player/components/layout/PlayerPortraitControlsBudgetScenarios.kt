package app.n_zik.android.feature.player.components.layout

import android.content.SharedPreferences
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.LocalPlayerSheetState
import app.n_zik.android.R
import app.n_zik.android.core.media.PlayerTrackLinks
import app.n_zik.android.data.settings.playerControlsTypeKey
import app.n_zik.android.data.settings.playerInfoShowIconsKey
import app.n_zik.android.data.settings.playerInfoTypeKey
import app.n_zik.android.data.settings.playerPlayButtonTypeKey
import app.n_zik.android.data.settings.playerSwapControlsWithTimelineKey
import app.n_zik.android.data.settings.playerTimelineSizeKey
import app.n_zik.android.data.settings.playerTimelineTypeKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.feature.player.components.actions.PlayerActionIcon
import app.n_zik.android.feature.player.components.actions.PlayerActionSlot
import app.n_zik.android.feature.player.components.actions.PlayerActionToolbar
import app.n_zik.android.feature.player.components.actions.rememberPlayerActionToolbarLayout
import app.n_zik.android.feature.player.components.controls.LocalPlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.PlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.playerTransportGeometryHost
import app.n_zik.android.feature.player.components.information.PlayerInformationGlassBlock
import app.n_zik.android.feature.player.components.queue.PlayerWhatsNextGlassSurface
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.feature.player.options.PlayerControlsType
import app.n_zik.android.feature.player.options.PlayerInfoType
import app.n_zik.android.feature.player.options.PlayerPlayButtonType
import app.n_zik.android.feature.player.options.PlayerTimelineSize
import app.n_zik.android.feature.player.options.PlayerTimelineType
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.screen.controls.Controls
import app.n_zik.android.playback.services.PlayerServiceModern

@AndroidOptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalTextApi::class)
internal class PlayerPortraitControlsBudgetScenarios(
    private val compose: ComposeContentTestRule,
    private val binder: PlayerServiceModern.Binder,
    private val preferences: SharedPreferences,
    private val controls: PlayerPortraitControlsScenarios,
) {

    fun verifyPortraitBudget(swappedPreset: Boolean) {
        val glass = mutableStateOf(false)
        val viewportHeight = mutableStateOf(700.dp)
        val headerHeight = mutableStateOf(44.dp)
        val nextTrack = mutableStateOf(false)
        val playerType = mutableStateOf(PlayerType.Essential)
        var minimumControlsHeight = 0
        setPortraitContent(glass, viewportHeight, headerHeight, nextTrack, playerType) { minimumControlsHeight = it }
        val heights = if (swappedPreset) listOf(800.dp, 900.dp) else listOf(700.dp, 800.dp, 900.dp)
        val infoTypes = if (swappedPreset) listOf(PlayerInfoType.Modern) else PlayerInfoType.entries
        val playerTypes = if (swappedPreset) listOf(PlayerType.Essential) else PlayerType.entries
        val naturalTimelineOffsets = mutableMapOf<Boolean, Float>()
        val naturalBottomGaps = mutableMapOf<Boolean, Float>()
        for (height in heights) for (info in infoTypes)
            for (type in playerTypes) {
                val native = mutableMapOf<String, Rect>()
                var nativeInformationTop = 0f
                for (enabled in listOf(false, true, false)) {
                    compose.runOnIdle {
                        viewportHeight.value = height
                        headerHeight.value = if (height == 700.dp) 64.dp else 44.dp
                        nextTrack.value = !swappedPreset && height == 900.dp
                        playerType.value = type
                        glass.value = enabled
                        applyBudgetPreferences(enabled, type, info, swappedPreset)
                        Snapshot.sendApplyNotifications()
                    }
                    awaitBudgetFrame(swappedPreset, native)
                    val context = "height=$height info=$info player=$type glass=$enabled"
                    val (expectedArtwork, surplus, informationTop) = measuredArtworkBudget(
                        nextTrack, minimumControlsHeight, context, enabled, type,
                    )
                    if (native.isEmpty()) nativeInformationTop = informationTop
                    assertEquals("100 percent artwork takes all room left after the measured minimum $context",
                        expectedArtwork, bounds("parity.artwork").height, 1f)
                    val cover = bounds("parity.cover")
                    assertEquals("A constrained cover stays square $context", expectedArtwork, cover.width, 1f)
                    assertEquals("A constrained cover uses its whole slot $context", expectedArtwork, cover.height, 1f)
                    assertEquals("Only surplus space may fund the Glass separation $context", informationTop,
                        bounds("parity.controls").top, 1f)
                    if (swappedPreset) {
                        assertSwappedGaps(
                            surplus, informationTop, enabled, naturalTimelineOffsets,
                            naturalBottomGaps,
                        )
                        continue
                    }
                    if (expectedArtwork < bounds("parity.viewport").width - 1f)
                        assertEquals("Shrunk artwork leaves no arbitrary flexible control whitespace $context",
                            minimumControlsHeight.toFloat(), bounds("parity.controls").height, 1f)
                    assertBaselineOffsets(native, informationTop, nativeInformationTop, context)
                    assertToolbarAndMetadata(context, enabled)
                    assertReflowFrames(nextTrack, enabled, context)
                    assertSettledPosition(nextTrack, enabled, context)
                }
                compose.mainClock.autoAdvance = true
            }
    }

    private data class ArtworkBudget(val expectedArtwork: Float, val surplus: Float, val informationTop: Float)

    private fun measuredArtworkBudget(
        nextTrack: MutableState<Boolean>,
        minimumControlsHeight: Int,
        context: String,
        enabled: Boolean,
        type: PlayerType,
    ): ArtworkBudget {
        val available = bounds("parity.viewport").bottom - bounds("parity.header").bottom
        val toolbarHeight = with(compose.density) { 82.dp.toPx() }
        val nextHeight = if (nextTrack.value) with(compose.density) { 48.dp.toPx() } else 0f
        assertTrue("Natural controls measurement must contain real content $context", minimumControlsHeight > 0)
        val minimumLower = minimumControlsHeight + toolbarHeight + nextHeight
        val expectedArtwork = minOf(bounds("parity.viewport").width, (available - minimumLower).coerceAtLeast(0f))
        val surplus = (available - expectedArtwork - minimumLower).coerceAtLeast(0f)
        val gap = minOf(with(compose.density) {
            (if (enabled && type == PlayerType.Essential) 8.dp else 0.dp).toPx()
        }, surplus)
        val informationTop = bounds("parity.header").bottom + expectedArtwork + gap
        return ArtworkBudget(expectedArtwork, surplus, informationTop)
    }
    private fun setPortraitContent(
        glass: MutableState<Boolean>,
        viewportHeight: MutableState<Dp>,
        headerHeight: MutableState<Dp>,
        nextTrack: MutableState<Boolean>,
        playerType: MutableState<PlayerType>,
        onHeight: (Int) -> Unit,
    ) {
        val sheet = mockk<PlayerSheetState>(relaxed = true)
        every { sheet.progress } returns 1f
        val nav = mockk<NavController>(relaxed = true)
        val media = MediaItem.Builder().setMediaId("budget-parity")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Panel title").setArtist("Panel artist").build()).build()
        compose.setContent { controls.AppearanceProvider {
            CompositionLocalProvider(LocalPlayerServiceBinder provides binder, LocalPlayerSheetState provides sheet,
                LocalPlayerTransportGeometry provides remember { PlayerTransportGeometry() }) {
                val prioritizeArtwork = playerPortraitPrioritizesArtwork(true, playerType.value)
                val weightedControls = playerPortraitUsesWeightedInformation(false, false, playerType.value,
                    carousel = false, lyricsOnCover = false)
                PlayerGlassBudgetLayout(
                    enabled = false,
                    prioritizeArtwork = prioritizeArtwork,
                    expandInformation = weightedControls,
                    informationGap = playerPortraitInformationGap(),
                    modifier = Modifier.size(360.dp, viewportHeight.value).playerTransportGeometryHost().testTag("parity.viewport"),
                    header = { Box(Modifier.fillMaxWidth().height(headerHeight.value).testTag("parity.header")) },
                    artwork = {
                        val artworkSlot = if (360.dp <= viewportHeight.value / 2)
                            Modifier.height(360.dp) else Modifier.weight(1f)
                        BoxWithConstraints(artworkSlot.fillMaxWidth().testTag("parity.artwork"),
                            contentAlignment = Alignment.Center) {
                            Box(Modifier.size(minOf(maxWidth, maxHeight)).testTag("parity.cover"))
                        }
                    },
                    information = {
                        PlayerInformationGlassBlock {
                            PlayerPortraitInformationLayout(artworkPrioritized = prioritizeArtwork,
                                weightedControls = weightedControls, above = {}, controls = {
                                    Box(Modifier.recordNaturalPlayerHeight { onHeight(it) }
                                        .testTag("parity.controls")) {
                                        Controls(
                                            navController = nav, onCollapse = {}, onBlurScaleChange = {},
                                            expandedplayer = false, titleExpanded = false, timelineExpanded = false,
                                            controlsExpanded = false, isShowingLyrics = false, mediaItem = media, links = PlayerTrackLinks(null, emptyList()),
                                            shouldBePlaying = false, isBuffering = false, position = { 30_000L }, duration = { 120_000L },
                                            dynamicColorPalette = DefaultDarkColorPalette,
                                            modifier = Modifier.padding(vertical = 4.dp).fillMaxWidth())
                                    }
                                }, below = {
                                    if (nextTrack.value) PlayerWhatsNextGlassSurface(Color.Transparent,
                                        settings = GlassSettings(enabled = glass.value), landscape = false) { surface ->
                                        Box(Modifier.fillMaxWidth().height(48.dp)) {
                                            Box(surface.matchParentSize().testTag("parity.next"))
                                        }
                                    }
                                    val toolbarLayout = rememberPlayerActionToolbarLayout(GlassSettings(enabled = glass.value))
                                    Column(Modifier.fillMaxWidth().requiredHeight(toolbarLayout.hostHeight(50.dp))
                                        .testTag("parity.toolbar"), verticalArrangement = Arrangement.SpaceAround) {
                                        PlayerActionToolbar(listOf("lyrics", "menu").map { id -> PlayerActionSlot(id) {
                                            PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.size(24.dp).testTag("parity.lower.$id"))
                                        } }, settings = GlassSettings(enabled = glass.value), layout = toolbarLayout,
                                            landscape = false)
                                    }
                            })
                        }
                    })
            }
        } }
    }

    private fun applyBudgetPreferences(
        enabled: Boolean,
        type: PlayerType,
        info: PlayerInfoType,
        swappedPreset: Boolean,
    ) {
        preferences.edit().putBoolean(glassEnabledKey, enabled)
            .putString(playerTypeKey, type.name)
            .putString(playerInfoTypeKey, info.name)
            .putBoolean(playerSwapControlsWithTimelineKey, swappedPreset)
            .apply {
                if (swappedPreset) {
                    putString(playerControlsTypeKey,
                        PlayerControlsType.Essential.name)
                    putString(playerTimelineSizeKey, PlayerTimelineSize.Expanded.name)
                    putString(playerTimelineTypeKey,
                        PlayerTimelineType.Default.name)
                    putString(playerPlayButtonTypeKey, PlayerPlayButtonType.Disabled.name)
                    putBoolean(playerInfoShowIconsKey, false)
                }
            }.commit()
    }

    private fun awaitBudgetFrame(
        swappedPreset: Boolean,
        native: MutableMap<String, Rect>,
    ) {
        if (swappedPreset || native.isEmpty()) {
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
        } else {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
    }

    private fun assertSwappedGaps(
        surplus: Float,
        informationTop: Float,
        enabled: Boolean,
        naturalTimelineOffsets: MutableMap<Boolean, Float>,
        naturalBottomGaps: MutableMap<Boolean, Float>,
    ) {
        assertTrue("The square cover leaves extra height for both weighted gaps", surplus > 0f)
        val timeline = bounds("player.informationRegion.timeline")
        val transport = bounds("player.transport.row")
        val offset = timeline.top - informationTop - surplus * (0.5f / 0.9f)
        naturalTimelineOffsets.putIfAbsent(enabled, offset)?.let {
            assertEquals("The gap above the timeline receives five ninths of the surplus", it, offset, 2f)
        }
        val bottomGap = bounds("parity.toolbar").top - timeline.bottom - surplus * (0.4f / 0.9f)
        naturalBottomGaps.putIfAbsent(enabled, bottomGap)?.let {
            assertEquals("The gap below the timeline receives four ninths of the surplus", it, bottomGap, 2f)
        }
        val metadata = bounds("player.informationRegion.info")
        val track = bounds("player.seekBar.track")
        val padding = with(compose.density) { if (enabled) 10.dp.toPx() else 0f }
        val centeredTop = (metadata.bottom + track.center.y - transport.height) / 2f
        assertEquals("Buttons balance the metadata and progress track in either theme",
            centeredTop.coerceIn(metadata.bottom + padding, timeline.top - padding - transport.height),
            transport.top, 2f)
    }

    private fun assertBaselineOffsets(
        native: MutableMap<String, Rect>,
        informationTop: Float,
        nativeInformationTop: Float,
        context: String,
    ) {
        for (tag in listOf("parity.header", "parity.toolbar",
            "player.informationRegion.info", "player.informationRegion.timeline", "player.timeline.duration")) {
            val actual = bounds(tag)
            val original = native.putIfAbsent(tag, actual)
            if (original != null) {
                val expected = when {
                    tag.startsWith("player.") -> original.translate(0f, informationTop - nativeInformationTop)
                    else -> original
                }
                assertEquals("Measured artwork budget and exact Glass gap retain the internal grouping $tag $context", expected, actual)
            }
        }
    }

    private fun assertToolbarAndMetadata(
        context: String,
        enabled: Boolean,
    ) {
        assertEquals("Both materials reserve the 50dp action host plus 32dp for the taller toolbar $context",
            with(compose.density) { 82.dp.toPx() }, bounds("parity.toolbar").height, .5f)
        assertEquals("Both action rows preserve the 56dp toolbar height $context",
            with(compose.density) { 56.dp.toPx() },
            bounds(if (enabled) "player.actionToolbar.material" else "player.actionToolbar.native").height, .5f)
        val metadata = bounds("player.informationRegion.info")
        val artwork = bounds("parity.artwork")
        assertTrue("Metadata retains its measured content $context", metadata.height > 0f)
        assertTrue("Timeline retains its measured content $context", bounds("player.informationRegion.timeline").height > 0f)
        assertTrue("Artwork remains below the header $context", artwork.top >= bounds("parity.header").bottom - 1f)
        assertTrue("Metadata follows artwork $context", metadata.top >= artwork.bottom - 1f)
        val transport = bounds("player.transport.row")
        assertTrue("Transport retains its measured content $context", transport.height > 0f)
        assertTrue("Transport never piles into the title $context", transport.top >= metadata.bottom - 1f)
        val visibleToolbar = bounds(if (enabled) "player.actionToolbar.material" else "parity.lower.lyrics")
        assertTrue("Transport stays above visible lower actions $context transport=$transport toolbar=$visibleToolbar",
            transport.bottom <= visibleToolbar.top + 1f)
    }

    private fun assertReflowFrames(
        nextTrack: MutableState<Boolean>,
        enabled: Boolean,
        context: String,
    ) {
        repeat(20) { frame ->
            compose.mainClock.advanceTimeByFrame()
            val movingTransport = bounds("player.transport.row")
            val movingLower = if (nextTrack.value) bounds("player.whatsNext.surface").top
                else bounds(if (enabled) "player.actionToolbar.material" else "parity.lower.lyrics").top
            assertTrue("Transport stays above lower actions during reflow frame=$frame $context",
                movingTransport.bottom <= movingLower + 1f)
            assertTrue("Transport stays below metadata during reflow frame=$frame $context",
                movingTransport.top >= bounds("player.informationRegion.info").bottom - 1f)
        }
    }

    private fun assertSettledPosition(
        nextTrack: MutableState<Boolean>,
        enabled: Boolean,
        context: String,
    ) {
        compose.mainClock.advanceTimeBy(1_000L)
        val settledTransport = bounds("player.transport.row")
        val settledToolbar = bounds(if (enabled) "player.actionToolbar.material" else "parity.lower.lyrics")
        val lower = if (nextTrack.value) bounds("player.whatsNext.surface").top else settledToolbar.top
        val duration = bounds("player.timeline.duration")
        val reference = if (enabled) bounds("player.informationBlock.surface").bottom else duration.center.y
        val clearance = if (enabled) reference else duration.bottom
        val desired = (reference + lower - settledTransport.height) / 2f
        val expected = if (lower - settledTransport.height >= clearance)
            desired.coerceIn(clearance, lower - settledTransport.height) else lower - settledTransport.height
        assertEquals("Transport balances its real visible neighbors within the available minimum $context",
            expected, settledTransport.top, 2f)
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

}

internal fun Modifier.recordNaturalPlayerHeight(onHeight: (Int) -> Unit): Modifier = layout { measurable, constraints ->
    val child = measurable.measure(constraints)
    if (!constraints.hasBoundedHeight) onHeight(child.height)
    layout(child.width, child.height) { child.placeRelative(0, 0) }
}
