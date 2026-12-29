package app.n_zik.android.feature.player.components.information

import java.util.concurrent.TimeUnit

import android.app.Application
import android.os.Looper
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.R
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.data.models.ui.UiMedia
import app.n_zik.android.data.settings.playerInfoShowIconsKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.glass.feedback.GlassRippleProvider
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.styling.BoundedCornerSize
import app.n_zik.android.feature.player.screen.components.controls.InfoAlbumAndArtistModern

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class, qualifiers = "w800dp-h600dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@AndroidOptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class)
class PlayerInfoGlassRailTest {
    private val playerInfoRailGeometryScenarios by lazy {
        PlayerInfoRailGeometryScenarios(
            compose,
            preferences,
        )
    }

    @get:Rule val compose = createComposeRule()
    private val preferences get() = ApplicationProvider.getApplicationContext<Application>().preferences

    @Before fun setup() { preferences.edit().clear().putBoolean(glassEnabledKey, true).commit() }

    @Test fun `rail waits for both measured slots and clears the surface when a slot disappears`() {
        val scope = PlayerInfoGlassRailScope()
        scope.album = Rect(6f, 4f, 36f, 26f)
        assertNull(scope.surfaceBounds(visible = true, padding = 6f))
        scope.artist = Rect(10f, 35f, 39f, 59f)
        assertEquals(Rect(0f, -2f, 45f, 65f), scope.surfaceBounds(visible = true, padding = 6f))
        assertNull(scope.surfaceBounds(visible = false, padding = 6f))
        scope.album = null
        assertNull(scope.surfaceBounds(visible = true, padding = 6f))
    }

    @Test fun `album and artist each fill one measured glass half with rounded inner and outer corners`() =
        verifyRailHighlights(48.dp)

    @Test fun `zero UI roundness fills the square corners of each measured glass half`() =
        verifyRailHighlights(0.dp)

    private fun verifyRailHighlights(radius: Dp) {
        val clicks = railActions(GlassSettings(film = 0f, rim = 0f), radius)
        val surface = compose.onNodeWithTag("player.infoRail.surface")
            .assertWidthIsEqualTo(38.dp).assertHeightIsEqualTo(80.dp)
        listOf(R.drawable.album, R.drawable.person).forEachIndexed { index, icon ->
            val idle = surface.captureToImage().toPixelMap()
            val held = pressIcon(icon, surface)
            val half = held.height / 2
            val seam = if (index == 0) half - 1 else half
            val opposite = if (index == 0) half else half - 1
            val edge = if (index == 0) 1 else held.height - 2
            val side = index * half + half / 2
            for (x in listOf(1, held.width - 2)) {
                assertTrue("The halo reaches the side at $x,$side", held[x, side].red > idle[x, side].red + .03f)
                assertEquals("The other action stays clear", idle[x, opposite], held[x, opposite])
                for (y in listOf(seam, edge)) {
                    if (radius == 0.dp) {
                        assertTrue("The square corner fills at $x,$y", held[x, y].red > idle[x, y].red + .03f)
                    } else {
                        assertEquals("The rounded corner stays clear at $x,$y", idle[x, y], held[x, y])
                    }
                }
            }
            val middle = held.width / 2
            assertTrue("The halo reaches the join", held[middle, seam].red > idle[middle, seam].red + .03f)
            assertEquals("The halo stops at the join", idle[middle, opposite], held[middle, opposite])
            assertTrue("The halo reaches the outer cap", held[middle, edge].red > idle[middle, edge].red + .03f)
        }
        assertEquals(listOf("album", "artist"), clicks)
    }

    @Test fun `native album and artist keep their independent rounded press canvases`() {
        val clicks = railActions(GlassSettings(enabled = false))
        compose.onNodeWithTag("player.infoRail.surface").assertDoesNotExist()
        val root = compose.onNodeWithTag("actions")
        val origin = root.fetchSemanticsNode().boundsInRoot.topLeft
        for (icon in listOf(R.drawable.album, R.drawable.person)) {
            val canvas = compose.onNodeWithTag("player.infoIcon.canvas.$icon", useUnmergedTree = true)
            val bounds = canvas.fetchSemanticsNode().boundsInRoot.translate(-origin)
            val idle = root.captureToImage().toPixelMap()
            val held = pressIcon(icon, root)
            val x = bounds.left.toInt()
            val y = bounds.center.y.toInt()
            assertTrue("Native indication reaches the inside edge", idle[x + 2, y] != held[x + 2, y])
            assertEquals(idle[x - 1, y], held[x - 1, y])
            assertEquals(idle[x + 1, bounds.top.toInt() + 1], held[x + 1, bounds.top.toInt() + 1])
        }
        assertEquals(listOf("album", "artist"), clicks)
    }

    @Test fun `a connected contour at zero ripple intensity stays silent for both actions`() {
        val clicks = railActions(GlassSettings(jellyEnabled = false, rippleIntensity = 0f,
            areaModes = mapOf(GlassArea.ActionButtons to GlassAreaMode.ContourOnly)))
        val surface = compose.onNodeWithTag("player.infoRail.surface")
        val idle = surface.captureToImage().toPixelMap()
        for (icon in listOf(R.drawable.album, R.drawable.person)) {
            val held = pressIcon(icon, surface)
            for (x in 0 until held.width) for (y in 0 until held.height) {
                assertEquals("Unexpected highlight at $x,$y", idle[x, y], held[x, y])
            }
        }
        assertEquals(listOf("album", "artist"), clicks)
    }

    private fun railActions(settings: GlassSettings, radius: Dp = 48.dp): List<String> {
        val clicks = mutableListOf<String>()
        compose.setContent {
            playerInfoRailGeometryScenarios.AppearanceProvider(RoundedCornerShape(BoundedCornerSize(radius, .4f))) {
                CompositionLocalProvider(LocalGlassPreviewSettings provides settings) {
                    GlassRippleProvider(settings) {
                        Box(Modifier.size(140.dp).background(Color.Gray).testTag("actions"), Alignment.Center) {
                            PlayerInfoGlassRail(true) {
                                PlayerInfoIconButton({ clicks.add("album") }, R.drawable.album, Color.Cyan,
                                    Modifier.size(26.dp).albumIconBounds())
                                Spacer(Modifier.height(18.dp))
                                PlayerInfoIconButton({ clicks.add("artist") }, R.drawable.person, Color.Cyan,
                                    Modifier.size(24.dp).padding(start = 2.dp).artistIconBounds())
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        return clicks
    }

    private fun pressIcon(icon: Int, capture: SemanticsNodeInteraction): PixelMap {
        val action = compose.onNodeWithTag("player.infoIcon.canvas.$icon", useUnmergedTree = true)
            .assertWidthIsEqualTo(34.dp).assertHeightIsEqualTo(34.dp)
        action.performTouchInput { down(center) }
        shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(400)
        val held = capture.captureToImage().toPixelMap()
        action.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1500)
        return held
    }

    @Test fun `changing an information glyph keeps its slot and fades between symbols`() {
        val icon = mutableStateOf(R.drawable.people)
        compose.setContent {
            playerInfoRailGeometryScenarios.AppearanceProvider {
                PlayerInfoIconButton({}, icon.value, Color.White, Modifier.size(26.dp),
                    settings = GlassSettings(enabled = true))
            }
        }
        val old = compose.onNodeWithTag("player.infoIcon.glyph.${R.drawable.people}", useUnmergedTree = true)
        val next = compose.onNodeWithTag("player.infoIcon.glyph.${R.drawable.person}", useUnmergedTree = true)
        val original = old.fetchSemanticsNode().boundsInRoot
        compose.mainClock.autoAdvance = false
        compose.runOnIdle {
            icon.value = R.drawable.person
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(320)
        old.assertExists()
        assertEquals(original, next.fetchSemanticsNode().boundsInRoot)
        compose.mainClock.advanceTimeBy(160)
        old.assertDoesNotExist()
        next.assertExists()
    }

    @Test fun `staggered and replaced tracks publish album and artist glyphs together`() {
        val trackId = mutableStateOf("linked-track")
        val albumPending = mutableStateOf(true)
        val artistsPending = mutableStateOf(true)
        val player = mockk<Player>(relaxed = true)
        val nav = mockk<NavController>(relaxed = true)
        every { player.currentMediaItem } returns null
        preferences.edit().putBoolean(playerInfoShowIconsKey, true).commit()
        compose.setContent {
            playerInfoRailGeometryScenarios.AppearanceProvider {
                val id = trackId.value
                val linked = id == "linked-track"
                val title = "Title".takeIf { id != "another-track" }
                val artist = "Artist".takeIf { id != "another-track" }
                InfoAlbumAndArtistModern(
                    player = player,
                    navController = nav,
                    albumId = "LOCAL_ALBUM_DEVICE_album".takeIf { linked },
                    media = UiMedia(id, "Title", "Artist", 0L, true),
                    mediaId = id,
                    title = title,
                    likedAt = null,
                    artistIds = listOf(Info("LOCAL_ARTIST_DEVICE_artist", "Artist")).takeIf { linked },
                    isExplicit = false,
                    artist = artist,
                    onCollapse = {},
                    albumPending = albumPending.value && !linked,
                    artistsPending = artistsPending.value && !linked,
                )
            }
        }
        val album = compose.onNodeWithTag("player.infoIcon.glyph.${R.drawable.album}", useUnmergedTree = true)
        val artist = compose.onNodeWithTag("player.infoIcon.glyph.${R.drawable.person}", useUnmergedTree = true)
        val unknown = compose.onAllNodes(hasTestTag("player.infoIcon.glyph.${R.drawable.unknown}"), useUnmergedTree = true)
        album.assertExists()
        artist.assertExists()
        compose.mainClock.autoAdvance = false
        fun updateTrack(update: () -> Unit) {
            compose.runOnIdle {
                update()
                Snapshot.sendApplyNotifications()
            }
            compose.mainClock.advanceTimeByFrame()
        }
        updateTrack { trackId.value = "pending-track" }
        updateTrack { albumPending.value = false }
        compose.mainClock.advanceTimeBy(480)
        album.assertExists()
        artist.assertExists()
        unknown.assertCountEquals(0)
        updateTrack { trackId.value = "linked-track" }
        compose.mainClock.advanceTimeBy(64)
        album.assertExists()
        artist.assertExists()
        unknown.assertCountEquals(0)
        updateTrack {
            trackId.value = "another-track"
            albumPending.value = true
            artistsPending.value = false
        }
        compose.mainClock.advanceTimeBy(480)
        album.assertExists()
        artist.assertExists()
        unknown.assertCountEquals(0)
        updateTrack { albumPending.value = false }
        compose.mainClock.advanceTimeBy(160)
        album.assertExists()
        artist.assertExists()
        unknown.assertCountEquals(2)
        compose.mainClock.advanceTimeBy(400)
        album.assertDoesNotExist()
        artist.assertDoesNotExist()
        unknown.assertCountEquals(2)
    }

    @Test fun `resolving an album link leaves its Glass glyph visually stable`() {
        val hasAlbumLink = mutableStateOf(false)
        compose.setContent {
            playerInfoRailGeometryScenarios.AppearanceProvider {
                val settings = GlassSettings(enabled = true, film = .1f)
                SurfaceForegroundContent(Color.White) {
                    PlayerInfoGlassRail(true, settings) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            PlayerInfoIconButton({}, R.drawable.album, Color.White,
                                Modifier.size(26.dp).albumIconBounds(), enabled = hasAlbumLink.value, settings = settings)
                            PlayerInfoIconButton({}, R.drawable.person, Color.White,
                                Modifier.size(24.dp).artistIconBounds(), settings = settings)
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("player.infoRail.surface").assertExists()
        val glyph = compose.onNodeWithTag("player.infoIcon.glyph.${R.drawable.album}", useUnmergedTree = true)
        val before = glyph.captureToImage().toPixelMap()
        compose.runOnIdle { hasAlbumLink.value = true }
        val after = glyph.captureToImage().toPixelMap()
        assertEquals(before.width, after.width)
        assertEquals(before.height, after.height)
        for (x in 0 until before.width) {
            for (y in 0 until before.height) {
                assertEquals(before[x, y], after[x, y])
            }
        }
    }

    @Test fun `unlinked glyph stays inactive and follows changes of the inactive palette`() {
        val activeColor = mutableStateOf(Color.Cyan)
        val inactiveColor = mutableStateOf(Color.Magenta)
        compose.setContent {
            playerInfoRailGeometryScenarios.AppearanceProvider {
                PlayerInfoIconButton(
                    onClick = {},
                    icon = R.drawable.unknown,
                    color = activeColor.value,
                    inactiveColor = inactiveColor.value,
                    modifier = Modifier.size(26.dp),
                    settings = GlassSettings(enabled = false),
                )
            }
        }
        val glyph = compose.onNodeWithTag("player.infoIcon.glyph.${R.drawable.unknown}", useUnmergedTree = true)
        fun hasTint(expected: Color): Boolean {
            val pixels = glyph.captureToImage().toPixelMap()
            return (0 until pixels.height).any { y ->
                (0 until pixels.width).any { x -> pixels[x, y] == expected }
            }
        }
        assertTrue(hasTint(Color.Magenta))
        compose.runOnIdle { activeColor.value = Color.Yellow }
        assertTrue(hasTint(Color.Magenta))
        compose.runOnIdle { inactiveColor.value = Color.Green }
        assertTrue(hasTint(Color.Green))
    }

    @Test fun `standalone information feedback can expand beyond its resting canvas when material is disabled`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            playerInfoRailGeometryScenarios.AppearanceProvider(RoundedCornerShape(0.dp)) {
                Box(Modifier.size(140.dp).background(Color.Black).testTag("standalone.info"),
                    contentAlignment = Alignment.Center) {
                    PlayerInfoIconButton({}, R.drawable.album, Color.Cyan, Modifier.size(26.dp),
                        settings = GlassSettings(areaModes = mapOf(GlassArea.ActionButtons to GlassAreaMode.Disabled)))
                }
            }
        }
        val root = compose.onNodeWithTag("standalone.info")
        val canvas = compose.onNodeWithTag("player.infoIcon.canvas.${R.drawable.album}", useUnmergedTree = true)
        val original = canvas.fetchSemanticsNode().boundsInRoot
        val origin = root.fetchSemanticsNode().boundsInRoot.topLeft
        val x = (original.right - origin.x + with(compose.density) { 1.dp.toPx() }).toInt()
        val y = (original.center.y - origin.y).toInt()
        assertEquals(Color.Black, root.captureToImage().toPixelMap()[x, y])
        canvas.performTouchInput { down(center); moveTo(center + Offset(100f, 0f), 200) }
        shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(400)
        assertTrue("The held spring paints beyond the stationary 34dp canvas instead of being clipped",
            root.captureToImage().toPixelMap()[x, y].red > .02f)
        canvas.performTouchInput { up() }
    }

    @Test fun `information action held highlight uses ordinary corners without changing native geometry`() {
        val radius = mutableStateOf(0.dp)
        val glass = mutableStateOf(false)
        compose.setContent {
            playerInfoRailGeometryScenarios.AppearanceProvider(RoundedCornerShape(BoundedCornerSize(radius.value, .15f))) {
                Box(Modifier.size(100.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                    PlayerInfoIconButton({}, R.drawable.album, Color.Cyan, Modifier.size(26.dp),
                        settings = GlassSettings(enabled = glass.value))
                }
            }
        }
        val canvas = compose.onNodeWithTag("player.infoIcon.canvas.${R.drawable.album}", useUnmergedTree = true)
        val glyph = compose.onNodeWithTag("player.infoIcon.glyph.${R.drawable.album}", useUnmergedTree = true)
        for (value in listOf(0.dp, 4.dp, 50.dp)) {
            compose.runOnIdle { radius.value = value; glass.value = false }
            val nativeCanvas = canvas.fetchSemanticsNode().boundsInRoot
            val nativeCenter = glyph.fetchSemanticsNode().boundsInRoot.center
            compose.runOnIdle { glass.value = true }
            assertEquals(nativeCanvas, canvas.fetchSemanticsNode().boundsInRoot)
            assertEquals(nativeCenter, glyph.fetchSemanticsNode().boundsInRoot.center)
            canvas.performTouchInput { down(center) }
            shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(400)
            val pixels = canvas.captureToImage().toPixelMap()
            val x = with(compose.density) { 5.dp.roundToPx() }
            val y = with(compose.density) { 2.dp.roundToPx() }
            assertTrue("The actual held highlight reaches ordinary corner at radius=$value",
                pixels[x, y].red > .02f)
            canvas.performTouchInput { up() }
            compose.mainClock.advanceTimeBy(1500)
        }
    }
    @Test fun `pressing one information action pulls both glyphs and the rail while text stays fixed`() =
        playerInfoRailGeometryScenarios.`pressing one information action pulls both glyphs and the rail while text stays fixed`()

    @Test fun `information glyph belongs to the canvas jelly feedback`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            playerInfoRailGeometryScenarios.AppearanceProvider {
                Box(Modifier.size(100.dp), contentAlignment = Alignment.Center) {
                    PlayerInfoIconButton({}, R.drawable.album, Color.White, Modifier.size(26.dp))
                }
            }
        }
        val glyph = compose.onNodeWithTag("player.infoIcon.glyph.${R.drawable.album}", useUnmergedTree = true)
        val canvas = compose.onNodeWithTag("player.infoIcon.canvas.${R.drawable.album}", useUnmergedTree = true)
        val idle = glyph.fetchSemanticsNode().boundsInRoot
        canvas.performTouchInput { down(center) }
        shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(300)
        val pressed = glyph.fetchSemanticsNode().boundsInRoot
        assertTrue("The glyph must inherit its canvas spring transform", pressed.width > idle.width)
        canvas.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1500)
    }

    @Test fun `actual rows preserve text icon bounds and callbacks at portrait and landscape widths`() =
        playerInfoRailGeometryScenarios.`actual rows preserve text icon bounds and callbacks at portrait and landscape widths`()

    @Test fun `measured rail is passive and follows contour native and hidden modes`() =
        playerInfoRailGeometryScenarios.`measured rail is passive and follows contour native and hidden modes`()

    @Test fun `rail samples live player scene without an unrelated fallback`() =
        playerInfoRailGeometryScenarios.`rail samples live player scene without an unrelated fallback`()

    @Test fun `vertical album artist rail follows the production UI corner cap at zero eight and forty eight`() =
        playerInfoRailGeometryScenarios.`vertical album artist rail follows the production UI corner cap at zero eight and forty eight`()
    @Test fun `moving through a clipped viewport never truncates dynamic information geometry`() =
        playerInfoRailGeometryScenarios.`moving through a clipped viewport never truncates dynamic information geometry`()
    @Test fun `actual information cap survives Controls size animation without shifting native text`() =
        playerInfoRailGeometryScenarios.`actual information cap survives Controls size animation without shifting native text`()
    @Test fun `unclipped animation retains native spring dimensions frame by frame`() =
        playerInfoRailGeometryScenarios.`unclipped animation retains native spring dimensions frame by frame`()
}
