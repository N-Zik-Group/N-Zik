package app.n_zik.android.design.menu.info

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.overlay.GlassMenuHostState
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.GlassStore
import app.n_zik.android.design.glass.policy.GlassTintSource
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.menu.sheet.LocalMenuSheetSurface
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.feature.info.screen.VideoOrSongInfoResult
import app.n_zik.android.feature.info.screen.VideoOrSongInfoScreen
import app.n_zik.android.feature.info.screen.informationPlaybackAction
import app.n_zik.android.feature.info.screen.loadVideoOrSongInfo
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.DefaultLightColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.PureBlackColorPalette
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InformationMenuSurfaceTest {
    @get:Rule val composeRule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var previousProfile: String? = null

    @Test
    fun `title play becomes available when the service reconnects inside the information sheet`() {
        val connection = mutableStateOf<PlayerServiceModern.Binder?>(null)
        var action: (() -> Unit)? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerServiceBinder provides connection.value) {
                val play = informationPlaybackAction { MediaItem.EMPTY }
                SideEffect { action = play }
            }
        }
        composeRule.runOnIdle { assertEquals(null, action) }
        val connected = mockk<PlayerServiceModern.Binder>()
        every { connected.player } returns mockk(relaxed = true)
        composeRule.runOnIdle { connection.value = connected }
        composeRule.runOnIdle { org.junit.Assert.assertNotNull(action) }
        composeRule.runOnIdle { connection.value = null }
        composeRule.runOnIdle { assertEquals(null, action) }
    }

    private val backdrop = Color(0xFF00C853)

    @Before
    fun isolateProfile() {
        previousProfile = context.profilePreferences.getString(activeProfileKey, null)
        setActiveProfile("information_menu_surface_test", context)
        context.preferences.edit().clear().commit()
        GlassStore(context).reset()
    }

    @After
    fun restoreProfile() {
        unmockkAll()
        context.preferences.edit().clear().commit()
        GlassStore(context).reset()
        context.profilePreferences.edit().putString(activeProfileKey, previousProfile).commit()
    }

    @Test
    @Config(sdk = [32])
    fun `statistics card samples the painted information body and its live film`() {
        val film = mutableStateOf(.45f)
        val page = mutableStateOf(Color.Blue)
        lateinit var view: View
        composeRule.setContent {
            view = LocalView.current
            val source = rememberCanvasBackdrop { drawRect(page.value) }
            val root = LocalView.current.rootView
            val host = remember(root, source) {
                GlassMenuHostState().apply { dialogs.windowRoot = root; backdrop = source }
            }
            val settings = GlassSettings(enabled = true, film = film.value, blur = 0f,
                depth = 0f, amount = 0f, rim = 0f, vibrancy = 0f, tintStrength = 0f)
            CompositionLocalProvider(
                LocalAppearance provides appearance(DefaultDarkColorPalette.copy(background0 = Color.Red)),
                LocalGlassBackdrop provides source,
                LocalGlassMaterialSource provides source,
                LocalGlassMenuHost provides host,
                LocalGlassPreviewSettings provides settings,
            ) {
                InformationMenuSurface(Modifier.size(240.dp, 160.dp)) {
                    Box(Modifier.fillMaxWidth().height(160.dp).background(informationMenuBodyColor())
                        .testTag("information.body")) {
                        InformationStatsCard(Modifier.size(100.dp, 80.dp).testTag("information.card"),
                            settings.copy(film = 0f)) {}
                    }
                }
            }
        }
        fun verify() {
            val card = composeRule.onNodeWithTag("information.card").fetchSemanticsNode().boundsInRoot
            val body = composeRule.onNodeWithTag("information.body").fetchSemanticsNode().boundsInRoot
            composeRule.runOnIdle {
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                try {
                    view.draw(Canvas(bitmap))
                    val reference = Color(bitmap.getPixel((body.right - 12).toInt(), card.center.y.toInt()))
                    val actual = Color(bitmap.getPixel(card.center.x.toInt(), card.center.y.toInt()))
                    assertEquals("statistics must include body red", reference.red, actual.red, .025f)
                    assertEquals("statistics must include body green", reference.green, actual.green, .025f)
                    assertEquals("statistics must include body blue", reference.blue, actual.blue, .025f)
                } finally { bitmap.recycle() }
            }
        }
        verify()
        composeRule.runOnIdle { film.value = .8f }
        verify()
        composeRule.runOnIdle { page.value = Color.Green }
        verify()
    }

    @Test
    fun `native information sections preserve theme colors and pitch black bands`() {
        context.preferences.edit().putBoolean(glassEnabledKey, false).commit()
        val palettes = listOf(
            DefaultDarkColorPalette to ColorPaletteMode.Dark,
            DefaultLightColorPalette to ColorPaletteMode.Light,
            ColorPalette.fallback.copy(background0 = Color(0xFF391D47), background1 = Color(0xFF693875)) to ColorPaletteMode.Dark,
            PureBlackColorPalette to ColorPaletteMode.PitchBlack,
            DefaultDarkColorPalette to ColorPaletteMode.PitchBlack,
        )
        val selected = mutableStateOf(0)
        var density = 1f
        composeRule.setContent {
            val palette = palettes[selected.value].first
            CompositionLocalProvider(LocalAppearance provides appearance(palette)) {
                density = LocalDensity.current.density
                Box(Modifier.size(300.dp).background(backdrop).testTag("information")) {
                    InformationMenuSurface {
                        Box(Modifier.fillMaxWidth().height(60.dp).background(informationMenuHeaderColor()))
                        Box(Modifier.fillMaxWidth().height(180.dp).background(informationMenuBodyColor()))
                    }
                }
            }
        }
        palettes.forEachIndexed { index, (palette, mode) ->
            composeRule.runOnIdle {
                context.preferences.edit().putString(colorPaletteModeKey, mode.name).commit()
                selected.value = index
            }
            val pixels = composeRule.onNodeWithTag("information").captureToImage().toPixelMap()
            val pitchBlack = mode == ColorPaletteMode.PitchBlack
            val header = if (pitchBlack) Color(0xFF1A1A1A) else palette.background1
            val body = if (pitchBlack) Color(0xFF101010) else palette.background0
            assertEquals(header.toArgb(), pixels[pixels.width / 2, (30 * density).toInt()].toArgb())
            assertEquals(body.toArgb(), pixels[pixels.width / 2, (120 * density).toInt()].toArgb())
        }
    }

    @Test
    fun `glass information sections each paint only one translucent film`() {
        context.preferences.edit().putBoolean(glassEnabledKey, true)
            .putString(colorPaletteModeKey, ColorPaletteMode.PitchBlack.name).commit()
        var density = 1f
        var header = Color.Unspecified
        var body = Color.Unspecified
        var ownsSurface = false
        val showReference = mutableStateOf(false)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance(PureBlackColorPalette)) {
                density = LocalDensity.current.density
                Box(Modifier.size(300.dp).background(backdrop).testTag("information")) {
                    if (showReference.value) Column {
                        Box(Modifier.fillMaxWidth().height(60.dp).background(header))
                        Box(Modifier.fillMaxWidth().height(180.dp).background(body))
                    } else InformationMenuSurface {
                        ownsSurface = LocalMenuSheetSurface.current
                        header = informationMenuHeaderColor()
                        body = informationMenuBodyColor()
                        Box(Modifier.fillMaxWidth().height(60.dp).background(header))
                        Box(Modifier.fillMaxWidth().height(180.dp).background(body))
                    }
                }
            }
        }
        composeRule.runOnIdle { assertEquals(true, ownsSurface) }
        val pixels = composeRule.onNodeWithTag("information").captureToImage().toPixelMap()
        composeRule.runOnIdle { showReference.value = true }
        val reference = composeRule.onNodeWithTag("information").captureToImage().toPixelMap()
        assertEquals(reference[pixels.width / 2, (30 * density).toInt()].toArgb(),
            pixels[pixels.width / 2, (30 * density).toInt()].toArgb())
        assertEquals(reference[pixels.width / 2, (120 * density).toInt()].toArgb(),
            pixels[pixels.width / 2, (120 * density).toInt()].toArgb())
        assertNotEquals(Color(0xFF101010).toArgb(), body.toArgb())
    }

    @Test
    fun `opaque custom glass keeps information text readable on both bands`() {
        var headerInk = Color.Unspecified
        var bodyInk = Color.Unspecified
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppearance provides appearance(DefaultLightColorPalette),
                LocalGlassPreviewSettings provides GlassSettings(
                    enabled = true,
                    source = GlassTintSource.Custom,
                    customColor = Color.Black.toArgb(),
                    tintStrength = 1f,
                    film = 1f,
                    rim = 0f,
                ),
            ) {
                InformationMenuSurface {
                    InformationMenuBand(film = informationMenuHeaderColor(), modifier = Modifier.height(60.dp)) {
                        val ink = colorPalette().text
                        SideEffect { headerInk = ink }
                    }
                    InformationMenuBand(film = informationMenuBodyColor(), modifier = Modifier.height(180.dp)) {
                        val ink = colorPalette().text
                        SideEffect { bodyInk = ink }
                    }
                }
            }
        }
        composeRule.runOnIdle {
            assertEquals(Color.White.toArgb(), headerInk.toArgb())
            assertEquals(Color.White.toArgb(), bodyInk.toArgb())
        }
    }

    @Test
    @Config(sdk = [32]) // The loading/interaction fixture does not exercise unsupported Robolectric AGSL.
    fun `actual information menu retains local title and playback after loading`() {
        context.preferences.edit().putBoolean(glassEnabledKey, true)
            .putString(colorPaletteModeKey, ColorPaletteMode.PitchBlack.name).commit()
        mockkStatic("app.n_zik.android.feature.info.screen.VideoOrSongInfoScreenKt")
        coEvery { loadVideoOrSongInfo(any(), any(), null) } returns VideoOrSongInfoResult(null, emptyList())
        var playCount = 0
        var backCount = 0
        var density = 1f
        var header = Color.Unspecified
        var body = Color.Unspecified
        val showReference = mutableStateOf(false)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance(PureBlackColorPalette)) {
                density = LocalDensity.current.density
                CompositionLocalProvider(LocalMenuSheetSurface provides true) {
                    header = informationMenuHeaderColor()
                    body = informationMenuBodyColor()
                }
                Box(Modifier.size(320.dp, 600.dp).background(backdrop).testTag("actual-information")) {
                    if (showReference.value) Column {
                        Box(Modifier.fillMaxWidth().height(100.dp).background(header))
                        Box(Modifier.fillMaxWidth().height(500.dp).background(body))
                    } else VideoOrSongInfoScreen(
                        videoId = "information-test", songTitle = "Local information song",
                        onNavigateUp = { backCount++ }, onClose = {}, onPlay = { playCount++ },
                    )
                }
            }
        }
        composeRule.waitUntil(10_000) {
            // DATA completes on a real dispatcher; apply its state update while the clock is frozen.
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onAllNodesWithText("Local information song").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Local information song").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(1, playCount) }
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_action_close)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.common_action_back))
            .assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(1, backCount) }
        val pixels = composeRule.onNodeWithTag("actual-information").captureToImage().toPixelMap()
        assertEquals(
            PureBlackColorPalette.text.toArgb(),
            pixels[pixels.width / 2, (20 * density).toInt()].toArgb(),
        )
        composeRule.runOnIdle { showReference.value = true }
        composeRule.mainClock.advanceTimeByFrame()
        val reference = composeRule.onNodeWithTag("actual-information").captureToImage().toPixelMap()
        val x = (8 * density).toInt()
        assertEquals("the legacy header must not stack a body film below its own film",
            reference[x, (50 * density).toInt()].toArgb(), pixels[x, (50 * density).toInt()].toArgb())
        assertEquals("the legacy body must not mask the shared glass with opaque black",
            reference[x, (550 * density).toInt()].toArgb(), pixels[x, (550 * density).toInt()].toArgb())
    }

    @Test
    @Config(sdk = [32])
    fun `information title follows the Listen Together guest lock while open`() {
        mockkStatic("app.n_zik.android.feature.info.screen.VideoOrSongInfoScreenKt")
        coEvery { loadVideoOrSongInfo(any(), any(), null) } returns VideoOrSongInfoResult(null, emptyList())
        val previousLock = listenTogetherGuestLock.value
        var playCount = 0
        try {
            composeRule.runOnIdle { listenTogetherGuestLock.value = true }
            composeRule.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance(DefaultDarkColorPalette)) {
                    VideoOrSongInfoScreen(
                        videoId = "information-guest-test",
                        songTitle = "Room track",
                        onNavigateUp = {},
                        onClose = {},
                        onPlay = { playCount++ },
                    )
                }
            }

            val title = composeRule.onNodeWithText("Room track")
            title.assertIsDisplayed().assertIsNotEnabled().performTouchInput { click() }
            composeRule.runOnIdle {
                assertEquals(0, playCount)
                listenTogetherGuestLock.value = false
            }
            title.assertIsEnabled().performClick()
            composeRule.runOnIdle {
                assertEquals(1, playCount)
                listenTogetherGuestLock.value = true
            }
            title.assertIsDisplayed().assertIsNotEnabled()
        } finally {
            composeRule.runOnIdle { listenTogetherGuestLock.value = previousLock }
        }
    }

    @Test
    fun `information for an on-device track does not show a connection error`() {
        val trackId = "${LOCAL_KEY_PREFIX}123"
        val artist = "Device artist"
        mockkStatic("app.n_zik.android.feature.info.screen.VideoOrSongInfoScreenKt")
        coEvery { loadVideoOrSongInfo(trackId, "", null) } returns
            VideoOrSongInfoResult(info = null, finalArtists = listOf("" to artist))
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance(DefaultDarkColorPalette)) {
                VideoOrSongInfoScreen(
                    videoId = trackId,
                    songTitle = "Device track",
                    onNavigateUp = {},
                    onClose = {},
                )
            }
        }

        composeRule.waitUntil(10_000) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onAllNodesWithText(artist).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(artist).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_load_failed_no_connection)).assertDoesNotExist()
    }

    private fun appearance(palette: ColorPalette): Appearance {
        val shape = RoundedCornerShape(24.dp)
        return Appearance(palette, Typography.fallback, shape, shape, shape)
    }
}
