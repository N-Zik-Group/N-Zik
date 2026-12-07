package app.n_zik.android.components.player

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.media3.common.Player
import app.n_zik.android.enums.FontType
import app.n_zik.android.enums.PlayerPlayButtonType
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf
import app.n_zik.android.utils.preferences
import app.n_zik.android.components.glass.glassEnabledKey
import app.n_zik.android.components.glass.GlassSettings
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.LocalPlayerSheetState
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.n_zik.android.utils.PlayerTrackLinks
import app.n_zik.android.ui.screens.player.PlayerSheetState
import app.n_zik.android.enums.PlayerType
import app.n_zik.android.enums.PlayerInfoType
import app.n_zik.android.enums.PlayerTimelineSize
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.extensions.audiobar.utils.WaveformExtractor
import app.n_zik.android.extensions.audiobar.utils.WaveformResult
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import android.content.SharedPreferences

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal class PlayerPortraitControlsScenarios(
    private val compose: ComposeContentTestRule,
    private val player: Player,
    private val binder: PlayerServiceModern.Binder,
    private val preferences: SharedPreferences,
) {

    @OptIn(androidx.compose.animation.ExperimentalAnimationApi::class, androidx.compose.ui.text.ExperimentalTextApi::class)
    fun verifyPortraitBudget(swappedPreset: Boolean) {
        val glass = mutableStateOf(false)
        val viewportHeight = mutableStateOf(700.dp)
        val headerHeight = mutableStateOf(44.dp)
        val nextTrack = mutableStateOf(false)
        val playerType = mutableStateOf(PlayerType.Essential)
        var minimumControlsHeight = 0
        val sheet = mockk<PlayerSheetState>(relaxed = true)
        every { sheet.progress } returns 1f
        val nav = mockk<androidx.navigation.NavController>(relaxed = true)
        val media = MediaItem.Builder().setMediaId("budget-parity")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Panel title").setArtist("Panel artist").build()).build()
        compose.setContent { AppearanceProvider {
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
                                    Box(Modifier.recordNaturalPlayerHeight { minimumControlsHeight = it }
                                        .testTag("parity.controls")) {
                                        app.n_zik.android.ui.screens.player.Controls(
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
                                            PlayerActionIcon(app.n_zik.android.R.drawable.play, Color.White, {}, Modifier.size(24.dp).testTag("parity.lower.$id"))
                                        } }, settings = GlassSettings(enabled = glass.value), layout = toolbarLayout,
                                            landscape = false)
                                    }
                            })
                        }
                    })
            }
        } }
        fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val heights = if (swappedPreset) listOf(800.dp, 900.dp) else listOf(700.dp, 800.dp, 900.dp)
        val infoTypes = if (swappedPreset) listOf(PlayerInfoType.Modern) else PlayerInfoType.entries
        val playerTypes = if (swappedPreset) listOf(PlayerType.Essential) else PlayerType.entries
        val naturalTimelineOffsets = mutableMapOf<Boolean, Float>()
        val naturalBottomGaps = mutableMapOf<Boolean, Float>()
        for (height in heights) for (info in infoTypes)
            for (type in playerTypes) {
                val native = mutableMapOf<String, androidx.compose.ui.geometry.Rect>()
                var nativeInformationTop = 0f
                for (enabled in listOf(false, true, false)) {
                    compose.runOnIdle {
                        viewportHeight.value = height
                        headerHeight.value = if (height == 700.dp) 64.dp else 44.dp
                        nextTrack.value = !swappedPreset && height == 900.dp
                        playerType.value = type
                        glass.value = enabled
                        preferences.edit().putBoolean(glassEnabledKey, enabled)
                            .putString(app.n_zik.android.utils.playerTypeKey, type.name)
                            .putString(app.n_zik.android.utils.playerInfoTypeKey, info.name)
                            .putBoolean(app.n_zik.android.utils.playerSwapControlsWithTimelineKey, swappedPreset)
                            .apply {
                                if (swappedPreset) {
                                    putString(app.n_zik.android.utils.playerControlsTypeKey,
                                        app.n_zik.android.enums.PlayerControlsType.Essential.name)
                                    putString(app.n_zik.android.utils.playerTimelineSizeKey, PlayerTimelineSize.Expanded.name)
                                    putString(app.n_zik.android.utils.playerTimelineTypeKey,
                                        app.n_zik.android.enums.PlayerTimelineType.Default.name)
                                    putString(app.n_zik.android.utils.playerPlayButtonTypeKey, PlayerPlayButtonType.Disabled.name)
                                    putBoolean(app.n_zik.android.utils.playerInfoShowIconsKey, false)
                                }
                            }.commit()
                        Snapshot.sendApplyNotifications()
                    }
                    if (swappedPreset || native.isEmpty()) {
                        compose.mainClock.autoAdvance = true
                        compose.waitForIdle()
                        compose.mainClock.autoAdvance = false
                    } else {
                        compose.mainClock.advanceTimeByFrame()
                        compose.waitForIdle()
                    }
                    val context = "height=$height info=$info player=$type glass=$enabled"
                    val available = bounds("parity.viewport").bottom - bounds("parity.header").bottom
                    val toolbarHeight = with(compose.density) { (if (enabled) 82.dp else 50.dp).toPx() }
                    val nextHeight = if (nextTrack.value) with(compose.density) { 48.dp.toPx() } else 0f
                    assertTrue("Natural controls measurement must contain real content $context", minimumControlsHeight > 0)
                    val minimumLower = minimumControlsHeight + toolbarHeight + nextHeight
                    val expectedArtwork = minOf(bounds("parity.viewport").width, (available - minimumLower).coerceAtLeast(0f))
                    val surplus = (available - expectedArtwork - minimumLower).coerceAtLeast(0f)
                    val gap = minOf(with(compose.density) {
                        (if (enabled && type == PlayerType.Essential) 8.dp else 0.dp).toPx()
                    }, surplus)
                    val informationTop = bounds("parity.header").bottom + expectedArtwork + gap
                    if (native.isEmpty()) nativeInformationTop = informationTop
                    assertEquals("100 percent artwork takes all room left after the measured minimum $context",
                        expectedArtwork, bounds("parity.artwork").height, 1f)
                    val cover = bounds("parity.cover")
                    assertEquals("A constrained cover stays square $context", expectedArtwork, cover.width, 1f)
                    assertEquals("A constrained cover uses its whole slot $context", expectedArtwork, cover.height, 1f)
                    assertEquals("Only surplus space may fund the Glass separation $context", informationTop,
                        bounds("parity.controls").top, 1f)
                    if (swappedPreset) {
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
                        continue
                    }
                    if (expectedArtwork < bounds("parity.viewport").width - 1f)
                        assertEquals("Shrunk artwork leaves no arbitrary flexible control whitespace $context",
                            minimumControlsHeight.toFloat(), bounds("parity.controls").height, 1f)
                    for (tag in listOf("parity.header", "parity.toolbar",
                        "player.informationRegion.info", "player.informationRegion.timeline", "player.timeline.duration")) {
                        val actual = bounds(tag)
                        val original = native.putIfAbsent(tag, actual)
                        if (original != null) {
                            val expected = when {
                                tag == "parity.toolbar" && enabled -> androidx.compose.ui.geometry.Rect(original.left,
                                    original.top - with(compose.density) { 32.dp.toPx() }, original.right, original.bottom)
                                tag.startsWith("player.") -> original.translate(0f, informationTop - nativeInformationTop)
                                else -> original
                            }
                            assertEquals("Measured artwork budget and exact Glass gap retain the internal grouping $tag $context", expected, actual)
                        }
                    }
                    assertEquals("The native 50dp action host gains exactly 32dp for Glass $context",
                        with(compose.density) { (if (enabled) 82.dp else 50.dp).toPx() }, bounds("parity.toolbar").height, .5f)
                    assertEquals("The visible lower row restores native padding when Glass is disabled $context",
                        with(compose.density) { (if (enabled) 56.dp else 24.dp).toPx() },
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
                compose.mainClock.autoAdvance = true
            }
    }

    @OptIn(androidx.compose.animation.ExperimentalAnimationApi::class, androidx.compose.ui.text.ExperimentalTextApi::class)
    fun `expanded Essential cover lyrics and AudioWaves retain original artwork metadata and lower action grouping`() {
        val glass = mutableStateOf(false)
        val expanded = mutableStateOf(true)
        var minimumControlsHeight = 0
        val sheet = mockk<PlayerSheetState>(relaxed = true)
        every { sheet.progress } returns 1f
        val nav = mockk<androidx.navigation.NavController>(relaxed = true)
        val media = MediaItem.Builder().setMediaId("expanded-essential")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Panel title").setArtist("Panel artist").build()).build()
        val cache = mockk<Cache>(relaxed = true)
        every { binder.downloadCache } returns cache
        every { binder.cache } returns cache
        every { binder.service.currentSongStateDownload } returns MutableStateFlow(Download.STATE_STOPPED)
        mockkObject(WaveformExtractor)
        coEvery { WaveformExtractor.getOrExtractWaveform(any(), any(), any()) } returns
            WaveformResult.Success(List(150) { 50 })
        preferences.edit().putString(app.n_zik.android.utils.playerTypeKey, PlayerType.Essential.name)
            .putString(app.n_zik.android.utils.playerInfoTypeKey, PlayerInfoType.Modern.name)
            .putString(app.n_zik.android.utils.playerControlsTypeKey,
                app.n_zik.android.enums.PlayerControlsType.Modern.name)
            .putString(app.n_zik.android.utils.playerTimelineTypeKey,
                app.n_zik.android.enums.PlayerTimelineType.AudioWaves.name)
            .putString(app.n_zik.android.utils.playerTimelineSizeKey, PlayerTimelineSize.Biggest.name)
            .putBoolean(app.n_zik.android.utils.showlyricsthumbnailKey, true)
            .putBoolean(app.n_zik.android.utils.showthumbnailKey, true)
            .putBoolean(app.n_zik.android.utils.playerSwapControlsWithTimelineKey, false).commit()
        compose.setContent { AppearanceProvider {
            val configuration = Configuration(LocalConfiguration.current).apply {
                orientation = Configuration.ORIENTATION_PORTRAIT
                screenWidthDp = 448
                screenHeightDp = 997
            }
            CompositionLocalProvider(LocalConfiguration provides configuration, LocalPlayerServiceBinder provides binder,
                LocalPlayerSheetState provides sheet,
                LocalPlayerTransportGeometry provides remember { PlayerTransportGeometry() }) {
                val weighted = playerPortraitUsesWeightedInformation(expanded.value, false, PlayerType.Essential,
                    carousel = false, lyricsOnCover = true)
                val prioritizeArtwork = playerPortraitPrioritizesArtwork(true, PlayerType.Essential)
                PlayerGlassBudgetLayout(enabled = false, prioritizeArtwork = prioritizeArtwork,
                    informationGap = playerPortraitInformationGap(), modifier = Modifier.size(448.dp, 997.dp)
                    .playerTransportGeometryHost().testTag("exact.viewport"),
                    header = { Box(Modifier.fillMaxWidth().height(73.dp).testTag("exact.header")) },
                    artwork = {
                        val slot = if (expanded.value) Modifier.weight(1f) else Modifier.height(448.dp)
                        Box(slot.fillMaxWidth().testTag("exact.artworkSlot"), contentAlignment = Alignment.Center) {
                            Box(Modifier.fillMaxWidth(.95f).aspectRatio(1f).testTag("exact.artwork"))
                        }
                    }, information = {
                        PlayerInformationGlassBlock {
                            PlayerPortraitInformationLayout(artworkPrioritized = prioritizeArtwork,
                                weightedControls = weighted, above = { Spacer(Modifier.height(10.dp)) }, controls = {
                                    Box(Modifier.recordNaturalPlayerHeight { minimumControlsHeight = it }
                                        .testTag("exact.controls")) {
                                        app.n_zik.android.ui.screens.player.Controls(
                                            navController = nav, onCollapse = {}, onBlurScaleChange = {},
                                            expandedplayer = expanded.value, titleExpanded = true, timelineExpanded = true,
                                            controlsExpanded = true, isShowingLyrics = false, mediaItem = media, links = PlayerTrackLinks(null, emptyList()),
                                            shouldBePlaying = false, isBuffering = false, position = { 2_000L }, duration = { 246_000L },
                                            dynamicColorPalette = DefaultDarkColorPalette,
                                            modifier = Modifier.padding(vertical = 4.dp).fillMaxWidth())
                                    }
                                }, below = {
                                    val toolbarLayout = rememberPlayerActionToolbarLayout(GlassSettings(enabled = glass.value))
                                    Column(Modifier.fillMaxWidth().requiredHeight(toolbarLayout.hostHeight(50.dp))
                                        .testTag("exact.actions"), verticalArrangement = Arrangement.SpaceAround) {
                                        PlayerActionToolbar(listOf("lyrics", "menu").map { id -> PlayerActionSlot(id) {
                                            PlayerActionIcon(app.n_zik.android.R.drawable.play, Color.White, {}, Modifier.size(24.dp).testTag("exact.lower.$id"))
                                        } }, settings = GlassSettings(enabled = glass.value), layout = toolbarLayout, landscape = false)
                                    }
                            })
                        }
                    })
            }
        } }
        fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        for (isExpanded in listOf(true, false, true)) {
            compose.runOnIdle { expanded.value = isExpanded }
            val native = mutableMapOf<String, androidx.compose.ui.geometry.Rect>()
            var nativeInformationTop = 0f
            for (enabled in listOf(false, true, false)) {
                compose.runOnIdle {
                    glass.value = enabled
                    preferences.edit().putBoolean(glassEnabledKey, enabled).commit()
                    Snapshot.sendApplyNotifications()
                }
                val context = "expanded=$isExpanded glass=$enabled"
                val viewport = bounds("exact.viewport")
                val artwork = bounds("exact.artwork")
                val metadata = bounds("player.informationRegion.info")
                val timeline = bounds("player.informationRegion.timeline")
                val transport = bounds("player.transport.row")
                val actions = bounds("exact.actions")
                val aboveHeight = with(compose.density) { 10.dp.toPx() }
                val toolbarHeight = with(compose.density) { (if (enabled) 82.dp else 50.dp).toPx() }
                val available = viewport.bottom - bounds("exact.header").bottom
                assertTrue("Natural controls measurement must contain real content $context", minimumControlsHeight > 0)
                val minimumLower = minimumControlsHeight + aboveHeight + toolbarHeight
                val expectedArtwork = minOf(viewport.width, (available - minimumLower).coerceAtLeast(0f))
                val surplus = (available - expectedArtwork - minimumLower).coerceAtLeast(0f)
                val gap = minOf(with(compose.density) { (if (enabled) 8.dp else 0.dp).toPx() }, surplus)
                val informationTop = bounds("exact.header").bottom + expectedArtwork + gap + aboveHeight
                if (native.isEmpty()) nativeInformationTop = informationTop
                assertEquals("Artwork retains priority over flexible control whitespace $context", expectedArtwork,
                    bounds("exact.artworkSlot").height, 1f)
                assertEquals("Only the exact surplus-funded Glass gap separates the groups $context", informationTop,
                    bounds("exact.controls").top, 1f)
                assertTrue("Metadata retains its measured content $context", metadata.height > 0f)
                assertTrue("Timeline retains its measured content $context", timeline.height > 0f)
                assertTrue("Transport retains its measured content $context", transport.height > 0f)
                assertTrue("Original large square cover remains visible $context artwork=$artwork",
                    artwork.width >= viewport.width * .9f && artwork.height >= viewport.width * .9f)
                assertEquals("Artwork keeps its aspect ratio $context", artwork.width, artwork.height, 1f)
                assertTrue("Artwork owns a real slot instead of overdrawing a collapsed slot $context",
                    bounds("exact.artworkSlot").height >= artwork.height - 1f)
                assertTrue("Artwork stays below the header $context", artwork.top >= bounds("exact.header").bottom - 1f)
                assertTrue("Metadata follows the cover $context", metadata.top >= artwork.bottom - 1f)
                assertTrue("Metadata keeps the original cover grouping $context artwork=$artwork metadata=$metadata",
                    metadata.top - artwork.bottom <= with(compose.density) { 48.dp.toPx() })
                assertTrue("Timeline follows metadata $context", timeline.top >= metadata.bottom - 1f)
                assertTrue("Controls stay below time labels $context", transport.top >= bounds("player.timeline.duration").bottom - 1f)
                val visibleToolbar = bounds(if (enabled) "player.actionToolbar.material" else "exact.lower.lyrics")
                assertTrue("Transport clears visible lower actions $context transport=$transport actions=$actions",
                    transport.bottom <= visibleToolbar.top + 1f)
                val duration = bounds("player.timeline.duration")
                val reference = if (enabled) bounds("player.informationBlock.surface").bottom else duration.center.y
                val clearance = if (enabled) reference else duration.bottom
                val desired = (reference + visibleToolbar.top - transport.height) / 2f
                val expected = if (visibleToolbar.top - transport.height >= clearance)
                    desired.coerceIn(clearance, visibleToolbar.top - transport.height) else visibleToolbar.top - transport.height
                assertEquals("Transport centers against the actual visible lower neighbor $context",
                    expected, transport.top, 2f)
                assertTrue("Actions remain inside the viewport $context", actions.bottom <= viewport.bottom + 1f)
                for (tag in listOf("exact.artwork", "player.informationRegion.info", "player.informationRegion.timeline", "exact.actions")) {
                    val actual = bounds(tag)
                    val baseline = native.putIfAbsent(tag, actual)
                    if (baseline != null) {
                        val expected = when {
                            tag == "exact.actions" && enabled -> androidx.compose.ui.geometry.Rect(baseline.left,
                                baseline.top - with(compose.density) { 32.dp.toPx() }, baseline.right, baseline.bottom)
                            tag.startsWith("player.") -> baseline.translate(0f, informationTop - nativeInformationTop)
                            else -> baseline
                        }
                        assertEquals("Measured artwork budget and exact Glass gap retain the internal grouping $tag $context", expected, actual)
                    }
                }
                assertEquals("Expanded layout restores the native action host when disabled $context",
                    with(compose.density) { (if (enabled) 82.dp else 50.dp).toPx() }, actions.height, .5f)
            }
        }
    }

    @OptIn(androidx.compose.animation.ExperimentalAnimationApi::class, androidx.compose.ui.text.ExperimentalTextApi::class)
    fun `compact portrait respects timeline order and lyrics visibility in both themes`() {
        val lyrics = mutableStateOf(false)
        val showTimeline = mutableStateOf(true)
        val showControls = mutableStateOf(true)
        val nav = mockk<androidx.navigation.NavController>(relaxed = true)
        val media = MediaItem.Builder().setMediaId("compact-swap")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Panel title").setArtist("Panel artist").build()).build()
        preferences.edit().putBoolean(app.n_zik.android.utils.showlyricsthumbnailKey, false)
            .putString(app.n_zik.android.utils.playerTimelineTypeKey,
                app.n_zik.android.enums.PlayerTimelineType.Default.name).commit()
        compose.setContent { AppearanceProvider {
            CompositionLocalProvider(LocalPlayerServiceBinder provides binder,
                LocalPlayerTransportGeometry provides remember { PlayerTransportGeometry() }) {
                Box(Modifier.size(360.dp, 420.dp).playerTransportGeometryHost()) {
                    app.n_zik.android.ui.screens.player.Controls(
                        navController = nav, onCollapse = {}, onBlurScaleChange = {},
                        expandedplayer = !lyrics.value, titleExpanded = true, timelineExpanded = showTimeline.value,
                        controlsExpanded = showControls.value, isShowingLyrics = lyrics.value, mediaItem = media, links = PlayerTrackLinks(null, emptyList()),
                        shouldBePlaying = false, isBuffering = false, position = { 30_000L }, duration = { 120_000L },
                        dynamicColorPalette = DefaultDarkColorPalette,
                    )
                }
            }
        } }
        val timeline = compose.onNodeWithTag("player.informationRegion.timeline", useUnmergedTree = true)
        val controls = compose.onNodeWithTag("player.transport.row", useUnmergedTree = true)
        val surface = compose.onNodeWithTag("player.informationBlock.surface", useUnmergedTree = true)
        for (glass in listOf(false, true)) {
            for (showingLyrics in listOf(false, true)) {
                for (swapped in listOf(false, true)) {
                    compose.runOnIdle {
                        lyrics.value = showingLyrics
                        showTimeline.value = true
                        showControls.value = true
                        preferences.edit().putBoolean(glassEnabledKey, glass)
                            .putBoolean(app.n_zik.android.utils.playerSwapControlsWithTimelineKey, swapped).commit()
                    }
                    if (glass) surface.assertExists() else surface.assertDoesNotExist()
                    val track = timeline.fetchSemanticsNode().boundsInRoot
                    val buttons = controls.fetchSemanticsNode().boundsInRoot
                    assertTrue("Compact order glass=$glass lyrics=$showingLyrics swapped=$swapped track=$track buttons=$buttons",
                        if (swapped) buttons.bottom <= track.top + 1f else track.bottom <= buttons.top + 1f)
                    if (showingLyrics) {
                        compose.runOnIdle { showTimeline.value = false }
                        timeline.assertDoesNotExist()
                        controls.assertExists()
                        compose.runOnIdle { showTimeline.value = true; showControls.value = false }
                        timeline.assertExists()
                        controls.assertDoesNotExist()
                    }
                }
            }
        }
    }

    private fun Modifier.recordNaturalPlayerHeight(onHeight: (Int) -> Unit): Modifier = layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        if (!constraints.hasBoundedHeight) onHeight(child.height)
        layout(child.width, child.height) { child.placeRelative(0, 0) }
    }

    @Composable fun AppearanceProvider(content: @Composable () -> Unit) {
        val shape = RoundedCornerShape(16.dp)
        CompositionLocalProvider(LocalAppearance provides Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        ), content = content)
    }
}
