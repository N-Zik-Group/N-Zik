package app.n_zik.android.core.coil.painter

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import coil3.request.crossfade
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.core.coil.ImageCacheFactory

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal class StaticImageArtworkTransitionScenarios(
    private val compose: ComposeContentTestRule,
    private val context: Application,
    private val pendingArtwork: StaticImagePendingArtworkScenarios,
) {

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
                CompositionLocalProvider(LocalAppearance provides pendingArtwork.appearance(DefaultDarkColorPalette)) {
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
            val loading = pendingArtwork.pixels("transition")
            assertEquals(DefaultDarkColorPalette.background1.toArgb(), loading.first())
            assertTrue(loading.any { it == DefaultDarkColorPalette.accent.toArgb() })
            release.complete(Unit)
            compose.waitUntil { successes.get() == 1 }
            compose.waitForIdle()
            assertTrue("Transparent artwork reveals the parent after loading",
                pendingArtwork.pixels("transition").all { it == Color.Magenta.toArgb() })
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
                CompositionLocalProvider(LocalAppearance provides pendingArtwork.appearance(DefaultDarkColorPalette)) {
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
                pendingArtwork.pixels("rawCrossfade").all { it == Color.Magenta.toArgb() }
            }
            assertEquals("The viewport decorator never restarts the request", 1, requests.get())
        } finally {
            compose.mainClock.autoAdvance = true
            loader.shutdown()
            unmockkObject(ImageCacheFactory)
        }
    }
}
