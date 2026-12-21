package app.n_zik.android.feature.player.components.layout

import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.LocalPlayerSheetState
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.feature.player.components.actions.PlayerActionIcon
import app.n_zik.android.feature.player.components.actions.PlayerActionSlot
import app.n_zik.android.feature.player.components.actions.PlayerActionToolbar
import app.n_zik.android.feature.player.components.actions.rememberPlayerActionToolbarLayout
import app.n_zik.android.feature.player.components.controls.LocalPlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.PlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.playerTransportGeometryHost
import app.n_zik.android.feature.player.components.information.PlayerInformationGlassBlock
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.feature.player.options.PlayerControlsType
import app.n_zik.android.feature.player.options.PlayerInfoType
import app.n_zik.android.feature.player.options.PlayerTimelineSize
import app.n_zik.android.feature.player.options.PlayerTimelineType
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.design.theme.options.ThumbnailType
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.feature.player.screen.controls.Controls
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.feature.player.screen.artwork.Thumbnail
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.core.media.PlayerTrackLinks
import app.n_zik.android.data.settings.playerControlsTypeKey
import app.n_zik.android.data.settings.playerInfoTypeKey
import app.n_zik.android.data.settings.playerTimelineSizeKey
import app.n_zik.android.data.settings.playerTimelineTypeKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.data.settings.thumbnailSizeDpKey
import app.n_zik.android.data.settings.thumbnailTypeKey

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalTextApi::class)
internal class PlayerPortraitArtworkBudgetScenarios(
    private val compose: ComposeContentTestRule,
    private val preferences: SharedPreferences,
    private val player: Player,
    private val binder: PlayerServiceModern.Binder,
    private val playerPortraitArtworkMeasurements: PlayerPortraitArtworkMeasurements,
    private val setPlayingItem: (MediaItem) -> Unit,
    private val cachedArtwork: (String) -> Uri,
) {

    fun `real Thumbnail honors preference100 before flexible gaps in usable900 and925 portrait with actual AudioWaves controls`() {
        val artworkUri = cachedArtwork("portrait-cover.png")
        val item = MediaItem.Builder().setMediaId("portrait-cover")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Panel title").setArtist("Panel artist")
                .setArtworkUri(artworkUri).build()).build()
        setPlayingItem(item)
        val height = mutableStateOf(900.dp)
        val glass = mutableStateOf(false)
        val expanded = mutableStateOf(true)
        val sheet = mockk<PlayerSheetState>(relaxed = true)
        every { sheet.progress } returns 1f
        val nav = mockk<androidx.navigation.NavController>(relaxed = true)
        var measuredNaturalLower = 0
        preferences.edit().putFloat(thumbnailSizeDpKey, 100f)
            .putString(thumbnailTypeKey, ThumbnailType.Modern.name)
            .putString(playerTypeKey, PlayerType.Essential.name)
            .putString(playerInfoTypeKey, PlayerInfoType.Modern.name)
            .putString(playerControlsTypeKey, PlayerControlsType.Modern.name)
            .putString(playerTimelineTypeKey, PlayerTimelineType.AudioWaves.name)
            .putString(playerTimelineSizeKey, PlayerTimelineSize.Biggest.name)
            .putBoolean(showlyricsthumbnailKey, true).putBoolean(showthumbnailKey, true).commit()
        compose.setContent { PortraitArtworkAppearance {
            CompositionLocalProvider(LocalPlayerServiceBinder provides binder, LocalPlayerSheetState provides sheet,
                LocalPlayerTransportGeometry provides remember { PlayerTransportGeometry() }) {
                val size by rememberPreference(thumbnailSizeDpKey, 90f)
                PlayerGlassBudgetLayout(enabled = false, prioritizeArtwork = true, artworkVerticalPadding = 16.dp,
                    modifier = Modifier.requiredSize(448.dp, height.value).playerTransportGeometryHost().testTag("real.viewport"),
                    header = { Box(Modifier.size(448.dp, 73.dp).testTag("real.header")) },
                    artwork = {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().testTag("real.artworkSlot"),
                            contentAlignment = Alignment.Center) {
                            PlayerPortraitThumbnailFrame(true, 16.dp, playerThumbnailPadding(size)) {
                                RealPortraitThumbnail(size)
                            }
                        }
                    }, information = {
                        PlayerInformationGlassBlock(Modifier.layout { measurable, constraints ->
                            val body = measurable.measure(constraints)
                            if (isLookingAhead) measuredNaturalLower = body.height
                            layout(body.width, body.height) { body.placeRelative(0, 0) }
                        }) {
                            PlayerPortraitInformationLayout(true, true,
                                above = { Spacer(Modifier.height(10.dp)) }, controls = {
                                    Controls(navController = nav, onCollapse = {}, onBlurScaleChange = {},
                                        expandedplayer = expanded.value, titleExpanded = true, timelineExpanded = true,
                                        controlsExpanded = true, isShowingLyrics = false, mediaItem = item, links = PlayerTrackLinks(null, emptyList()),
                                        shouldBePlaying = false, isBuffering = false, position = { 2_000L }, duration = { 246_000L },
                                        dynamicColorPalette = DefaultDarkColorPalette,
                                        modifier = Modifier.padding(vertical = 4.dp).fillMaxWidth())
                                }, below = {
                                val toolbarLayout = rememberPlayerActionToolbarLayout(GlassSettings(enabled = glass.value))
                                Column(Modifier.fillMaxWidth().requiredHeight(toolbarLayout.hostHeight(50.dp))
                                    .testTag("real.actions"), verticalArrangement = Arrangement.SpaceAround) {
                                    PlayerActionToolbar(listOf("lyrics", "menu").map { id -> PlayerActionSlot(id) {
                                        PlayerActionIcon(app.n_zik.android.R.drawable.play, Color.White, {},
                                            Modifier.size(24.dp).testTag("real.lower.$id"))
                                    } }, settings = GlassSettings(enabled = glass.value), layout = toolbarLayout,
                                        landscape = false)
                                }
                            })
                        }
                    })
            }
        } }
        compose.waitUntil(10_000) { playerPortraitArtworkMeasurements.paintedCoverSize().first > 0 }
        for (usableHeight in listOf(900.dp, 925.dp, 997.dp)) for (isExpanded in listOf(true, false)) {
            for (enabled in listOf(false, true, false)) for (preference in listOf(100f, 90f, 100f)) {
                compose.runOnIdle {
                    height.value = usableHeight
                    expanded.value = isExpanded
                    glass.value = enabled
                    preferences.edit().putFloat(thumbnailSizeDpKey, preference).putBoolean(glassEnabledKey, enabled).commit()
                    Snapshot.sendApplyNotifications()
                }
                val label = "height=$usableHeight expanded=$isExpanded glass=$enabled size=$preference"
                val pixels = playerPortraitArtworkMeasurements.paintedCoverSize()
                val width = with(compose.density) { 448.dp.toPx() }
                val verticalPadding = with(compose.density) { 16.dp.toPx() }
                val available = playerPortraitArtworkMeasurements.bounds("real.viewport").height - playerPortraitArtworkMeasurements.bounds("real.header").height - measuredNaturalLower
                val slotHeight = minOf(width + verticalPadding, available)
                val expected = minOf(width, slotHeight - verticalPadding) -
                    with(compose.density) { playerThumbnailPadding(preference).toPx() * 2 }
                assertEquals("Selected artwork width $label", expected, pixels.first.toFloat(), 2f)
                assertEquals("Artwork stays square $label", pixels.first.toFloat(), pixels.second.toFloat(), 1f)
                if (usableHeight == 997.dp && preference == 100f)
                    assertEquals("Full width is actually painted when it fits $label", width, pixels.first.toFloat(), 2f)
                val slot = playerPortraitArtworkMeasurements.bounds("real.artworkSlot")
                val info = playerPortraitArtworkMeasurements.bounds("player.informationRegion.info")
                val transport = playerPortraitArtworkMeasurements.bounds("player.transport.row")
                val actions = playerPortraitArtworkMeasurements.bounds("real.actions")
                assertTrue("Cover below header $label", slot.top >= playerPortraitArtworkMeasurements.bounds("real.header").bottom - 1f)
                assertTrue("Metadata below artwork slot $label", info.top >= slot.bottom - 1f)
                assertTrue("Transport clears metadata $label", transport.top >= info.bottom - 1f)
                assertTrue("Transport clears toolbar $label", transport.bottom <= playerPortraitArtworkMeasurements.bounds(
                    if (enabled) "player.actionToolbar.material" else "real.lower.lyrics").top + 1f)
                assertTrue("Toolbar remains accessible $label", actions.bottom <= playerPortraitArtworkMeasurements.bounds("real.viewport").bottom + 1f)
            }
        }
    }

    fun `actual Essential AudioWaves metadata timeline and transport remain visible inside portrait allocator`() {
        val item = MediaItem.Builder().setMediaId("visible-controls")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Panel title").setArtist("Panel artist").build()).build()
        setPlayingItem(item)
        val height = mutableStateOf(900.dp)
        val glass = mutableStateOf(false)
        val expanded = mutableStateOf(true)
        val sheet = mockk<PlayerSheetState>(relaxed = true)
        every { sheet.progress } returns 1f
        val nav = mockk<androidx.navigation.NavController>(relaxed = true)
        preferences.edit().putFloat(thumbnailSizeDpKey, 100f)
            .putString(playerTypeKey, PlayerType.Essential.name)
            .putString(playerInfoTypeKey, PlayerInfoType.Modern.name)
            .putString(playerControlsTypeKey, PlayerControlsType.Modern.name)
            .putString(playerTimelineTypeKey, PlayerTimelineType.AudioWaves.name)
            .putString(playerTimelineSizeKey, PlayerTimelineSize.Biggest.name)
            .putBoolean(showlyricsthumbnailKey, true).putBoolean(showthumbnailKey, true).commit()
        compose.setContent { PortraitArtworkAppearance {
            CompositionLocalProvider(LocalPlayerServiceBinder provides binder, LocalPlayerSheetState provides sheet,
                LocalPlayerTransportGeometry provides remember { PlayerTransportGeometry() }) {
                PlayerGlassBudgetLayout(enabled = false, prioritizeArtwork = true, artworkVerticalPadding = 16.dp,
                    informationGap = playerPortraitInformationGap(),
                    modifier = Modifier.requiredSize(448.dp, height.value).playerTransportGeometryHost()
                        .testTag("visible.viewport"),
                    header = { Box(Modifier.size(448.dp, 73.dp).testTag("visible.header")) },
                    artwork = {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().testTag("visible.artwork"),
                            contentAlignment = Alignment.Center) {
                            val edge = minOf(maxWidth, (maxHeight - 16.dp).coerceAtLeast(0.dp))
                            Box(Modifier.size(edge).background(Color.Red).testTag("visible.cover"))
                        }
                    }, information = {
                        // Match Player.kt: the natural pass must see through both the
                        // information container and the flexible controller slot.
                        PlayerInformationGlassBlock {
                            PlayerPortraitInformationLayout(artworkPrioritized = true, weightedControls = true,
                                above = { Spacer(Modifier.height(10.dp)) }, controls = {
                                    Controls(navController = nav, onCollapse = {}, onBlurScaleChange = {},
                                        expandedplayer = expanded.value, titleExpanded = true, timelineExpanded = true,
                                        controlsExpanded = true, isShowingLyrics = false, mediaItem = item, links = PlayerTrackLinks(null, emptyList()),
                                        shouldBePlaying = false, isBuffering = false, position = { 2_000L }, duration = { 246_000L },
                                        dynamicColorPalette = DefaultDarkColorPalette,
                                        modifier = Modifier.padding(vertical = 4.dp).fillMaxWidth())
                                }, below = {
                                    val toolbarLayout = rememberPlayerActionToolbarLayout(GlassSettings(enabled = glass.value))
                                    Column(Modifier.fillMaxWidth().requiredHeight(toolbarLayout.hostHeight(50.dp))
                                        .testTag("visible.actions"), verticalArrangement = Arrangement.SpaceAround) {
                                        PlayerActionToolbar(listOf(PlayerActionSlot("menu") {
                                            PlayerActionIcon(app.n_zik.android.R.drawable.play, Color.White, {},
                                                Modifier.size(24.dp).testTag("visible.menu"))
                                        }), settings = GlassSettings(enabled = glass.value), layout = toolbarLayout,
                                            landscape = false)
                                    }
                                })
                        }
                    })
            }
        } }
        for (usableHeight in listOf(900.dp, 925.dp, 997.dp)) for (isExpanded in listOf(true, false)) {
            for (enabled in listOf(false, true, false)) {
                compose.runOnIdle {
                    height.value = usableHeight
                    expanded.value = isExpanded
                    glass.value = enabled
                    preferences.edit().putBoolean(glassEnabledKey, enabled).commit()
                    Snapshot.sendApplyNotifications()
                }
                val label = "height=$usableHeight expanded=$isExpanded glass=$enabled"
                val cover = playerPortraitArtworkMeasurements.bounds("visible.cover")
                val slot = playerPortraitArtworkMeasurements.bounds("visible.artwork")
                val info = playerPortraitArtworkMeasurements.bounds("player.informationRegion.info")
                val timeline = playerPortraitArtworkMeasurements.bounds("player.informationRegion.timeline")
                val transport = playerPortraitArtworkMeasurements.bounds("player.transport.row")
                val menu = playerPortraitArtworkMeasurements.bounds("visible.menu")
                val viewport = playerPortraitArtworkMeasurements.bounds("visible.viewport")
                assertTrue("Metadata retains real height $label", info.height > 0f)
                assertTrue("Timeline retains real height $label", timeline.height > 0f)
                assertTrue("Transport retains real height $label", transport.height > 0f)
                assertTrue("Cover stays square $label", kotlin.math.abs(cover.width - cover.height) <= 1f)
                assertTrue("Metadata follows cover $label", info.top >= slot.bottom - 1f)
                assertTrue("Transport clears information $label", transport.top >= timeline.bottom - 1f)
                assertTrue("Transport clears actions $label", transport.bottom <= menu.top + 1f)
                assertTrue("Actions stay inside viewport $label", menu.bottom <= viewport.bottom + 1f)
                assertEquals("Actions retain bottom slot $label", viewport.bottom, playerPortraitArtworkMeasurements.bounds("visible.actions").bottom, 1f)
            }
        }
    }
}

@OptIn(ExperimentalAnimationApi::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun RealPortraitThumbnail(size: Float) {
    Thumbnail(thumbnailTapEnabledKey = true, isShowingLyrics = false, onShowLyrics = {},
        isShowingStatsForNerds = { false }, statsCoverAvailability = null, onShowStatsForNerds = {},
        isShowingVisualizer = false,
        onShowEqualizer = {}, onMaximize = {}, onDoubleTap = {}, showthumbnail = true,
        modifier = Modifier.testTag("real.thumbnail").padding(playerThumbnailPadding(size)))
}

@Composable
internal fun PortraitArtworkAppearance(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    CompositionLocalProvider(LocalAppearance provides Appearance(DefaultDarkColorPalette,
        typographyOf(Color.White, true, false, FontType.Rubik), shape, shape, shape), content = content)
}
