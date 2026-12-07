package app.n_zik.android.components.player

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.R
import app.n_zik.android.enums.AnimatedGradient
import app.n_zik.android.enums.PlayerBackgroundColors
import app.n_zik.android.enums.PlayerControlsColors
import app.n_zik.android.enums.PlayerControlsType
import app.n_zik.android.enums.PlayerPlayButtonType
import app.n_zik.android.ui.screens.player.components.controls.ControlsEssential
import app.n_zik.android.ui.screens.player.components.controls.ControlsModern
import app.n_zik.android.ui.styling.ColorPalette
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.utils.animatedGradientKey
import app.n_zik.android.utils.jumpPreviousKey
import app.n_zik.android.utils.playerBackgroundColorsKey
import app.n_zik.android.utils.playerControlsColorsKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassAreaMode
import app.n_zik.android.components.glass.GlassSettings
import app.n_zik.android.components.glass.GlassScope
import app.n_zik.android.components.glass.GlassContextArea
import app.n_zik.android.components.glass.GlassQuality
import app.n_zik.android.components.glass.GlassTintSource
import app.n_zik.android.components.glass.LocalGlassPreviewSettings
import app.n_zik.android.components.glass.LocalGlassArtworkColor
import app.n_zik.android.components.glass.SurfaceForegroundContent
import app.n_zik.android.components.glass.contrastAgainst
import app.n_zik.android.components.glass.GlassStore
import app.n_zik.android.components.glass.glassFilmKey
import app.n_zik.android.components.glass.glassRimKey
import app.n_zik.android.components.glass.glassTintStrengthKey
import app.n_zik.android.components.glass.glassBlurKey
import app.n_zik.android.components.glass.glassDepthKey
import app.n_zik.android.components.glass.glassAmountKey
import app.n_zik.android.components.glass.LocalGlassContainerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.components.glass.glassEnabledKey
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.SongTable
import app.n_zik.android.listentogether.listenTogetherGuestLock
import app.n_zik.android.playback.services.PlayerServiceModern
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
class PlayerTransportGlassTest {
    private val playerTransportMaterialScenarios by lazy {
        PlayerTransportMaterialScenarios(
            compose,
            player,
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
        every { player.isCommandAvailable(any()) } returns true
        every { player.currentMediaItem } returns null
        val songs = mockk<SongTable>()
        every { songs.likeState(any()) } returns flowOf(null)
        mockkObject(Database)
        every { Database.songTable } returns songs
        listenTogetherGuestLock.value = false
    }

    @After fun cleanup() {
        listenTogetherGuestLock.value = false
        unmockkAll()
    }

    @Config(qualifiers = "w700dp-h400dp")
    @Test fun `actual transport variants pull their pane and glyph together across every style`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val store = GlassStore(context)
        store.reset()
        for (key in listOf(glassFilmKey, glassRimKey, glassTintStrengthKey,
            glassBlurKey, glassDepthKey, glassAmountKey)) store.setFloat(key, 0f)
        preferences.edit().putBoolean(glassEnabledKey, true).commit()
        val modern = mutableStateOf(false)
        val style = mutableStateOf(PlayerPlayButtonType.Default)
        val palette = DefaultDarkColorPalette.copy(text = Color.Cyan, accent = Color.Cyan,
            red = Color.Cyan, background1 = Color.Red, background2 = Color.Red, background4 = Color.Red)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            playerTransportMaterialScenarios.AppearanceProvider(palette) {
                val scene = rememberCanvasBackdrop { drawRect(Color.Red) }
                CompositionLocalProvider(LocalGlassContainerBackdrop provides scene) {
                    Box(Modifier.requiredSize(600.dp, 200.dp).background(Color.Black).testTag("actualTransport"),
                        contentAlignment = Alignment.Center) {
                        Row(Modifier.width(560.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically) {
                            if (modern.value) ControlsModern(binder.player, binder, { 0L }, 1f, false, false,
                                style.value, false, {}, palette)
                            else ControlsEssential(binder.player, binder, { 0L }, 1f, false, null, "transport-test",
                                style.value, false, false, {}, palette)
                        }
                    }
                }
            }
        }
        val root = compose.onNodeWithTag("actualTransport")
        fun centerOf(pixels: androidx.compose.ui.graphics.PixelMap, region: Rect, pane: Boolean): Float {
            val points = buildList {
                for (y in region.top.toInt().coerceAtLeast(0) until region.bottom.toInt().coerceAtMost(pixels.height)) {
                    for (x in region.left.toInt().coerceAtLeast(0) until region.right.toInt().coerceAtMost(pixels.width)) {
                        val color = pixels[x, y]
                        if (if (pane) color.red > .5f && color.green < .4f && color.blue < .4f
                            else color.red < .4f && color.green > .6f && color.blue > .6f) add(x)
                    }
                }
            }
            assertTrue("Actual ${if (pane) "pane" else "glyph"} must be visible in $region", points.isNotEmpty())
            return points.average().toFloat()
        }
        for (variant in listOf(false, true)) for (type in PlayerPlayButtonType.entries) {
            compose.runOnIdle { modern.value = variant; style.value = type }
            // Apply composition and Android placement before recording this style's pixels.
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(1800)
            compose.waitForIdle()
            val count = if (variant) 3 else 5
            val play = compose.onAllNodes(hasClickAction())[if (variant) 1 else 2]
            // Modern keeps its native 44dp disabled glyph target and 115dp ribbed shadow host.
            val playWidth = when {
                variant && type == PlayerPlayButtonType.Disabled -> 44.dp
                variant && type == PlayerPlayButtonType.CircularRibbed -> 115.dp
                else -> type.width.dp
            }
            val playHeight = if (variant && type in listOf(PlayerPlayButtonType.Disabled,
                PlayerPlayButtonType.CircularRibbed)) playWidth else type.height.dp
            play.assertWidthIsEqualTo(playWidth).assertHeightIsEqualTo(playHeight)
            for (index in 0 until count) {
                val action = compose.onAllNodes(hasClickAction())[index]
                val bounds = action.fetchSemanticsNode().boundsInRoot
                val rootBounds = root.fetchSemanticsNode().boundsInRoot
                val region = bounds.translate(-rootBounds.topLeft).inflate(20f)
                val before = root.captureToImage().toPixelMap()
                action.performTouchInput { down(center); moveTo(center + Offset(70f, 0f), 200) }
                shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
                compose.mainClock.advanceTimeBy(400)
                val held = root.captureToImage().toPixelMap()
                val label = "$variant $type control $index"
                val directory = File("build/reports/player-transport-pixels").apply { mkdirs() }
                for ((name, image) in listOf("idle" to before, "held" to held)) {
                    val bitmap = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
                    for (y in 0 until image.height) for (x in 0 until image.width)
                        bitmap.setPixel(x, y, image[x, y].toArgb())
                    File(directory, "$variant-$type-$index-$name.png").outputStream().use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                val glyphBefore = centerOf(before, region, false)
                val glyphHeld = centerOf(held, region, false)
                assertTrue("$label glyph moves with its spring: $glyphBefore -> $glyphHeld",
                    glyphHeld > glyphBefore + .5f)
                val hasPane = !(type == PlayerPlayButtonType.Disabled && (variant || index == 2))
                if (hasPane) assertTrue("$label pane moves with the glyph",
                    centerOf(held, region, true) > centerOf(before, region, true) + .5f)
                action.performTouchInput { up() }
                compose.mainClock.advanceTimeBy(1800)
            }
        }
        store.reset()
    }

    @Test fun `both actual variants retain native bounds and gesture owners across five styles`() {
        val strings = ApplicationProvider.getApplicationContext<Application>().resources
        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        val transportLabels = listOf(
            R.string.player_action_previous,
            R.string.player_notification_pause,
            R.string.player_action_next,
        ).map(strings::getString)
        val modern = mutableStateOf(false)
        val style = mutableStateOf(PlayerPlayButtonType.Default)
        val buffering = mutableStateOf(false)
        var holds = 0
        compose.setContent {
            playerTransportMaterialScenarios.AppearanceProvider {
                Row(Modifier.width(360.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically) {
                    if (modern.value) ControlsModern(binder.player, binder, { 0L }, 1.5f, true, buffering.value,
                        style.value, false, { holds++ }, DefaultDarkColorPalette)
                    else ControlsEssential(binder.player, binder, { 0L }, 1.5f, true, null, "transport-test",
                        style.value, buffering.value, false, { holds++ }, DefaultDarkColorPalette)
                }
            }
        }
        for (variant in listOf(false, true)) {
            compose.runOnIdle { modern.value = variant }
            for (type in PlayerPlayButtonType.entries) {
                compose.runOnIdle { style.value = type; preferences.edit().putBoolean(glassEnabledKey, false).commit() }
                val native = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
                for ((left, right) in native.zipWithNext()) assertTrue("$variant $type native canvases cannot overlap",
                    left.right <= right.left)
                if (!variant) compose.onAllNodes(hasTestTag("player.transport.smallGlyph"), useUnmergedTree = true)
                    .fetchSemanticsNodes().forEach { glyph ->
                        assertEquals(with(compose.density) { 26.dp.toPx() }, glyph.boundsInRoot.width, .01f)
                        assertEquals(with(compose.density) { 26.dp.toPx() }, glyph.boundsInRoot.height, .01f)
                    }
                compose.onAllNodes(hasClickAction()).assertCountEquals(if (variant) 3 else 5)
                for (label in transportLabels) {
                    compose.onAllNodes(hasClickAction() and button and hasContentDescription(label))
                        .assertCountEquals(1)
                }
                compose.runOnIdle { preferences.edit().putBoolean(glassEnabledKey, true).commit() }
                val glass = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
                assertEquals("$variant $type", native, glass)
                val playIndex = if (variant) 1 else 2
                compose.onAllNodes(hasClickAction())[playIndex].performTouchInput { click() }
                compose.onAllNodes(hasClickAction())[playIndex].performTouchInput { longClick() }
                if (variant && type in listOf(PlayerPlayButtonType.CircularRibbed, PlayerPlayButtonType.Disabled))
                    compose.onNodeWithText("1.5x").assertDoesNotExist()
                else compose.onNodeWithText("1.5x").assertExists()
                compose.runOnIdle { buffering.value = true }
                compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
                    .assertCountEquals(if (variant && type == PlayerPlayButtonType.Disabled) 0 else 1)
                compose.onAllNodes(hasClickAction()).assertCountEquals(if (variant) 3 else 5)
                compose.onAllNodes(hasClickAction() and button and hasContentDescription(transportLabels[1]))
                    .assertCountEquals(1)
                compose.runOnIdle { buffering.value = false }
            }
        }
        verify(exactly = 10) { binder.gracefulPause() }
        assertEquals(10, holds)
    }

    @Config(qualifiers = "w700dp-h400dp")
    @Test fun `transport controls remain actionable across all shapes color sources backgrounds and Glass area modes`() {
        val layout = mutableStateOf(PlayerControlsType.Essential)
        val style = mutableStateOf(PlayerPlayButtonType.Default)
        val background = mutableStateOf(PlayerBackgroundColors.ThemeColor)
        val animatedBackground = mutableStateOf(AnimatedGradient.M3EMorphingCover)
        // null represents the global Glass toggle. Disabled is a local override with Glass still on.
        val area = mutableStateOf<GlassAreaMode?>(null)
        val quality = mutableStateOf(GlassQuality.Performance)
        val tintSource = mutableStateOf(GlassTintSource.None)
        val themeAccent = Color(0xFF0062E8)
        val coverAccent = Color(0xFFD0006D)
        val palette = DefaultDarkColorPalette.copy(
            accent = themeAccent,
            text = Color(0xFF6C6C6C),
            iconButtonPlayer = Color(0xFF6C6C6C),
            background1 = Color(0xFF242424),
            background2 = Color(0xFF343434),
            background4 = Color(0xFF444444),
        )
        val artworkPalette = palette.copy(accent = coverAccent)
        val backdrops = mapOf(
            PlayerBackgroundColors.CoverColor to Color(0xFF2A3638),
            PlayerBackgroundColors.ThemeColor to Color(0xFFE2E2E2),
            PlayerBackgroundColors.CoverColorGradient to Color(0xFF6C6C6C),
            PlayerBackgroundColors.ThemeColorGradient to Color(0xFF292929),
            PlayerBackgroundColors.BlurredCoverColor to Color(0xFFB7B7B7),
            PlayerBackgroundColors.ColorPalette to Color(0xFF62686C),
        )
        // The controls receive the sampled background tone, independent of which shader drew it.
        // Exercise the animated patterns' settings using representative dark, midtone and light samples.
        val animatedTones = listOf(Color(0xFF262D35), Color(0xFF656A71), Color(0xFFD4D2CD))
        val backgroundOptions = backdrops.keys.map { it to null } +
            AnimatedGradient.entries.map { PlayerBackgroundColors.AnimatedGradient to it }
        val labels = ApplicationProvider.getApplicationContext<Application>().resources.run {
            listOf(R.string.player_action_previous, R.string.player_action_play, R.string.player_action_next)
                .map(::getString)
        }
        val glass = GlassSettings(quality = GlassQuality.Performance, film = .65f,
            rippleEnabled = false, jellyEnabled = false)
        val transportArea = GlassContextArea(GlassScope.PlayerTransport, GlassArea.ActionButtons)
        compose.setContent {
            playerTransportMaterialScenarios.AppearanceProvider(palette) {
                val tone = if (background.value == PlayerBackgroundColors.AnimatedGradient)
                    animatedTones[animatedBackground.value.ordinal % animatedTones.size]
                    else backdrops.getValue(background.value)
                val gradient = background.value == PlayerBackgroundColors.CoverColorGradient ||
                    background.value == PlayerBackgroundColors.ThemeColorGradient
                val scene = rememberCanvasBackdrop { drawRect(tone) }
                val currentMode = area.value
                CompositionLocalProvider(
                    LocalGlassPreviewSettings provides glass.copy(
                        enabled = currentMode != null,
                        quality = quality.value,
                        source = tintSource.value,
                        contextModes = if (currentMode == null) emptyMap() else mapOf(transportArea to currentMode),
                    ),
                    LocalGlassContainerBackdrop provides scene,
                    LocalGlassArtworkColor provides coverAccent,
                ) {
                    SurfaceForegroundContent(tone) {
                        Row(Modifier.width(560.dp).background(tone),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically) {
                            if (layout.value == PlayerControlsType.Modern) {
                                ControlsModern(player, binder, { 0L }, 1f, false, false,
                                    style.value, gradient, {}, artworkPalette)
                            } else {
                                ControlsEssential(player, binder, { 0L }, 1f, false, null, "transport-matrix",
                                    style.value, false, gradient, {}, artworkPalette)
                            }
                        }
                    }
                }
            }
        }

        var cases = 0
        var pixelCases = 0
        val actions = compose.onAllNodes(hasClickAction())
        val play = compose.onNode(hasClickAction() and hasContentDescription(labels[1]))
        val off = Triple(null, GlassQuality.Performance, GlassTintSource.None)
        val glassVariants = listOf(off) + GlassAreaMode.entries.flatMap { mode ->
            GlassQuality.entries.flatMap { profile -> GlassTintSource.entries.map { Triple(mode, profile, it) } }
        }
        for (variant in PlayerControlsType.entries) for (shape in PlayerPlayButtonType.entries) {
            for (colorSource in PlayerControlsColors.entries) for ((backgroundMode, pattern) in backgroundOptions) {
                for ((glassMode, profile, tint) in glassVariants) {
                    val case = "$variant / $shape / $colorSource / ${pattern ?: backgroundMode} / ${glassMode ?: "global Glass off"} / $profile / $tint"
                    compose.runOnIdle {
                        layout.value = variant
                        style.value = shape
                        background.value = backgroundMode
                        if (pattern != null) animatedBackground.value = pattern
                        area.value = glassMode
                        quality.value = profile
                        tintSource.value = tint
                        if (preferences.getString(playerControlsColorsKey, null) != colorSource.name ||
                            preferences.getString(playerBackgroundColorsKey, null) != backgroundMode.name ||
                            (pattern != null && preferences.getString(animatedGradientKey, null) != pattern.name)
                        ) {
                            val edit = preferences.edit().putString(playerControlsColorsKey, colorSource.name)
                                .putString(playerBackgroundColorsKey, backgroundMode.name)
                            if (pattern != null) edit.putString(animatedGradientKey, pattern.name)
                            edit.commit()
                        }
                    }
                    val nodes = actions.fetchSemanticsNodes()
                    assertEquals(case, if (variant == PlayerControlsType.Essential) 5 else 3, nodes.size)
                    val orderedLabels = nodes.flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
                        .filter { it in labels }
                    assertEquals(case, labels, orderedLabels)
                    assertTrue(case, nodes.all { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f })
                    assertTrue(case, nodes.zipWithNext().all { (left, right) -> left.boundsInRoot.right <= right.boundsInRoot.left })
                    cases++

                    if (backgroundMode == PlayerBackgroundColors.CoverColorGradient &&
                        profile == GlassQuality.Performance && tint == GlassTintSource.None) {
                        val pixels = play.captureToImage().toPixelMap()
                        val backdrop = backdrops.getValue(backgroundMode)
                        val inside = pixels[pixels.width / 4, pixels.height / 2]
                        if (shape == PlayerPlayButtonType.Rectangular || shape == PlayerPlayButtonType.Square) {
                            assertTrue("$case: configured Play plate is visibly painted",
                                contrastAgainst(inside, backdrop) > 1.1f)
                        }
                        if (variant == PlayerControlsType.Essential && shape == PlayerPlayButtonType.Disabled) {
                            val margin = pixels[pixels.width / 8, pixels.height / 2]
                            assertTrue("$case: background-free Play exposes the artwork",
                                contrastAgainst(margin, backdrop) < 1.05f)
                        }
                        val glyphPixels = buildList {
                            for (y in pixels.height * 2 / 5 until pixels.height * 3 / 5) {
                                for (x in pixels.width * 2 / 5 until pixels.width * 3 / 5) add(pixels[x, y])
                            }
                        }
                        val expectedAccent = when {
                            variant == PlayerControlsType.Essential && shape == PlayerPlayButtonType.Disabled ||
                                colorSource == PlayerControlsColors.Theme -> themeAccent
                            colorSource == PlayerControlsColors.Cover -> coverAccent
                            else -> null
                        }
                        if (expectedAccent != null) {
                            assertTrue("$case: painted Play keeps the chosen accent", glyphPixels.any {
                                kotlin.math.abs(it.red - expectedAccent.red) < .03f &&
                                    kotlin.math.abs(it.green - expectedAccent.green) < .03f &&
                                    kotlin.math.abs(it.blue - expectedAccent.blue) < .03f
                            })
                        } else {
                            val plate = if (shape == PlayerPlayButtonType.Disabled) backdrop else inside
                            val contrast = glyphPixels.maxOf { contrastAgainst(it, plate) }
                            assertTrue("$case: painted Play has visible contrast ($contrast)", contrast >= 2.8f)
                        }
                        pixelCases++
                    }
                }
            }
        }
        assertEquals("meaningful action configurations", 42_090, cases)
        assertEquals("Play accent and contrast captures", 150, pixelCases)
    }

    @Test fun `small Essential surfaces match skip envelope without moving slots or enlarging glyphs`() {
        preferences.edit().putBoolean(glassEnabledKey, false).commit()
        compose.setContent {
            playerTransportMaterialScenarios.AppearanceProvider {
                Row(Modifier.width(360.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ControlsEssential(binder.player, binder, { 0L }, 1f, false, null, "transport-test",
                        PlayerPlayButtonType.Default, false, false, {}, DefaultDarkColorPalette)
                }
            }
        }
        val native = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
        for (id in listOf("like", "repeat")) compose.onNodeWithTag("player.transport.$id.material").assertDoesNotExist()
        compose.runOnIdle { preferences.edit().putBoolean(glassEnabledKey, true).commit() }
        val glass = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { it.boundsInRoot }
        assertEquals(native, glass)
        for ((id, index) in listOf("like" to 0, "repeat" to 4)) {
            compose.onAllNodes(hasClickAction())[index].assertWidthIsEqualTo(46.dp).assertHeightIsEqualTo(46.dp)
            val material = compose.onNodeWithTag("player.transport.$id.material")
                .assertWidthIsEqualTo(46.dp).assertHeightIsEqualTo(46.dp).fetchSemanticsNode().boundsInRoot
            assertEquals(native[index].center, material.center)
        }
        compose.onAllNodes(hasClickAction()).assertCountEquals(5)
    }

    @Test fun `guest skip stays inert while play and allowed like keep a single owner`() {
        val modern = mutableStateOf(false)
        compose.setContent {
            playerTransportMaterialScenarios.AppearanceProvider {
                Row {
                    if (modern.value) ControlsModern(binder.player, binder, { 0L }, 1f, false, false,
                        PlayerPlayButtonType.Default, false, {}, DefaultDarkColorPalette)
                    else ControlsEssential(binder.player, binder, { 0L }, 1f, false, null, "transport-test",
                        PlayerPlayButtonType.Default, false, false, {}, DefaultDarkColorPalette)
                }
            }
        }
        for (variant in listOf(false, true)) {
            compose.runOnIdle { modern.value = variant; listenTogetherGuestLock.value = true }
            val start = if (variant) 0 else 1
            compose.onAllNodes(hasClickAction())[start].performTouchInput { click() }
            compose.onAllNodes(hasClickAction())[start + 1].performTouchInput { click() }
            compose.onAllNodes(hasClickAction())[start + 2].performTouchInput { click() }
        }
        verify(exactly = 0) { player.seekTo(any<Long>()) }
        verify(exactly = 0) { player.seekToNextMediaItem() }
        verify(exactly = 0) { player.seekToPreviousMediaItem() }
        verify(exactly = 2) { binder.gracefulPlay() }
    }

    @Test fun `previous restart rules stay native with missing previous and configured threshold`() {
        val modern = mutableStateOf(false)
        var previousExists = false
        var position = 0L
        every { player.hasPreviousMediaItem() } answers { previousExists }
        every { player.currentPosition } answers { position }
        preferences.edit().putString(jumpPreviousKey, "3").commit()
        compose.setContent {
            playerTransportMaterialScenarios.AppearanceProvider {
                Row {
                    if (modern.value) ControlsModern(binder.player, binder, { position }, 1f, false, false,
                        PlayerPlayButtonType.Default, false, {}, DefaultDarkColorPalette)
                    else ControlsEssential(binder.player, binder, { position }, 1f, false, null, "transport-test",
                        PlayerPlayButtonType.Default, false, false, {}, DefaultDarkColorPalette)
                }
            }
        }
        for (variant in listOf(false, true)) for (glass in listOf(false, true)) {
            compose.runOnIdle { modern.value = variant; preferences.edit().putBoolean(glassEnabledKey, glass).commit() }
            for (hasPrevious in listOf(false, true)) {
                compose.runOnIdle { previousExists = hasPrevious; position = if (hasPrevious) 4000L else 0L }
                compose.onAllNodes(hasClickAction())[if (variant) 0 else 1].performTouchInput { click() }
            }
        }
        verify(exactly = 8) { player.seekTo(0L) }
        verify(exactly = 0) { player.seekToPreviousMediaItem() }
    }

    @Test fun `native ribbed press keeps artwork and ripple inside the actual silhouette`() =
        playerTransportMaterialScenarios.`native ribbed press keeps artwork and ripple inside the actual silhouette`()

    @Test fun `ribbed and ordinary passive material route live player backdrop and respect area modes`() =
        playerTransportMaterialScenarios.`ribbed and ordinary passive material route live player backdrop and respect area modes`()

    @Test fun `transport retains native RGB while film alone controls coverage in live and tint renderers`() =
        playerTransportMaterialScenarios.`transport retains native RGB while film alone controls coverage in live and tint renderers`()

    @Test fun `actual Glass play and skip glyphs contrast with their painted plates over bright artwork`() =
        playerTransportMaterialScenarios.`actual Glass play and skip glyphs contrast with their painted plates over bright artwork`()

    @Test fun `actual Modern translucent plates retain native color without filled shadow pollution`() =
        playerTransportMaterialScenarios.`actual Modern translucent plates retain native color without filled shadow pollution`()

    @Test fun `Modern shadow darkens the outside while translucent interiors stay clear`() =
        playerTransportMaterialScenarios.`Modern shadow darkens the outside while translucent interiors stay clear`()

    @Test fun `actual Essential and Modern play plates are black in PureBlack mode with a colored nonblack palette`() =
        playerTransportMaterialScenarios.`actual Essential and Modern play plates are black in PureBlack mode with a colored nonblack palette`()

    @Test fun `Modern ribbed background gate follows transport override independently of shared actions`() =
        playerTransportMaterialScenarios.`Modern ribbed background gate follows transport override independently of shared actions`()

    @Test fun `small transport draws one bounded highlight and keeps its native hit slot fixed`() =
        playerTransportMaterialScenarios.`small transport draws one bounded highlight and keeps its native hit slot fixed`()

    @Test fun `small transport controls keep the contour envelope in contour only mode`() =
        playerTransportMaterialScenarios.`small transport controls keep the contour envelope in contour only mode`()

    @Test fun `small surface has one uniform film across glyph slot and overdraw`() =
        playerTransportMaterialScenarios.`small surface has one uniform film across glyph slot and overdraw`()

}
