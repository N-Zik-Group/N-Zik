package app.n_zik.android.feature.player.components.timeline

import android.app.Application
import android.content.res.Configuration
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.LocalPlayerSheetState
import app.n_zik.android.R
import app.n_zik.android.core.media.PlayerTrackLinks
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.FormatTable
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.data.settings.playerControlsTypeKey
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
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.feature.player.components.actions.PlayerActionIcon
import app.n_zik.android.feature.player.components.actions.PlayerActionSlot
import app.n_zik.android.feature.player.components.actions.PlayerActionToolbar
import app.n_zik.android.feature.player.components.actions.rememberPlayerActionToolbarLayout
import app.n_zik.android.feature.player.components.controls.LocalPlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.PlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.playerTransportGeometryHost
import app.n_zik.android.feature.player.components.information.PlayerInformationGlassBlock
import app.n_zik.android.feature.player.components.layout.PlayerPortraitControlsScenarios
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.feature.player.options.PlayerControlsType
import app.n_zik.android.feature.player.options.PlayerInfoType
import app.n_zik.android.feature.player.options.PlayerPlayButtonType
import app.n_zik.android.feature.player.options.PlayerTimelineSize
import app.n_zik.android.feature.player.options.PlayerTimelineType
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.screen.controls.Controls
import app.n_zik.android.feature.player.screen.controls.GetControls
import app.n_zik.android.playback.services.PlayerServiceModern

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@AndroidOptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class)
class PlayerControlsTimelineLayoutTest {
    private val playerPortraitControlsScenarios by lazy {
        PlayerPortraitControlsScenarios(
            compose,
            binder,
            preferences,
        )
    }

    @get:Rule val compose = createComposeRule()
    private val player = mockk<Player>(relaxed = true)
    private val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
    private val preferences get() = ApplicationProvider.getApplicationContext<Application>().preferences

    @Before fun setup() {
        preferences.edit().clear().putBoolean("buttonzoomout", false).commit()
        every { binder.player } returns player
        every { binder.playerUpdateTrigger } returns MutableStateFlow(0)
        every { player.currentMediaItem } returns null
        val songs = mockk<SongTable>()
        val formats = mockk<FormatTable>()
        every { songs.likeState(any()) } returns flowOf(null)
        every { songs.findById(any()) } returns flowOf(null)
        every { formats.findBySongId(any()) } returns flowOf(null)
        mockkObject(Database)
        every { Database.songTable } returns songs
        every { Database.formatTable } returns formats
        listenTogetherGuestLock.value = false
    }

    @After fun cleanup() {
        preferences.edit().clear().commit()
        listenTogetherGuestLock.value = false
        unmockkAll()
    }

    @Test @Config(qualifiers = "w800dp-h1200dp")
    fun `actual GetControls fits native buttons across timeline sizes styles and both orientation widths`() {
        val width = mutableStateOf(360.dp)
        val inset = mutableStateOf(90.dp)
        compose.setContent { playerPortraitControlsScenarios.AppearanceProvider {
            Box(Modifier.requiredWidth(width.value).testTag("viewport")) {
                Column(Modifier.padding(horizontal = inset.value)) {
                    GetControls(binder, binder.player, false, false, null, {}, DefaultDarkColorPalette, timelineHorizontalInset = inset.value)
                }
            }
        } }
        for (w in listOf(360.dp, 640.dp)) for (size in PlayerTimelineSize.entries)
            for (variant in PlayerControlsType.entries)
                for (style in PlayerPlayButtonType.entries) {
                    compose.runOnIdle {
                        width.value = w; inset.value = size.size.dp
                        preferences.edit().putString(playerControlsTypeKey, variant.name)
                            .putString(playerPlayButtonTypeKey, style.name)
                            .putBoolean(glassEnabledKey, false).commit()
                    }
                    val native = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
                    assertEquals(if (variant == PlayerControlsType.Modern) 3 else 5, native.size)
                    val viewport = compose.onNodeWithTag("viewport").fetchSemanticsNode().boundsInRoot
                    assertTrue("Native buttons stay visible $w $size $variant $style", native.all {
                        it.width > 0 && it.left >= viewport.left && it.right <= viewport.right
                    })
                    assertEquals("Transport must stay centered $w $size $variant $style", viewport.center.x,
                        (native.first().left + native.last().right) / 2f, 1f)
                    val slotWidth = with(compose.density) { (w - size.size.dp * 2).toPx() }
                    val maxWidth = with(compose.density) { (w - minOf(size.size.dp, 10.dp) * 2).toPx() }
                    // Modern Disabled uses a 54dp shadow/layout frame around its 44dp
                    // centered play hit target and 54dp skip frames around 34dp targets.
                    // SpaceEvenly distributes the frames; clickable glyph gaps include
                    // their inner padding. Assert the native frames' actual arrangement.
                    val disabledModern = variant == PlayerControlsType.Modern &&
                        style == PlayerPlayButtonType.Disabled
                    val essential = variant == PlayerControlsType.Essential
                    // Small Essential controls draw and accept input on 46dp canvases, but
                    // keep their original 26dp Row slots. Intrinsic fitting reserves the canvas.
                    val frameWidths = if (disabledModern) List(3) { with(compose.density) { 54.dp.toPx() } }
                        else native.mapIndexed { index, bounds ->
                            if (essential && index in listOf(0, native.lastIndex))
                                with(compose.density) { 26.dp.toPx() } else bounds.width
                        }
                    val usedWidth = frameWidths.sum()
                    val minimumEnvelopeWidth = if (essential) native.sumOf { it.width.toDouble() }.toFloat() else usedWidth
                    val transportWidth = maxOf(slotWidth, minimumEnvelopeWidth + with(compose.density) { 20.dp.toPx() })
                        .coerceAtMost(maxWidth)
                    val expectedGap = (transportWidth - usedWidth) / (native.size + 1)
                    val centers = native.map { it.center.x }
                    centers.zipWithNext().forEachIndexed { index, (leftCenter, rightCenter) ->
                        val expectedCenterDistance = frameWidths[index] / 2 + expectedGap + frameWidths[index + 1] / 2
                        assertEquals("Native evenly-spaced frame distance $w $size $variant $style", expectedCenterDistance,
                            rightCenter - leftCenter, 2f)
                    }
                    native.zipWithNext().forEach { (left, right) ->
                        assertTrue("Native buttons never overlap $w $size $variant $style", left.right <= right.left + 1f)
                    }
                    compose.runOnIdle { preferences.edit().putBoolean(glassEnabledKey, true).commit() }
                    assertEquals("Glass retains corrected native transport $w $size $variant $style", native,
                        compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot })
                }
    }

    @Test @Config(qualifiers = "w800dp-h400dp-land")
    @OptIn(ExperimentalAnimationApi::class,
        ExperimentalTextApi::class)
    fun `actual landscape Controls reserves lower toolbar within short panel constraints`() {
        val panelHeight = mutableStateOf(320.dp)
        val playerType = mutableStateOf(PlayerType.Essential)
        val glass = mutableStateOf(false)
        val sheet = mockk<PlayerSheetState>(relaxed = true)
        every { sheet.progress } returns 1f
        val nav = mockk<NavController>(relaxed = true)
        val media = MediaItem.Builder().setMediaId("short-panel")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Panel title").setArtist("Panel artist").build()).build()
        compose.setContent { playerPortraitControlsScenarios.AppearanceProvider {
            CompositionLocalProvider(LocalPlayerServiceBinder provides binder, LocalPlayerSheetState provides sheet,
                LocalPlayerTransportGeometry provides remember { PlayerTransportGeometry() }) {
                Column(Modifier.size(360.dp, panelHeight.value).playerTransportGeometryHost().testTag("short.panel")
                    .padding(top = if (playerType.value == PlayerType.Essential) 40.dp else 20.dp)) {
                    if (playerType.value == PlayerType.Modern) Spacer(Modifier.weight(1f))
                    PanelControls(
                        nav, media,
                        modifier = if (playerType.value == PlayerType.Essential)
                            Modifier.padding(vertical = 8.dp).fillMaxHeight().weight(1f).testTag("short.controls")
                        else Modifier.padding(vertical = 8.dp).weight(1f).testTag("short.controls"),
                    )
                    val layout = rememberPlayerActionToolbarLayout(GlassSettings(enabled = glass.value))
                    val settings = GlassSettings(enabled = glass.value)
                    Column(Modifier.fillMaxWidth().requiredHeight(layout.hostHeight(50.dp))
                        .testTag("short.toolbar.host"), verticalArrangement = Arrangement.SpaceAround) {
                        PlayerActionToolbar(listOf("lyrics", "menu").map { id -> PlayerActionSlot(id) {
                            PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.size(24.dp))
                        } }, settings = settings, layout = layout, landscape = true)
                    }
                }
            }
        } }
        val nativeBounds = mutableMapOf<String, List<Rect>>()
        for (height in listOf(320.dp, 360.dp)) for (type in listOf(PlayerType.Essential, PlayerType.Modern))
            for (info in PlayerInfoType.entries) for (size in PlayerTimelineSize.entries)
                for (enabled in listOf(false, true, false)) {
                    compose.runOnIdle {
                        panelHeight.value = height; playerType.value = type; glass.value = enabled
                        preferences.edit().putString(playerTypeKey, type.name)
                            .putString(playerInfoTypeKey, info.name)
                            .putString(playerTimelineSizeKey, size.name)
                            .putString(playerTimelineTypeKey,
                                PlayerTimelineType.Default.name)
                            .putBoolean(glassEnabledKey, enabled).commit()
                    }
                    assertShortPanel(height, type, info, size, enabled, nativeBounds)
                }
    }

    @Test @Config(qualifiers = "w800dp-h500dp-land")
    @OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
    fun `landscape transport balances visible gaps in both modes and timeline orders`() = verifyBalancedTransport(false)

    @Test @Config(qualifiers = "w800dp-h1200dp-port")
    @OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
    fun `portrait transport balances visible gaps in both modes and timeline orders`() = verifyBalancedTransport(true)

    @OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
    private fun verifyBalancedTransport(portrait: Boolean, focused: Boolean = false) {
        val glass = mutableStateOf(false)
        val translation = mutableStateOf(0f)
        val viewportSize = mutableStateOf(360.dp to if (portrait) 700.dp else 480.dp)
        val portraitLayout = mutableStateOf(portrait)
        val sheet = mockk<PlayerSheetState>(relaxed = true)
        every { sheet.progress } returns 1f
        val nav = mockk<NavController>(relaxed = true)
        val media = MediaItem.Builder().setMediaId("centered-panel")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Panel title").setArtist("Panel artist").build()).build()
        compose.setContent { playerPortraitControlsScenarios.AppearanceProvider {
            val configuration = Configuration(LocalConfiguration.current).apply {
                orientation = if (portraitLayout.value) Configuration.ORIENTATION_PORTRAIT
                    else Configuration.ORIENTATION_LANDSCAPE
                screenWidthDp = viewportSize.value.first.value.toInt()
                screenHeightDp = viewportSize.value.second.value.toInt()
            }
            CompositionLocalProvider(LocalConfiguration provides configuration, LocalPlayerServiceBinder provides binder, LocalPlayerSheetState provides sheet,
                LocalPlayerTransportGeometry provides remember { PlayerTransportGeometry() }) {
                val currentPortrait = portraitLayout.value
                Column(Modifier.size(viewportSize.value.first, viewportSize.value.second)
                    .graphicsLayer { translationY = translation.value * 16.dp.toPx() }
                    .playerTransportGeometryHost().testTag("center.viewport")) {
                    if (currentPortrait) PlayerInformationGlassBlock(Modifier.weight(1f)) {
                        Column {
                            Box(Modifier.weight(1f)) { PanelControls(nav, media, Modifier.fillMaxWidth()) }
                        }
                    } else PanelControls(nav, media, Modifier.fillMaxHeight().weight(1f))
                    val layout = rememberPlayerActionToolbarLayout(GlassSettings(enabled = glass.value))
                    val settings = GlassSettings(enabled = glass.value)
                    Column(Modifier.fillMaxWidth().requiredHeight(layout.hostHeight(50.dp)),
                        verticalArrangement = Arrangement.SpaceAround) {
                        PlayerActionToolbar(listOf("lyrics", "menu").map { id -> PlayerActionSlot(id) {
                            PlayerActionIcon(R.drawable.play, Color.White, {}, Modifier.size(24.dp).testTag("center.lower.$id"))
                        } }, settings = settings, layout = layout, landscape = !currentPortrait)
                    }
                }
            }
        } }
        val checks = PlayerTransportBalanceChecks(compose)
        for (size in if (focused) listOf(PlayerTimelineSize.Small) else PlayerTimelineSize.entries)
            for (info in if (focused) listOf(PlayerInfoType.Essential) else PlayerInfoType.entries)
            for (controls in if (focused) listOf(PlayerControlsType.Modern)
                else PlayerControlsType.entries)
                for (swapped in listOf(false, true)) for (enabled in listOf(false, true)) {
                    compose.runOnIdle {
                        glass.value = enabled
                        preferences.edit().putBoolean(glassEnabledKey, enabled)
                            .putString(playerTypeKey, PlayerType.Essential.name)
                            .putString(playerInfoTypeKey, info.name)
                            .putString(playerControlsTypeKey, controls.name)
                            .putString(playerTimelineSizeKey, size.name)
                            .putBoolean(playerSwapControlsWithTimelineKey, swapped)
                            .putString(playerTimelineTypeKey,
                                PlayerTimelineType.Default.name).commit()
                    }
                    checks.assertBalance(
                        portrait, focused, controls, swapped, enabled, size, info,
                        viewportSize, portraitLayout, translation,
                    )
                }
    }

    @Test @Config(qualifiers = "w800dp-h1200dp-port")
    @OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
    fun `real portrait controls keep artwork and metadata at identical positions across materials and dynamic budgets`() =
        playerPortraitControlsScenarios.verifyPortraitBudget(swappedPreset = false)

    @Test @Config(qualifiers = "w800dp-h1200dp-port")
    @OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
    fun `swapped Essential preset distributes extra portrait height around the timeline`() =
        playerPortraitControlsScenarios.verifyPortraitBudget(swappedPreset = true)

    @Test @Config(qualifiers = "w800dp-h1200dp-port")
    @OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
    fun `expanded Essential cover lyrics and AudioWaves retain original artwork metadata and lower action grouping`() =
        playerPortraitControlsScenarios.`expanded Essential cover lyrics and AudioWaves retain original artwork metadata and lower action grouping`()

    @Test @Config(qualifiers = "w800dp-h1200dp-port")
    @OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
    fun `information edge and native time labels remain the references through first frame orientation changes`() = verifyBalancedTransport(true, focused = true)

    @Test @Config(qualifiers = "w800dp-h1200dp-port")
    @OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
    fun `compact portrait respects timeline order and lyrics visibility in both themes`() =
        playerPortraitControlsScenarios.`compact portrait respects timeline order and lyrics visibility in both themes`()

    private fun assertShortPanel(
        height: Dp,
        type: PlayerType,
        info: PlayerInfoType,
        size: PlayerTimelineSize,
        enabled: Boolean,
        nativeBounds: MutableMap<String, List<Rect>>,
    ) {
        val panel = compose.onNodeWithTag("short.panel").fetchSemanticsNode().boundsInRoot
        val toolbar = compose.onNodeWithTag("short.toolbar.host").fetchSemanticsNode().boundsInRoot
        val controls = compose.onNodeWithTag("short.controls").fetchSemanticsNode().boundsInRoot
        val context = "$height $type $info $size glass=$enabled panel=$panel controls=$controls toolbar=$toolbar"
        assertTrue("Controls leave the toolbar its own space $context",
            controls.bottom <= toolbar.top + 1f)
        assertTrue("Toolbar fits the actual viewport $context",
            toolbar.top >= panel.top && toolbar.bottom <= panel.bottom + 1f)
        if (enabled) {
            val surface = compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            assertTrue("Glass material fits its toolbar host $context surface=$surface",
                surface.top >= toolbar.top && surface.bottom <= toolbar.bottom + 1f)
            val plate = compose.onNodeWithTag("player.informationBlock.surface", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            assertTrue("Information plate stays inside the panel viewport $context plate=$plate",
                plate.top >= panel.top - 1f && plate.bottom <= panel.bottom + 1f)
            assertEquals("Information plate remains horizontally centered $context plate=$plate",
                panel.center.x, plate.center.x, 1f)
        } else {
            val key = "$height $type $info $size"
            val bounds = listOf(controls, toolbar) + compose.onAllNodes(hasClickAction())
                .fetchSemanticsNodes().map { it.boundsInRoot }
            val baseline = nativeBounds.putIfAbsent(key, bounds)
            if (baseline != null) assertEquals("Turning Glass off restores native layout exactly $key", baseline, bounds)
        }
    }

    @OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
    @Composable
    private fun PanelControls(nav: NavController, media: MediaItem, modifier: Modifier) {
        Controls(
            navController = nav, onCollapse = {}, onBlurScaleChange = {},
            expandedplayer = false, titleExpanded = false, timelineExpanded = false,
            controlsExpanded = false, isShowingLyrics = false, mediaItem = media, links = PlayerTrackLinks(null, emptyList()),
            shouldBePlaying = false, isBuffering = false, position = { 30_000L }, duration = { 120_000L },
            dynamicColorPalette = DefaultDarkColorPalette,
            modifier = modifier,
        )
    }

}
