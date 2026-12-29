package app.n_zik.android.design.items

import java.util.concurrent.TimeUnit

import android.app.Application
import android.graphics.drawable.RippleDrawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.design.feedback.HorizontallyInsetShape
import app.n_zik.android.design.feedback.ShapedPressFeedback
import app.n_zik.android.design.glass.feedback.GlassRippleProvider
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.layout.adaptiveThumbnailContent
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.theme.options.LibraryDisplay
import app.n_zik.android.feature.metadata.components.insights.RelatedArtistRow
import app.n_zik.android.feature.player.components.lyrics.karaoke.KaraokePressShape
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MediaItemRippleTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun feedbackIsInsetWithoutClippingContentOrReducingTheClickTarget() {
        var clicks = 0
        compose.setContent {
            Box(
                Modifier.size(100.dp, 48.dp).testTag("media-item").clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = SolidFeedback(HorizontallyInsetShape(RectangleShape)),
                    onClick = { clicks++ },
                ),
            ) {
                Box(Modifier.fillMaxSize().background(Color.Blue))
            }
        }
        val item = compose.onNodeWithTag("media-item")
        val pixels = item.captureToImage().toPixelMap()
        val centerY = pixels.height / 2
        assertEquals(Color.Blue, pixels[0, centerY])
        assertEquals(Color.Blue, pixels[pixels.width / 20, centerY])
        assertEquals(Color.Red, pixels[pixels.width / 14, centerY])
        assertEquals(Color.Red, pixels[pixels.width / 2, centerY])
        assertEquals(Color.Blue, pixels[pixels.width - 1, centerY])

        item.performTouchInput { click(Offset(1f, center.y)) }
        compose.runOnIdle { assertEquals(1, clicks) }
    }

    @Test
    fun `karaoke keeps full seek bounds while the feedback follows the padded live line shape`() {
        var clicks = 0
        val shape = mutableStateOf<Shape>(RectangleShape)
        compose.setContent {
            Box(
                Modifier.size(160.dp, 48.dp).testTag("line").clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = SolidFeedback(KaraokePressShape(shape.value)),
                    onClick = { clicks++ },
                ),
            ) {
                Box(Modifier.fillMaxSize().background(Color.Blue))
            }
        }
        val line = compose.onNodeWithTag("line")
        val square = line.captureToImage().toPixelMap()
        val x = square.width / 5 + square.width / 40
        val y = square.height / 6
        assertEquals(Color.Blue, square[square.width / 6, square.height / 2])
        assertEquals(Color.Blue, square[square.width / 2, square.height / 24])
        assertEquals(Color.Red, square[x, y])

        compose.runOnIdle { shape.value = CircleShape }
        val rounded = line.captureToImage().toPixelMap()
        assertEquals(Color.Blue, rounded[x, y])
        assertEquals(Color.Red, rounded[rounded.width / 2, rounded.height / 2])
        line.performTouchInput { click(Offset(1f, center.y)) }
        compose.runOnIdle { assertEquals(1, clicks) }
    }

    @Test
    @Config(sdk = [32])
    @OptIn(ExperimentalFoundationApi::class)
    @UnstableApi
    fun `song selection keeps its own 48 dp target and only draws the active Glass feedback`() {
        val settings = mutableStateOf(GlassSettings(jellyEnabled = false))
        val song = Song.makePlaceholder(LOCAL_KEY_PREFIX + "7")
        lateinit var selector: ItemSelector<Song>
        var plays = 0
        compose.setContent {
            CompositionLocalProvider(
                LocalAppearance provides Appearance.restore(listOf(null, null, 0f, 48f, 0f)),
                LocalGlassPreviewSettings provides settings.value,
            ) {
                GlassRippleProvider(settings.value) {
                    selector = ItemSelector<Song>()
                    SongItem(
                        song = song,
                        itemSelector = selector,
                        backgroundColor = Color.Black,
                        showThumbnail = false,
                        observeLikeState = false,
                        observeStoredMetadata = false,
                        inPlaylist = false,
                        onClick = { plays++ },
                    )
                }
            }
        }
        compose.runOnIdle { selector.isActive = true }
        val label = ApplicationProvider.getApplicationContext<Application>().getString(R.string.common_action_select)
        val checkbox = compose.onNodeWithContentDescription(label)
        checkbox.assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp).assertIsOff()
        for (active in listOf(true, false)) {
            compose.runOnIdle { settings.value = settings.value.copy(rippleEnabled = active) }
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            val idle = checkbox.captureToImage().toPixelMap()
            checkbox.performTouchInput { down(center) }
            shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(240)
            val pixels = checkbox.captureToImage().toPixelMap()
            checkbox.performTouchInput { cancel() }
            compose.mainClock.autoAdvance = true
            val x = pixels.width / 8
            val y = pixels.height / 2
            assertEquals(idle[2, 2], pixels[2, 2])
            if (active) assertTrue(pixels[x, y].red > idle[x, y].red + .03f)
            else assertEquals(idle[x, y], pixels[x, y])

            checkbox.performTouchInput { click(Offset(1f, 1f)) }
            if (active) checkbox.assertIsOn() else checkbox.assertIsOff()
            compose.runOnIdle {
                assertEquals(active, selector.isSelected(song, Song::id))
                assertEquals(0, plays)
            }
        }
    }

    @Test
    @Config(sdk = [32], qualifiers = "w360dp-h800dp-mdpi")
    fun `history covers keep square corners in native and Glass cards without filling the gutter`() {
        val glass = mutableStateOf(false)
        val artist = mutableStateOf(false)
        val enabled = mutableStateOf(true)
        var plays = 0
        lateinit var root: View
        compose.setContent {
            root = LocalView.current.rootView
            val appearance = if (artist.value) appearance(48f, 0f) else appearance(0f, 48f)
            mediaScene(appearance, glass.value) {
                val modifier = Modifier.testTag("card").clipMediaItem().clickable(enabled = enabled.value) { plays++ }
                historyCard(artist.value, modifier)
            }
        }
        val card = compose.onNodeWithTag("card")
        for (isGlass in listOf(false, true)) for (isArtist in listOf(false, true)) {
            compose.runOnIdle {
                glass.value = isGlass
                artist.value = isArtist
            }
            val idle = card.captureToImage().toPixelMap()
            val pressed = if (isGlass) heldCard(card) else compose.nativeMediaFeedback(card, root)
            for (x in listOf(17, 122)) {
                assertEquals(Color.Blue, idle[x, 9])
                assertTrue("corner x=$x glass=$isGlass artist=$isArtist", pressed[x, 9] != idle[x, 9])
            }
            assertTrue("history inset", pressed[20, 10] != idle[20, 10])
            assertEquals(Color.Black, pressed[14, 9])
            assertEquals(Color.Black, pressed[2, 60])
            card.performTouchInput { click(Offset(17f, 9f)) }
        }
        compose.runOnIdle { enabled.value = false }
        assertEquals(Color.Blue, heldCard(card)[17, 9])
        card.performTouchInput { click() }
        compose.runOnIdle { assertEquals(4, plays) }
    }

    @Composable
    private fun historyCard(artist: Boolean, modifier: Modifier) {
        val cover: @Composable () -> Unit = { Box(Modifier.fillMaxSize().background(Color.Blue)) }
        if (artist) {
            ArtistItem(
                thumbnailUrl = null, name = "Artist", subscribersCount = null, thumbnailSizeDp = 108.dp,
                alternative = true, disableScrollingText = true, modifier = modifier, thumbnailOverlay = cover,
            )
        } else {
            AlbumItem(
                thumbnailUrl = null, title = "Album", authors = null, year = null, thumbnailSizeDp = 108.dp,
                alternative = true, disableScrollingText = true, modifier = modifier, thumbnailOverlay = cover,
            )
        }
    }

    @Test
    @Config(sdk = [32], qualifiers = "w360dp-h800dp-mdpi")
    @OptIn(ExperimentalFoundationApi::class)
    @UnstableApi
    fun `song grid and detailed row keep the overlay and feedback on the square cover`() {
        val display = mutableStateOf(LibraryDisplay.GRID)
        val song = Song.makePlaceholder(LOCAL_KEY_PREFIX + "7")
        var plays = 0
        compose.setContent {
            mediaScene(appearance(0f, 48f), glass = true) {
                SongItem(
                    song = song, modifier = Modifier.width(180.dp).testTag("song"),
                    backgroundColor = Color.Black, observeLikeState = false, observeStoredMetadata = false,
                    thumbnailOverlay = { Box(Modifier.fillMaxSize().background(Color.Blue)) },
                    display = display.value, inPlaylist = false, onClick = { plays++ },
                )
            }
        }
        val row = compose.onNodeWithTag("song")
        for (layout in listOf(LibraryDisplay.GRID, LibraryDisplay.DETAILED)) {
            compose.runOnIdle { display.value = layout }
            val x = if (layout.isGrid) 9 else 17
            val idle = row.captureToImage().toPixelMap()
            val y = if (layout.isGrid) 9 else idle.height / 2 - 39
            assertEquals(Color.Blue, idle[x, y])
            val pressed = heldCard(row)
            assertTrue("song $layout", pressed[x, y] != idle[x, y])
            assertEquals(Color.Black, pressed[2, idle.height / 2])
            row.performTouchInput { click(Offset(x.toFloat(), y.toFloat())) }
        }
        compose.runOnIdle { assertEquals(2, plays) }
    }

    @Test
    @Config(sdk = [32], qualifiers = "w360dp-h800dp-mdpi")
    fun `song grids videos and detailed lists extend the feedback only over the actual artwork`() {
        val song = MediaArtwork(RectangleShape, Dp.Unspecified, card = true, side = 8.dp)
        val video = MediaArtwork(RectangleShape, 108.dp, card = true, height = 60.dp)
        val detail = MediaArtwork(RectangleShape, 80.dp, card = false)
        val artwork = mutableStateOf(song)
        val rtl = mutableStateOf(false)
        val background = HorizontallyInsetShape(appearance(0f, 48f).uiRoundnessShape)
        compose.setContent {
            val direction = if (rtl.value) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Box(
                    Modifier.size(140.dp, if (artwork.value.card) 168.dp else 96.dp).testTag("geometry")
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = SolidFeedback(background.withMediaArtwork(artwork.value)),
                            onClick = {},
                        ),
                ) { Box(Modifier.fillMaxSize().background(Color.Blue)) }
            }
        }
        val item = compose.onNodeWithTag("geometry")
        for (sample in listOf(song, video, detail)) for (mirrored in listOf(false, true)) {
            compose.runOnIdle {
                artwork.value = sample
                rtl.value = mirrored
            }
            val x = if (sample == song) 9 else 17
            val edge = if (mirrored) 139 - x else x
            val pixels = item.captureToImage().toPixelMap()
            assertEquals(Color.Red, pixels[edge, 9])
            assertEquals(Color.Blue, pixels[edge, 5])
            assertEquals(Color.Blue, pixels[2, pixels.height / 2])
            if (sample == detail) assertEquals(Color.Blue, pixels[139 - edge, 9])
            compose.runOnIdle { artwork.value = sample.copy(shape = CircleShape) }
            assertEquals(Color.Blue, item.captureToImage().toPixelMap()[edge, 9])
        }
    }

    @Test
    fun `constrained search cards stay square and center while videos retain their own height`() {
        val search = MediaArtwork(RectangleShape, 160.dp, card = true, centered = true)
        val video = search.copy(height = 90.dp, centered = false)
        for (direction in LayoutDirection.entries) {
            val density = Density(1f)
            val small = Size(140f, 190f)
            assertEquals(Rect(16f, 8f, 124f, 116f), search.bounds(small, direction, density))
            assertEquals(Rect(30f, 8f, 190f, 168f), search.bounds(Size(220f, 190f), direction, density))
            assertEquals(Rect(16f, 8f, 124f, 98f), video.bounds(small, direction, density))
        }
    }

    @Test
    fun `outlines reuse a single measurement and follow size density and direction changes`() {
        val ui = appearance(0f, 48f).uiRoundnessShape
        val artwork = MediaArtwork(RectangleShape, 80.dp, card = false)
        val size = Size(180f, 96f)
        val shape = MediaArtworkShape(HorizontallyInsetShape(ui), artwork)
        val first = shape.createOutline(size, LayoutDirection.Ltr, Density(1f))
        assertTrue(first === shape.createOutline(size, LayoutDirection.Ltr, Density(1f)))
        val mirrored = shape.createOutline(size, LayoutDirection.Rtl, Density(1f))
        assertTrue(first !== mirrored)
        val scaled = shape.createOutline(size, LayoutDirection.Rtl, Density(2f))
        assertTrue(mirrored !== scaled)
        assertTrue(scaled !== shape.createOutline(Size(180f, 150f), LayoutDirection.Rtl, Density(2f)))
        val centered = artwork.copy(width = 40.dp, height = 40.dp)
        val contained = MediaArtworkShape(ui, centered).createOutline(size, LayoutDirection.Ltr, Density(1f))
        assertTrue(contained is Outline.Rounded)
        assertEquals(84f, artwork.bounds(size, LayoutDirection.Rtl, Density(1f)).left, 0f)
        assertEquals(64f, artwork.bounds(size, LayoutDirection.Rtl, Density(2f)).height, 0f)
    }

    @Test
    @Config(sdk = [32], qualifiers = "w360dp-h800dp-mdpi")
    fun `related artist leading artwork follows its own radius in both directions`() {
        val rtl = mutableStateOf(false)
        val square = mutableStateOf(true)
        var visits = 0
        compose.setContent {
            val direction = if (rtl.value) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                mediaScene(appearance(48f, if (square.value) 0f else 48f), glass = true) {
                    RelatedArtistRow(
                        artist = Artist("artist", "Artist"), relationType = "Related", onClick = { visits++ },
                        modifier = Modifier.width(180.dp).testTag("related"),
                    )
                }
            }
        }
        val row = compose.onNodeWithTag("related")
        for (mirrored in listOf(false, true)) {
            compose.runOnIdle {
                rtl.value = mirrored
                square.value = true
            }
            val x = if (mirrored) 178 else 1
            val idle = row.captureToImage().toPixelMap()
            val y = idle.height / 2 - 19
            assertTrue(idle[x, y] != Color.Black)
            assertTrue(heldCard(row)[x, y] != idle[x, y])
            row.performTouchInput { click(Offset(x.toFloat(), y.toFloat())) }
            compose.runOnIdle { square.value = false }
            assertEquals(Color.Black, row.captureToImage().toPixelMap()[x, y])
        }
        compose.runOnIdle { assertEquals(2, visits) }
    }

    @Test
    @UnstableApi
    @Config(sdk = [32], qualifiers = "w360dp-h800dp-mdpi")
    fun `playlist shimmer uses thumbnail roundness independently of the UI`() {
        val radius = mutableStateOf(0f)
        compose.setContent {
            mediaScene(appearance(radius.value, 48f), glass = true) {
                Box(Modifier.width(280.dp).testTag("playlist")) {
                    adaptiveThumbnailContent(isLoading = true, url = null)()
                }
            }
        }
        val playlist = compose.onNodeWithTag("playlist")
        val square = playlist.captureToImage().toPixelMap()
        assertTrue(square[86, 17] != Color.Black)
        assertEquals(square[140, 50], square[86, 17])
        compose.runOnIdle { radius.value = 48f }
        val circle = playlist.captureToImage().toPixelMap()
        assertEquals(Color.Black, circle[86, 17])
        assertEquals(square[140, 50], circle[140, 50])
    }

    private fun appearance(cover: Float, artist: Float) = Appearance.restore(listOf(null, null, cover, 48f, artist))

    @Composable
    private fun mediaScene(appearance: Appearance, glass: Boolean, content: @Composable () -> Unit) {
        val settings = GlassSettings(enabled = glass, jellyEnabled = false)
        CompositionLocalProvider(
            LocalAppearance provides appearance,
            LocalContentColor provides Color.White,
            LocalGlassPreviewSettings provides settings,
        ) {
            GlassRippleProvider(settings) {
                Box(Modifier.background(Color.Black)) { content() }
            }
        }
    }

    private fun heldCard(item: SemanticsNodeInteraction): PixelMap {
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        item.performTouchInput { down(center) }
        shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(300)
        val pixels = item.captureToImage().toPixelMap()
        item.performTouchInput { cancel() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        return pixels
    }

    private data class SolidFeedback(val shape: Shape) : IndicationNodeFactory {
        override fun create(interactionSource: InteractionSource): DelegatableNode =
            ShapedPressFeedback(SolidFeedbackNode(), shape)
    }

    private class SolidFeedbackNode : Modifier.Node(), DrawModifierNode {
        override fun ContentDrawScope.draw() {
            drawContent()
            drawRect(Color.Red)
        }
    }
}

/** Robolectric captures the native indication's hover layer, but not the hardware press animation. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeContentTestRule.nativeMediaFeedback(item: SemanticsNodeInteraction, root: View): PixelMap {
    waitForIdle()
    mainClock.autoAdvance = false
    item.performMouseInput { enter(center) }
    mainClock.advanceTimeBy(300)
    val pixels = item.captureToImage().toPixelMap()
    item.performMouseInput { exit() }
    mainClock.advanceTimeBy(300)
    item.performTouchInput { down(center) }
    shadowOf(Looper.getMainLooper()).idleFor(150, TimeUnit.MILLISECONDS)
    mainClock.advanceTimeBy(300)
    runOnIdle {
        val active = platformRipples(root).filter { android.R.attr.state_pressed in it.state }
        assertEquals(1, active.size)
        assertEquals(pixels.width, active.single().bounds.width())
        assertEquals(pixels.height, active.single().bounds.height())
    }
    item.performTouchInput { cancel() }
    mainClock.autoAdvance = true
    waitForIdle()
    return pixels
}

private fun platformRipples(view: View): List<RippleDrawable> = listOfNotNull(view.background as? RippleDrawable) +
    if (view is ViewGroup) (0 until view.childCount).flatMap { platformRipples(view.getChildAt(it)) } else emptyList()
