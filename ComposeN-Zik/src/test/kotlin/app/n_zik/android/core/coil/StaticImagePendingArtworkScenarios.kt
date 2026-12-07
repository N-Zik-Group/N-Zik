package app.n_zik.android.core.coil

import android.app.Application
import android.graphics.Bitmap
import app.n_zik.android.enums.ColorPaletteMode
import app.n_zik.android.utils.colorPaletteModeKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.putEnum
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import coil3.request.crossfade
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import androidx.core.graphics.ColorUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.ColorPalette
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.DefaultLightColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.annotation.Config
import androidx.compose.ui.test.junit4.ComposeContentTestRule

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal class StaticImagePendingArtworkScenarios(
    private val compose: ComposeContentTestRule,
    private val context: Application,
) {

    fun `cache refreshes do not reroll pending remote facade shapes`() {
        val release = CompletableDeferred<Unit>()
        val requests = AtomicInteger()
        val draws = AtomicInteger()
        val source = mutableStateOf("https://example.test/first.png")
        val loader = ImageLoader.Builder(context).crossfade(false).components {
            add(object : Interceptor {
                override suspend fun intercept(chain: Interceptor.Chain): SuccessResult {
                    requests.incrementAndGet()
                    release.await()
                    return SuccessResult(Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888).asImage(),
                        chain.request, DataSource.NETWORK)
                }
            })
        }.build()
        mockkObject(ImageCacheFactory, Random.Default)
        every { ImageCacheFactory.LOADER } returns loader
        every { Random.Default.nextInt(staticImagePlaceholderVectors.size) } answers {
            draws.getAndIncrement() % staticImagePlaceholderVectors.size
        }
        try {
            compose.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance(DefaultDarkColorPalette)) {
                    Column {
                        ImageCacheFactory.Thumbnail(source.value, shape = null, modifier = Modifier.size(48.dp).testTag("stableThumbnail"))
                        ImageCacheFactory.AsyncImage(source.value, shape = null, modifier = Modifier.size(48.dp).testTag("stableAsync"))
                        ImageCacheFactory.SubcomposeImage(source.value, modifier = Modifier.size(48.dp).testTag("stableSubcompose"))
                        val painter = rememberImageLoadingViewportPainter(ImageCacheFactory.Painter(source.value))
                        Image(painter, null, Modifier.size(48.dp).imageLoadingViewport(painter).testTag("stablePainter"))
                    }
                }
            }
            compose.waitUntil { requests.get() >= 4 }
            compose.waitForIdle()
            val tags = listOf("stableThumbnail", "stableAsync", "stableSubcompose", "stablePainter")
            val initial = tags.associateWith { pixels(it) }
            assertEquals(4, draws.get())
            repeat(3) {
                compose.runOnIdle { ImageCacheFactory.refreshArtworkQuality() }
                compose.waitForIdle()
                assertEquals("Global cache/quality updates keep the same visual identities", 4, draws.get())
                tags.forEach { tag -> assertArrayEquals("Pending shape remains static: $tag", initial.getValue(tag), pixels(tag)) }
            }
            compose.runOnIdle { source.value = "https://example.test/second.png" }
            compose.waitForIdle()
            assertEquals("A different logical source still gets a fresh choice", 8, draws.get())
        } finally {
            loader.shutdown()
            unmockkObject(ImageCacheFactory, Random.Default)
        }
    }

    fun `pending model resolution and cache revisions keep the same local loading shape`() {
        val release = CompletableDeferred<Unit>()
        val requests = AtomicInteger()
        val draws = AtomicInteger()
        val model = mutableStateOf<String?>(null)
        val revision = mutableIntStateOf(0)
        val loader = ImageLoader.Builder(context).crossfade(false).components {
            add(object : Interceptor {
                override suspend fun intercept(chain: Interceptor.Chain): SuccessResult {
                    requests.incrementAndGet()
                    release.await()
                    return SuccessResult(Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888).asImage(),
                        chain.request, DataSource.NETWORK)
                }
            })
        }.build()
        mockkObject(ImageCacheFactory, Random.Default)
        every { ImageCacheFactory.LOADER } returns loader
        every { Random.Default.nextInt(staticImagePlaceholderVectors.size) } answers {
            draws.getAndIncrement() % staticImagePlaceholderVectors.size
        }
        try {
            compose.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance(DefaultDarkColorPalette)) {
                    Box(Modifier.size(48.dp, 96.dp)) {
                        ImageCacheFactory.LocalAsyncImage(model.value, null,
                            modifier = Modifier.size(48.dp, 96.dp).testTag("resolving"),
                            cacheKey = "revision-${revision.intValue}", fallback = R.drawable.checkmark,
                            fallbackDelayMs = 20, shape = null,
                            isResolvingModel = model.value == null, loadIdentity = "creator-avatar")
                    }
                }
            }
            compose.waitForIdle()
            val initial = pixels("resolving")
            compose.mainClock.autoAdvance = false
            compose.mainClock.advanceTimeBy(1_000)
            assertArrayEquals("Resolving a model must not time out to a fallback", initial, pixels("resolving"))
            compose.mainClock.autoAdvance = true
            compose.runOnIdle { model.value = "https://example.test/avatar.png" }
            compose.waitForIdle()
            compose.waitUntil { requests.get() >= 1 }
            compose.waitForIdle()
            assertArrayEquals("The same glyph continues into actual image decoding", initial, pixels("resolving"))
            compose.runOnIdle { revision.intValue++ }
            compose.waitForIdle()
            assertArrayEquals("Cache revisions do not change the pending glyph", initial, pixels("resolving"))
            assertEquals(1, draws.get())
        } finally {
            compose.mainClock.autoAdvance = true
            loader.shutdown()
            unmockkObject(ImageCacheFactory, Random.Default)
        }
    }

    fun `local null source preserves custom placeholder default shape timeout and absent fallback`() {
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance(DefaultDarkColorPalette)) {
                Column {
                    ImageCacheFactory.LocalAsyncImage(null, null, placeholder = R.drawable.checkmark,
                        fallback = R.drawable.ic_launcher_box, fallbackDelayMs = 1_000,
                        modifier = Modifier.size(32.dp).testTag("custom"),
                        contentScale = ContentScale.Fit, shape = null)
                    ImageCacheFactory.LocalAsyncImage(null, null, fallback = R.drawable.checkmark,
                        fallbackDelayMs = 1_000, modifier = Modifier.size(32.dp).testTag("standard"),
                        contentScale = ContentScale.Fit, shape = null)
                    ImageCacheFactory.LocalAsyncImage(null, null, fallback = null,
                        fallbackDelayMs = 1_000, modifier = Modifier.size(32.dp).testTag("absent"),
                        contentScale = ContentScale.Fit, shape = null)
                    Image(painterResource(R.drawable.checkmark), null,
                        Modifier.size(32.dp).testTag("checkmark"), contentScale = ContentScale.Fit)
                    Image(painterResource(R.drawable.ic_launcher_box), null,
                        Modifier.size(32.dp).testTag("box"), contentScale = ContentScale.Fit)
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        assertArrayEquals(pixels("checkmark"), pixels("custom"))
        assertTrue(pixels("standard").any { it == DefaultDarkColorPalette.accent.toArgb() })
        assertTrue(pixels("absent").any { it == DefaultDarkColorPalette.accent.toArgb() })
        compose.mainClock.advanceTimeBy(1_100)
        compose.waitForIdle()
        assertArrayEquals(pixels("box"), pixels("custom"))
        assertArrayEquals(pixels("checkmark"), pixels("standard"))
        compose.onNodeWithTag("absent").assertDoesNotExist()
    }

    fun `loading backgrounds follow theme while retaining glyph clipping and custom artwork`() {
        val palette = mutableStateOf(DefaultDarkColorPalette)
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance(palette.value)) {
                val themed = rememberThemedImageLoadingPainter("stable")
                Column {
                    Image(themed, null, Modifier.size(48.dp).testTag("themed"))
                    Image(themed, null, Modifier.size(48.dp).testTag("painterAlpha"), alpha = .5f)
                    Image(themed, null,
                        Modifier.size(48.dp).graphicsLayer { alpha = .5f }.testTag("groupAlpha"))
                    Box(Modifier.size(48.dp).background(Color.Magenta)) {
                        Image(rememberThemedImageLoadingPainter("circle"), null,
                            Modifier.size(48.dp).clip(CircleShape).testTag("circle"))
                    }
                    Image(rememberThemedImageLoadingPainter("custom", R.drawable.checkmark), null,
                        Modifier.size(48.dp).testTag("customTheme"))
                    Image(rememberImageLoadingPainter("transparent"), null,
                        Modifier.size(48.dp).testTag("transparent"))
                }
            }
        }
        compose.waitForIdle()
        val dark = pixels("themed")
        val custom = pixels("customTheme")
        val transparent = pixels("transparent")
        assertEquals(DefaultDarkColorPalette.background1.toArgb(), dark.first())
        val groupAlpha = pixels("groupAlpha")
        val painterAlpha = pixels("painterAlpha")
        assertEquals("Group and painter captures have equal dimensions",
            compose.onNodeWithTag("groupAlpha").fetchSemanticsNode().boundsInRoot.size,
            compose.onNodeWithTag("painterAlpha").fetchSemanticsNode().boundsInRoot.size)
        assertEquals("Group and painter captures have equal pixel counts", groupAlpha.size, painterAlpha.size)
        val maximumAlphaDifference = groupAlpha.indices.maxOf { index ->
            listOf(0, 8, 16, 24).maxOf { shift ->
                kotlin.math.abs(((groupAlpha[index] ushr shift) and 255) -
                    ((painterAlpha[index] ushr shift) and 255))
            }
        }
        assertTrue("Image alpha fades the complete frame; maximum channel difference=$maximumAlphaDifference",
            maximumAlphaDifference <= 2)
        assertEquals(Color.Magenta.toArgb(), pixels("circle").first())
        compose.runOnIdle { palette.value = DefaultLightColorPalette }
        compose.waitForIdle()
        val light = pixels("themed")
        assertEquals(DefaultLightColorPalette.background1.toArgb(), light.first())
        val accent = DefaultDarkColorPalette.accent.toArgb()
        assertTrue("A readable accent remains exact", dark.any { it == accent } && light.any { it == accent })
        assertTrue("The selected shape stays in place across themes", dark.indices.all { index ->
            if (dark[index] == accent || light[index] == accent) {
                listOf(0, 8, 16).all { shift ->
                    kotlin.math.abs(((dark[index] ushr shift) and 255) - ((accent ushr shift) and 255)) <= 2 &&
                        kotlin.math.abs(((light[index] ushr shift) and 255) - ((accent ushr shift) and 255)) <= 2
                }
            } else true
        })
        assertEquals(Color.Magenta.toArgb(), pixels("circle").first())
        assertArrayEquals(custom, pixels("customTheme"))
        assertArrayEquals(transparent, pixels("transparent"))
        compose.runOnIdle {
            context.preferences.edit().putEnum(colorPaletteModeKey, ColorPaletteMode.PitchBlack).commit()
            palette.value = DefaultDarkColorPalette.copy(background0 = Color.Black, background1 = Color.Black)
        }
        compose.waitForIdle()
        val pitchBlack = pixels("themed")
        assertEquals("PitchBlack image plate follows the elevated navbar, not the black page",
            0xff171717.toInt(), pitchBlack.first())
        val center = pitchBlack.size / 2 + kotlin.math.sqrt(pitchBlack.size.toDouble()).toInt() / 2
        assertTrue(ColorUtils.calculateContrast(pitchBlack[center], pitchBlack.first()) >= 3.0)
    }

    fun `rectangular Fit null images fill the entire loading frame`() {
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance(DefaultDarkColorPalette)) {
                Column {
                    ImageCacheFactory.Thumbnail(null, contentScale = ContentScale.Fit,
                        modifier = Modifier.size(96.dp, 48.dp).testTag("thumbnailFit"), shape = null)
                    ImageCacheFactory.AsyncImage(null, contentScale = ContentScale.Fit,
                        modifier = Modifier.size(96.dp, 48.dp).testTag("asyncFit"), shape = null)
                    ImageCacheFactory.SubcomposeImage(null, contentScale = ContentScale.Fit,
                        modifier = Modifier.size(96.dp, 48.dp).testTag("subcomposeFit"))
                    ImageCacheFactory.LocalAsyncImage(null, null, contentScale = ContentScale.Fit,
                        modifier = Modifier.size(48.dp, 96.dp).testTag("localFit"), shape = null)
                }
            }
        }
        compose.waitForIdle()
        listOf("thumbnailFit", "asyncFit", "subcomposeFit", "localFit").forEach { tag ->
            val frame = pixels(tag)
            assertEquals("The Fit margin belongs to the loading plate: $tag",
                DefaultDarkColorPalette.background1.toArgb(), frame.first())
            assertEquals(DefaultDarkColorPalette.background1.toArgb(), frame.last())
            assertTrue(frame.any { it == DefaultDarkColorPalette.accent.toArgb() })
        }
    }

    fun `Fit Crop and FillBounds fill shared loading frames and contain the glyph`() {
        val scale = mutableStateOf(ContentScale.Crop)
        val viewportOnly = mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance(DefaultDarkColorPalette)) {
                val painter = rememberThemedImageLoadingPainter("shared-rectangles")
                val squarePainter = rememberImageLoadingViewportPainter(painter)
                val portraitPainter = rememberImageLoadingViewportPainter(painter)
                val landscapePainter = rememberImageLoadingViewportPainter(painter)
                Column {
                    Image(squarePainter, null, Modifier.size(48.dp).imageLoadingViewport(squarePainter).testTag("squareGlyph"),
                        contentScale = scale.value)
                    val portraitFrame = if (viewportOnly.value) Modifier.imageLoadingViewport(portraitPainter)
                        else Modifier.imageLoadingBackground(portraitPainter)
                    val landscapeFrame = if (viewportOnly.value) Modifier.imageLoadingViewport(landscapePainter)
                        else Modifier.imageLoadingBackground(landscapePainter)
                    Image(portraitPainter, null, Modifier.size(48.dp, 192.dp).then(portraitFrame).testTag("portraitGlyph"),
                        contentScale = scale.value)
                    Image(landscapePainter, null, Modifier.size(192.dp, 48.dp).then(landscapeFrame).testTag("landscapeGlyph"),
                        contentScale = scale.value)
                    Image(painter, null, Modifier.size(96.dp).testTag("unscopedGlyph"))
                }
            }
        }
        val plate = DefaultDarkColorPalette.background1.toArgb()
        val accent = DefaultDarkColorPalette.accent.toArgb()
        fun inkBounds(tag: String): Pair<Int, Int> {
            val bitmap = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
            assertEquals("$tag fills the first corner", plate, bitmap.getPixel(0, 0))
            assertEquals("$tag fills the last corner", plate, bitmap.getPixel(bitmap.width - 1, bitmap.height - 1))
            val ink = buildList {
                for (y in 0 until bitmap.height) for (x in 0 until bitmap.width)
                    if (bitmap.getPixel(x, y) == accent) add(x to y)
            }
            assertTrue("The loading symbol is visible in $tag", ink.isNotEmpty())
            val left = ink.minOf { it.first }; val right = ink.maxOf { it.first }
            val top = ink.minOf { it.second }; val bottom = ink.maxOf { it.second }
            val shortEdge = minOf(bitmap.width, bitmap.height)
            assertTrue("$tag keeps horizontal margins", left > 0 && right < bitmap.width - 1)
            assertTrue("$tag keeps vertical margins", top > 0 && bottom < bitmap.height - 1)
            assertTrue("$tag fits the short edge", maxOf(right - left + 1, bottom - top + 1) <= shortEdge * .9f)
            assertTrue("$tag remains proportionally visible", minOf(right - left + 1, bottom - top + 1) >= shortEdge * .3f)
            return (right - left + 1) to (bottom - top + 1)
        }
        for (direct in listOf(false, true)) for (mode in listOf(ContentScale.Fit, ContentScale.Crop, ContentScale.FillBounds)) {
            compose.runOnIdle { scale.value = mode; viewportOnly.value = direct }
            val square = inkBounds("squareGlyph")
            assertEquals("Portrait preserves the same undistorted symbol", square, inkBounds("portraitGlyph"))
            assertEquals("Landscape preserves the same undistorted symbol", square, inkBounds("landscapeGlyph"))
            val large = inkBounds("unscopedGlyph")
            assertTrue("A prior frame cannot constrain a later unscoped drawing", large.first >= square.first * 1.7f)
        }
    }

    fun `rectangular Fit loading fills the measured shape while respecting its clip`() {
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance(DefaultDarkColorPalette)) {
                val painter = rememberFramedImageLoadingPainter("clipped-rectangle")
                Box(Modifier.size(48.dp, 193.dp).background(Color.Magenta).testTag("clippedFit")) {
                    Image(painter, null, Modifier.size(48.dp, 193.dp).clip(CircleShape).imageLoadingViewport(painter),
                        contentScale = ContentScale.Fit)
                }
            }
        }
        val bitmap = compose.onNodeWithTag("clippedFit").captureToImage().asAndroidBitmap()
        val plate = DefaultDarkColorPalette.background1.toArgb()
        assertEquals(Color.Magenta.toArgb(), bitmap.getPixel(0, 0))
        assertEquals(Color.Magenta.toArgb(), bitmap.getPixel(bitmap.width - 1, bitmap.height - 1))
        assertEquals(plate, bitmap.getPixel(bitmap.width / 2, 2))
        assertEquals(plate, bitmap.getPixel(bitmap.width / 2, bitmap.height - 3))
    }

    fun `viewport proxy preserves successful rectangular artwork geometry alpha and tint`() {
        val bitmap = Bitmap.createBitmap(24, 48, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.RED)
        for (y in 0 until 24) for (x in 0 until 24) bitmap.setPixel(x, y, android.graphics.Color.BLUE)
        val scale = mutableStateOf(ContentScale.Fit)
        compose.setContent {
            val source = remember { BitmapPainter(bitmap.asImageBitmap()) }
            val framed = rememberImageLoadingViewportPainter(source)
            SideEffect { assertEquals(source.intrinsicSize, framed.intrinsicSize) }
            Column {
                Image(source, null, Modifier.size(96.dp, 48.dp).background(Color.Magenta).testTag("directSuccess"),
                    contentScale = scale.value, alpha = .5f, colorFilter = ColorFilter.tint(Color.Cyan, BlendMode.Multiply))
                Image(framed, null, Modifier.size(96.dp, 48.dp).background(Color.Magenta)
                    .imageLoadingViewport(framed).testTag("framedSuccess"),
                    contentScale = scale.value, alpha = .5f, colorFilter = ColorFilter.tint(Color.Cyan, BlendMode.Multiply))
            }
        }
        for (mode in listOf(ContentScale.Fit, ContentScale.Crop, ContentScale.FillBounds)) {
            compose.runOnIdle { scale.value = mode }
            assertArrayEquals("The viewport only affects placeholders, preserving successful $mode artwork",
                pixels("directSuccess"), pixels("framedSuccess"))
        }
    }

    fun `switching absent image identity restarts its fallback timeout`() {
        val identity = mutableStateOf("first")
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance(DefaultDarkColorPalette)) {
                Box(Modifier.size(48.dp)) {
                    ImageCacheFactory.LocalAsyncImage(null, null, loadIdentity = identity.value,
                        fallback = null, fallbackDelayMs = 1_000, shape = null,
                        modifier = Modifier.size(48.dp).testTag("absent"))
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        compose.onNodeWithTag("absent").assertDoesNotExist()
        // Let Compose complete placement when recreating the previously removed image node.
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { identity.value = "second" }
        compose.waitForIdle()
        compose.onNodeWithTag("absent").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        compose.onNodeWithTag("absent").assertDoesNotExist()
    }

    fun assertTransparentTransition(scale: ContentScale) {
        val release = CompletableDeferred<Unit>()
        val requests = AtomicInteger()
        val successes = AtomicInteger()
        val transparent = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        val loader = ImageLoader.Builder(context).crossfade(false).components {
            add(object : Interceptor {
                override suspend fun intercept(chain: Interceptor.Chain): SuccessResult {
                    requests.incrementAndGet()
                    release.await()
                    return SuccessResult(transparent.asImage(), chain.request, DataSource.NETWORK)
                }
            })
        }.build()
        mockkObject(ImageCacheFactory)
        every { ImageCacheFactory.LOADER } returns loader
        try {
            compose.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance(DefaultDarkColorPalette)) {
                    Box(Modifier.size(48.dp, 192.dp).background(Color.Magenta)) {
                        ImageCacheFactory.LocalAsyncImage("controlled", null,
                            contentScale = scale, shape = null,
                            modifier = Modifier.size(48.dp, 192.dp).testTag("transition"),
                            onSuccess = { successes.incrementAndGet() })
                    }
                }
            }
            compose.waitUntil { requests.get() == 1 }
            compose.waitForIdle()
            val loading = pixels("transition")
            assertEquals(DefaultDarkColorPalette.background1.toArgb(), loading.first())
            assertTrue(loading.any { it == DefaultDarkColorPalette.accent.toArgb() })
            release.complete(Unit)
            compose.waitUntil { successes.get() == 1 }
            compose.waitForIdle()
            assertTrue("Transparent artwork reveals the parent after loading",
                pixels("transition").all { it == Color.Magenta.toArgb() })
            assertEquals("Loading callbacks invalidate drawing without rebuilding the request", 1, requests.get())
        } finally {
            loader.shutdown()
            unmockkObject(ImageCacheFactory)
        }
    }

    fun assertRawCrossfade(scale: ContentScale) {
        val release = CompletableDeferred<Unit>()
        val requests = AtomicInteger()
        val successes = AtomicInteger()
        val transparent = Bitmap.createBitmap(24, 48, Bitmap.Config.ARGB_8888)
        val loader = ImageLoader.Builder(context).crossfade(2000).components {
            add(object : Interceptor {
                override suspend fun intercept(chain: Interceptor.Chain): SuccessResult {
                    requests.incrementAndGet()
                    release.await()
                    return SuccessResult(transparent.asImage(), chain.request, DataSource.NETWORK)
                }
            })
        }.build()
        mockkObject(ImageCacheFactory)
        every { ImageCacheFactory.LOADER } returns loader
        try {
            compose.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance(DefaultDarkColorPalette)) {
                    val painter = rememberImageLoadingViewportPainter(
                        ImageCacheFactory.Painter("https://example.test/portrait.png", contentScale = scale,
                            onSuccess = { successes.incrementAndGet() }))
                    Box(Modifier.size(48.dp, 192.dp).background(Color.Magenta)) {
                        Image(painter, null, Modifier.size(48.dp, 192.dp)
                            .imageLoadingViewport(painter).testTag("rawCrossfade"), contentScale = scale)
                    }
                }
            }
            compose.waitUntil { requests.get() == 1 }
            fun assertContained() {
                val bitmap = compose.onNodeWithTag("rawCrossfade").captureToImage().asAndroidBitmap()
                val plate = bitmap.getPixel(0, 0)
                assertTrue("The loading plate covers the Fit margins", plate != Color.Magenta.toArgb())
                assertEquals(plate, bitmap.getPixel(bitmap.width - 1, bitmap.height - 1))
                val ink = buildList {
                    for (y in 0 until bitmap.height) for (x in 0 until bitmap.width)
                        if (bitmap.getPixel(x, y) != plate) add(x to y)
                }
                assertTrue("The loading glyph is still visible", ink.isNotEmpty())
                assertTrue("The glyph leaves horizontal margins", ink.minOf { it.first } > 0 && ink.maxOf { it.first } < bitmap.width - 1)
                assertTrue("The glyph fits the short edge vertically", ink.maxOf { it.second } - ink.minOf { it.second } < bitmap.width)
            }
            assertContained()
            compose.mainClock.autoAdvance = false
            release.complete(Unit)
            compose.waitUntil { successes.get() == 1 }
            compose.mainClock.advanceTimeByFrame()
            assertContained()
            compose.mainClock.autoAdvance = true
            compose.waitUntil(timeoutMillis = 5000) {
                pixels("rawCrossfade").all { it == Color.Magenta.toArgb() }
            }
            assertEquals("The viewport decorator never restarts the request", 1, requests.get())
        } finally {
            compose.mainClock.autoAdvance = true
            loader.shutdown()
            unmockkObject(ImageCacheFactory)
        }
    }

    fun appearance(palette: ColorPalette) = Appearance(
        colorPalette = palette,
        typography = Typography.fallback,
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    fun pixels(tag: String): IntArray {
        val bitmap = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        return IntArray(bitmap.width * bitmap.height).also {
            bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        }
    }
}
