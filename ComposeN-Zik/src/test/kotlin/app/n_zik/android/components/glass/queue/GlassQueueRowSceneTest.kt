package app.n_zik.android.components.glass.queue

import android.app.Application
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowView
import app.n_zik.android.core.metadata.EXPLICIT_PREFIX
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.GlassTintSource
import app.n_zik.android.components.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.components.glass.backdrop.Backdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.components.glass.material.LocalGlassBackdrop
import app.n_zik.android.components.song.EmptySongMetadataRule
import app.n_zik.android.ui.items.SongItem
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography
import app.n_zik.android.utils.preferences

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassQueueRowSceneTest {
    private val glassQueueRowPixelScenarios by lazy { GlassQueueRowPixelScenarios(compose) }

    // Retained RenderEffects need real window traversal before PixelCopy samples the surface.
    @get:Rule(order = 0)
    val nativeTraversal = object : ExternalResource() {
        private var animatorScale: String? = null

        override fun before() {
            if (Build.VERSION.SDK_INT >= 33) {
                val resolver = RuntimeEnvironment.getApplication().contentResolver
                animatorScale = Settings.Global.getString(resolver, Settings.Global.ANIMATOR_DURATION_SCALE)
                // The unused badge press shader uses an AGSL qualifier unsupported by Robolectric.
                Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
                ShadowView.setUseRealDrawTraversals(true)
            }
        }

        override fun after() {
            if (Build.VERSION.SDK_INT >= 33) {
                ShadowView.setUseRealDrawTraversals(false)
                Settings.Global.putString(RuntimeEnvironment.getApplication().contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE, animatorScale)
            }
        }
    }
    @get:Rule(order = 1) val songMetadata = EmptySongMetadataRule()
    @get:Rule(order = 2) val compose = createComposeRule()

    @Test fun `queue scene excludes its own handle and front peers while retaining objects behind it`() {
        var scene: QueueRowScene? = null
        var underlay: Backdrop? = null
        val elevated = mutableStateOf(-1)
        val material = mutableStateOf(true)
        val settings = GlassSettings(enabled = true, film = 1f, rim = 0f, blur = 0f,
            vibrancy = 0f, depth = 0f, amount = 0f)
        compose.setContent {
            val shape = RoundedCornerShape(12.dp)
            val player = rememberCanvasBackdrop { drawRect(Color.Red) }
            CompositionLocalProvider(LocalAppearance provides Appearance(DefaultDarkColorPalette,
                Typography.fallback, shape, shape, shape), LocalGlassBackdrop provides player) {
                androidx.compose.foundation.layout.Column {
                    GlassQueuePanel(Modifier.size(180.dp, 80.dp), settings) {
                        val base = rememberQueueRowGlassBackdrop(Color.Transparent, settings)
                        val registry = LocalQueueRowScene.current
                        SideEffect { scene = registry; underlay = base }
                        QueueGlassRowObjects(0, elevated.value == 0) {
                            Box(Modifier.offset(140.dp, 28.dp).size(24.dp).glassQueueObjectBackdrop()) {
                                app.n_zik.android.components.ui.buttons.IconButton(
                                    icon = app.n_zik.android.R.drawable.reorder, color = Color.Green, onClick = {})
                            }
                            CompositionLocalProvider(LocalQueueRowBackdrop provides base) {
                                GlassSongRowSurface(Color.Transparent, Color.Blue.copy(alpha = .4f), shape, settings,
                                    useNowPlayingMaterial = material.value, paintBackground = false) { surface ->
                                    Box(Modifier.size(180.dp, 80.dp).clip(shape).then(surface))
                                }
                            }
                        }
                        QueueGlassRowObjects(1, elevated.value == 1) {
                            // The consuming row's sibling handle shares its exclusion owner.
                            Box(Modifier.offset(112.dp, 28.dp).size(24.dp).glassQueueObjectBackdrop()) {
                                app.n_zik.android.components.ui.buttons.IconButton(
                                    icon = app.n_zik.android.R.drawable.reorder, color = Color.Cyan, onClick = {})
                            }
                            CompositionLocalProvider(LocalQueueRowBackdrop provides base) {
                            GlassSongRowSurface(Color.Transparent, null, shape, settings,
                                useNowPlayingMaterial = false, paintBackground = false) { surface ->
                                Box(Modifier.size(180.dp, 80.dp).then(surface))
                            }
                            }
                        }
                        QueueGlassRowObjects(2) {
                            Box(Modifier.offset(80.dp, 28.dp).size(24.dp).glassQueueObjectBackdrop()) {
                                app.n_zik.android.components.ui.buttons.IconButton(
                                    icon = app.n_zik.android.R.drawable.reorder, color = Color.Magenta, onClick = {})
                            }
                        }
                    }
                    Box(Modifier.size(180.dp, 80.dp).testTag("queue.handle.source").drawBehind {
                        val row = scene?.rows?.lastOrNull { it.owner?.order == 1 }
                        val base = underlay
                        if (row != null && base != null) with(row.source(base)) {
                            drawBackdrop(this@drawBehind, row.foreground.layerCoordinates, null)
                        }
                    })
                }
            }
        }
        compose.waitForIdle()
        fun pixels() = compose.onNodeWithTag("queue.handle.source").captureToImage().toPixelMap()
        fun count(image: PixelMap, expected: Color): Int {
            var found = 0
            for (y in 0 until image.height) for (x in 0 until image.width) {
                val color = image[x, y]
                if (kotlin.math.abs(color.red - expected.red) < .1f &&
                    kotlin.math.abs(color.green - expected.green) < .1f &&
                    kotlin.math.abs(color.blue - expected.blue) < .1f) found++
            }
            return found
        }
        var image = pixels()
        assertTrue("the lower peer's real reorder glyph remains behind the consumer", count(image, Color.Green) > 0)
        assertEquals("the consuming row cannot reflect its own sibling handle", 0, count(image, Color.Cyan))
        assertEquals("a higher peer cannot appear behind the consumer", 0, count(image, Color.Magenta))
        glassQueueRowPixelScenarios.assertPixel("the lower material preserves its rounded corner", Color.Red, image, 178, 78)
        compose.runOnIdle { material.value = false }
        image = pixels()
        assertTrue("the native lower highlight remains behind its reorder glyph", count(image, Color.Green) > 0)
        glassQueueRowPixelScenarios.assertPixel("the native lower highlight keeps the same clipped corner", Color.Red, image, 178, 78)
        compose.runOnIdle { elevated.value = 0 }
        image = pixels()
        assertEquals("a dragged peer is now in front, even with a lower list index", 0, count(image, Color.Green))
        compose.runOnIdle { elevated.value = 1 }
        image = pixels()
        assertTrue("the consuming dragged row now sees the formerly higher peer below it", count(image, Color.Magenta) > 0)
        assertEquals("raising the consumer never exposes its own handle", 0, count(image, Color.Cyan))
    }

    @Test fun `row scene clips a scrolled neighbor to the real list viewport`() {
        var scene: QueueRowScene? = null
        var underlay: Backdrop? = null
        var probeCoordinates: LayoutCoordinates? = null
        val settings = GlassSettings(source = GlassTintSource.None, film = 0f, rim = 0f)
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            val player = rememberCanvasBackdrop { drawRect(Color.Red) }
            CompositionLocalProvider(LocalAppearance provides Appearance(DefaultDarkColorPalette,
                Typography.fallback, shape, shape, shape), LocalGlassBackdrop provides player) {
                Box(Modifier.size(180.dp, 160.dp)) {
                    GlassQueuePanel(Modifier.offset(y = 40.dp).size(180.dp, 80.dp), settings) {
                        val base = rememberQueueRowGlassBackdrop(Color.Transparent, settings)
                        val registry = LocalQueueRowScene.current
                        SideEffect { scene = registry; underlay = base }
                        CompositionLocalProvider(LocalQueueRowBackdrop provides base) {
                            val state = rememberLazyListState(initialFirstVisibleItemScrollOffset = 20)
                            LazyColumn(state = state, modifier = Modifier.size(180.dp, 80.dp).glassQueueListBackdrop(state)) {
                                items(3) { index ->
                                    QueueGlassRowObjects(index) {
                                        GlassSongRowSurface(Color.Transparent, null, shape, settings,
                                            useNowPlayingMaterial = false, paintBackground = false) { surface ->
                                            Box(Modifier.size(180.dp, 80.dp).then(surface).background(if (index == 0) Color.Green else Color.Blue))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Box(Modifier.size(180.dp, 160.dp).testTag("queue.outside.viewport")
                        .onGloballyPositioned { probeCoordinates = it }.drawBehind {
                            val row = scene?.rows?.firstOrNull { it.owner?.order == 1 }
                            val base = underlay
                            if (row != null && base != null) with(row.source(base)) {
                                // Match an optical consumer's revision read so the initial empty
                                // layer is redrawn once the lazy row publishes its first recording.
                                @Suppress("UNUSED_VARIABLE") val revision = contentVersion
                                drawBackdrop(this@drawBehind, probeCoordinates, null)
                            }
                        })
                }
            }
        }
        compose.waitForIdle()
        // A semantic idle alone need not draw the lazy list in the native test renderer.
        compose.onNodeWithTag("queue.outside.viewport").captureToImage()
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue("The real preceding row must have a ready recording: " +
                scene?.rows?.map { "${it.owner?.order}: ${it.bounds}, ready=${it.foreground.hasRecording}" },
                scene?.rows?.any { it.owner?.order == 0 && it.foreground.hasRecording } == true)
        }
        val image = compose.onNodeWithTag("queue.outside.viewport").captureToImage().toPixelMap()
        glassQueueRowPixelScenarios.assertPixel("the visible part of the scrolled neighbor is actually sampled", Color.Green, image, 80, 60,
            logicalHeight = 160)
        glassQueueRowPixelScenarios.assertPixel("offscreen row foreground cannot leak above the panel viewport", Color.Red, image, 80, 30,
            logicalHeight = 160)
    }

    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test fun `normal spaced real queue row source excludes its own artwork and badge`() {
        songMetadata.stub()
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        context.preferences.edit().clear().putBoolean(app.n_zik.android.utils.disableScrollingTextKey, true).commit()
        val player = io.mockk.mockk<androidx.media3.common.Player>(relaxed = true)
        io.mockk.every { player.currentMediaItem } returns androidx.media3.common.MediaItem.Builder().setMediaId("local:current").build()
        val binder = io.mockk.mockk<app.n_zik.android.playback.services.PlayerServiceModern.Binder>(relaxed = true)
        io.mockk.every { binder.player } returns player
        io.mockk.every { binder.playerUpdateTrigger } returns kotlinx.coroutines.flow.MutableStateFlow(0)
        var scene: QueueRowScene? = null
        var underlay: Backdrop? = null
        val settings = GlassSettings(source = GlassTintSource.None, blur = 0f, depth = 0f,
            amount = 0f, film = 0f, rim = 0f, areaModes = mapOf(
                GlassArea.NowPlaying to GlassAreaMode.GlassOnly,
                GlassArea.ActionButtons to GlassAreaMode.GlassOnly))
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            val playerSource = rememberCanvasBackdrop { drawRect(Color.Red) }
            CompositionLocalProvider(LocalAppearance provides Appearance(DefaultDarkColorPalette,
                Typography.fallback, shape, shape, shape), app.n_zik.android.LocalPlayerServiceBinder provides binder,
                LocalGlassPreviewSettings provides settings, LocalGlassBackdrop provides playerSource) {
                androidx.compose.foundation.layout.Column {
                    GlassQueuePanel(Modifier.size(280.dp, 180.dp), settings) {
                        val rowUnderlay = rememberQueueRowGlassBackdrop(Color.Transparent, settings)
                        val rowScene = LocalQueueRowScene.current
                        SideEffect { scene = rowScene; underlay = rowUnderlay }
                        CompositionLocalProvider(LocalQueueRowBackdrop provides rowUnderlay) {
                            LazyColumn(Modifier.size(280.dp, 180.dp)) {
                                items(2) { index ->
                                    SongItem(
                                        app.n_zik.android.models.Song(if (index == 0) "local:neighbor" else "local:current",
                                            "${EXPLICIT_PREFIX}Current", "Artist", "1:00", null),
                                        showThumbnail = false, isLiked = true, inPlaylist = false,
                                        backgroundColor = Color.Transparent,
                                        thumbnailOverlay = { Box(Modifier.size(48.dp).background(Color.Green)) })
                                }
                            }
                        }
                    }
                    Box(Modifier.size(280.dp, 80.dp).testTag("real.queue.source").drawBehind {
                        val row = scene?.rows?.lastOrNull()
                        val base = underlay
                        if (row != null && base != null) with(row.source(base)) {
                            drawBackdrop(this@drawBehind, row.foreground.layerCoordinates, null)
                        }
                    })
                }
            }
        }
        compose.waitForIdle()
        val image = compose.onNodeWithTag("real.queue.source").captureToImage().toPixelMap()
        glassQueueRowPixelScenarios.assertPixel("own artwork never echoes in its backdrop", Color.Red, image, 40, 20)
        repeat(3) {
            compose.mainClock.advanceTimeByFrame()
            glassQueueRowPixelScenarios.assertPixel("real row source continues to exclude its explicit badge and artwork", Color.Red,
                compose.onNodeWithTag("real.queue.source").captureToImage().toPixelMap(), 40, 20)
        }
    }

    @Test fun `retained optical queue row follows draw only foreground changes without recomposition`() =
        glassQueueRowPixelScenarios.`retained optical queue row follows draw only foreground changes without recomposition`()

    @Test
    // Robolectric's SDK 26-34 native renderer uses Android 31 Skia, which lacks child shader eval.
    // SDK 35 exercises the real lens program (robolectric/robolectric#9691).
    @Config(sdk = [35])
    fun `retained queue with two current occurrences keeps optics finite badge export and foreground sharp`() =
        glassQueueRowPixelScenarios.`retained queue with two current occurrences keeps optics finite badge export and foreground sharp`()

    @Test
    fun `selected glass follows objects behind it without echoing its own moving foreground`() =
        glassQueueRowPixelScenarios.`selected glass follows objects behind it without echoing its own moving foreground`()

    @Test
    fun `queue role film retains native highlight alpha and scene objects at full film then settles idle`() =
        glassQueueRowPixelScenarios.`queue role film retains native highlight alpha and scene objects at full film then settles idle`()

}
