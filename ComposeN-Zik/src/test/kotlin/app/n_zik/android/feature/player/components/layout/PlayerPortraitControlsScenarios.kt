package app.n_zik.android.feature.player.components.layout

import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.LocalPlayerSheetState
import app.n_zik.android.R
import app.n_zik.android.core.media.PlayerTrackLinks
import app.n_zik.android.data.settings.playerControlsTypeKey
import app.n_zik.android.data.settings.playerInfoTypeKey
import app.n_zik.android.data.settings.playerSwapControlsWithTimelineKey
import app.n_zik.android.data.settings.playerTimelineSizeKey
import app.n_zik.android.data.settings.playerTimelineTypeKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.feature.player.components.actions.PlayerActionIcon
import app.n_zik.android.feature.player.components.actions.PlayerActionSlot
import app.n_zik.android.feature.player.components.actions.PlayerActionToolbar
import app.n_zik.android.feature.player.components.actions.rememberPlayerActionToolbarLayout
import app.n_zik.android.feature.player.components.controls.LocalPlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.PlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.playerTransportGeometryHost
import app.n_zik.android.feature.player.components.information.PlayerInformationGlassBlock
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.feature.player.options.PlayerControlsType
import app.n_zik.android.feature.player.options.PlayerInfoType
import app.n_zik.android.feature.player.options.PlayerTimelineSize
import app.n_zik.android.feature.player.options.PlayerTimelineType
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.screen.controls.Controls
import app.n_zik.android.integration.audiobar.waveform.WaveformExtractor
import app.n_zik.android.integration.audiobar.waveform.WaveformResult
import app.n_zik.android.playback.services.PlayerServiceModern

@AndroidOptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class)
internal class PlayerPortraitControlsScenarios(
    private val compose: ComposeContentTestRule,
    private val binder: PlayerServiceModern.Binder,
    private val preferences: SharedPreferences,
) {

    private val playerPortraitControlsBudgetScenarios by lazy {
        PlayerPortraitControlsBudgetScenarios(compose, binder, preferences, this)
    }

    @OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
    fun verifyPortraitBudget(swappedPreset: Boolean) =
        playerPortraitControlsBudgetScenarios.verifyPortraitBudget(swappedPreset)

    @OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
    fun `expanded Essential cover lyrics and AudioWaves retain original artwork metadata and lower action grouping`() {
        val glass = mutableStateOf(false)
        val expanded = mutableStateOf(true)
        var minimumControlsHeight = 0
        val sheet = mockk<PlayerSheetState>(relaxed = true)
        every { sheet.progress } returns 1f
        val nav = mockk<NavController>(relaxed = true)
        val media = MediaItem.Builder().setMediaId("expanded-essential")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Panel title").setArtist("Panel artist").build()).build()
        val cache = mockk<Cache>(relaxed = true)
        every { binder.downloadCache } returns cache
        every { binder.cache } returns cache
        every { binder.service.currentSongStateDownload } returns MutableStateFlow(Download.STATE_STOPPED)
        mockkObject(WaveformExtractor)
        coEvery { WaveformExtractor.getOrExtractWaveform(any(), any(), any()) } returns
            WaveformResult.Success(List(150) { 50 })
        preferences.edit().putString(playerTypeKey, PlayerType.Essential.name)
            .putString(playerInfoTypeKey, PlayerInfoType.Modern.name)
            .putString(playerControlsTypeKey,
                PlayerControlsType.Modern.name)
            .putString(playerTimelineTypeKey,
                PlayerTimelineType.AudioWaves.name)
            .putString(playerTimelineSizeKey, PlayerTimelineSize.Biggest.name)
            .putBoolean(showlyricsthumbnailKey, true)
            .putBoolean(showthumbnailKey, true)
            .putBoolean(playerSwapControlsWithTimelineKey, false).commit()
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
                                        Controls(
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
                                            PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.size(24.dp).testTag("exact.lower.$id"))
                                        } }, settings = GlassSettings(enabled = glass.value), layout = toolbarLayout, landscape = false)
                                    }
                            })
                        }
                    })
            }
        } }
        for (isExpanded in listOf(true, false, true)) {
            compose.runOnIdle { expanded.value = isExpanded }
            val native = mutableMapOf<String, Rect>()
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
                val toolbarHeight = with(compose.density) { 82.dp.toPx() }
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
                assertCoverGrouping(context, metadata, timeline, transport, artwork, viewport)
                assertLowerNeighbors(enabled, context, transport, actions, viewport)
                assertNativeOffsets(native, informationTop, nativeInformationTop, context)
                assertEquals("Both materials reserve the 50dp action host plus 32dp for the taller toolbar $context",
                    with(compose.density) { 82.dp.toPx() }, actions.height, .5f)
            }
        }
    }

    @OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
    fun `compact portrait respects timeline order and lyrics visibility in both themes`() {
        val lyrics = mutableStateOf(false)
        val showTimeline = mutableStateOf(true)
        val showControls = mutableStateOf(true)
        val nav = mockk<NavController>(relaxed = true)
        val media = MediaItem.Builder().setMediaId("compact-swap")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Panel title").setArtist("Panel artist").build()).build()
        preferences.edit().putBoolean(showlyricsthumbnailKey, false)
            .putString(playerTimelineTypeKey,
                PlayerTimelineType.Default.name).commit()
        compose.setContent { AppearanceProvider {
            CompositionLocalProvider(LocalPlayerServiceBinder provides binder,
                LocalPlayerTransportGeometry provides remember { PlayerTransportGeometry() }) {
                Box(Modifier.size(360.dp, 420.dp).playerTransportGeometryHost()) {
                    Controls(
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
                            .putBoolean(playerSwapControlsWithTimelineKey, swapped).commit()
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

    @Composable fun AppearanceProvider(content: @Composable () -> Unit) {
        val shape = RoundedCornerShape(16.dp)
        CompositionLocalProvider(LocalAppearance provides Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = shape, uiRoundnessShape = shape, artistThumbnailShape = shape,
        ), content = content)
    }

    private fun assertCoverGrouping(
        context: String,
        metadata: Rect,
        timeline: Rect,
        transport: Rect,
        artwork: Rect,
        viewport: Rect,
    ) {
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
    }

    private fun assertLowerNeighbors(
        enabled: Boolean,
        context: String,
        transport: Rect,
        actions: Rect,
        viewport: Rect,
    ) {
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
    }

    private fun assertNativeOffsets(
        native: MutableMap<String, Rect>,
        informationTop: Float,
        nativeInformationTop: Float,
        context: String,
    ) {
        for (tag in listOf("exact.artwork", "player.informationRegion.info", "player.informationRegion.timeline", "exact.actions")) {
            val actual = bounds(tag)
            val baseline = native.putIfAbsent(tag, actual)
            if (baseline != null) {
                val expected = when {
                    tag.startsWith("player.") -> baseline.translate(0f, informationTop - nativeInformationTop)
                    else -> baseline
                }
                assertEquals("Measured artwork budget and exact Glass gap retain the internal grouping $tag $context", expected, actual)
            }
        }
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

}
