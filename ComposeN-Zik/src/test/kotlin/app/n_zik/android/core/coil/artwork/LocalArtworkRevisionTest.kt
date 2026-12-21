package app.n_zik.android.core.coil.artwork

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.shape.CircleShape
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.image.PosixAtomicFileShadow
import app.n_zik.android.design.image.saveOwnedImage
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.automotive.models.artwork.ArtworkRevisions
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.profiles.preferences.writeProfileEntries
import app.n_zik.android.core.coroutines.NzikDispatchers
import coil3.ImageLoader
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.allowHardware
import coil3.toBitmap
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.core.coil.ImageCacheFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, shadows = [PosixAtomicFileShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocalArtworkRevisionTest {
    @get:Rule val compose = createComposeRule()
    private val context: Application get() = RuntimeEnvironment.getApplication()
    private lateinit var loader: ImageLoader
    private val requestRevisions = CopyOnWriteArrayList<Long>()

    @Before
    fun setup() {
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns context
        loader = ImageLoader.Builder(context)
            .allowHardware(false)
            .diskCache(null)
            .memoryCache(MemoryCache.Builder().maxSizeBytes(1024 * 1024).build())
            .build()
        mockkObject(ImageCacheFactory)
        every { ImageCacheFactory.LOADER } returns loader
        every { ImageCacheFactory.getDownloadDecision(any()) } returns
            ImageCacheFactory.DownloadDecision(false, ImageCacheFactory.NetworkQuality.HIGH)
        every { ImageCacheFactory.generateCacheKeySync(any(), any()) } answers {
            requestRevisions += ArtworkRevisions.current()
            callOriginal()
        }
    }

    @After
    fun cleanup() {
        loader.shutdown()
        unmockkAll()
    }

    @Test
    fun `repeated confirmed save refreshes mounted image pixels without changing permanent file identity`() {
        val source = File(context.cacheDir, "revision-input.png")
        val target = File(context.filesDir, "revision-test/cover.jpg")
        fun save(color: Int): Uri? {
            Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).let { bitmap ->
                bitmap.eraseColor(color)
                source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
            // The synchronous JUnit entry point waits for the real off-main persistence boundary.
            return runBlocking {
                withContext(NzikDispatchers.DATA) {
                    saveOwnedImage(context, Uri.fromFile(source), "revision-test", target.name)
                }
            }
        }
        val firstUri = save(Color.RED)
        assertNotNull(firstUri)
        val successes = CopyOnWriteArrayList<Pair<String?, Int>>()
        val failures = CopyOnWriteArrayList<Throwable>()
        val loadingRequests = AtomicInteger()
        val lifecycle = AtomicReference("not composed")
        // Match Android's file:/// form; file:/C:/ lets Coil parse the host drive colon as a scheme.
        val stableModel = "file://${target.toURI().rawPath}"
        fun awaitPixels(label: String, matches: (Int) -> Boolean) {
            fun diagnostic() = "$label: model=$stableModel, loading=${loadingRequests.get()}, " +
                "pixels=${successes.map { it.first to Integer.toHexString(it.second) }}, " +
                "errors=${failures.map { it.stackTraceToString() }}, fileBytes=${target.length()}, " +
                "lifecycle=${lifecycle.get()}, currentRevision=${ArtworkRevisions.current()}, requestRevisions=$requestRevisions"
            try {
                compose.waitUntil(10_000) {
                    // Background StateFlow collection posts snapshot work to this separate paused looper.
                    shadowOf(Looper.getMainLooper()).idle()
                    failures.isNotEmpty() || successes.any { matches(it.second) }
                }
            } catch (timeout: ComposeTimeoutException) {
                throw AssertionError(diagnostic(), timeout)
            }
            assertTrue(diagnostic(), failures.isEmpty() && successes.any { matches(it.second) })
        }
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides Appearance(
                ColorPalette.fallback, Typography.fallback, CircleShape, CircleShape, CircleShape,
            )) {
                val owner = LocalLifecycleOwner.current
                SideEffect { lifecycle.set(owner.lifecycle.currentState.toString()) }
                ImageCacheFactory.AsyncImage(
                    thumbnailUrl = stableModel,
                    shape = null,
                    modifier = Modifier.size(48.dp),
                    onLoading = { loadingRequests.incrementAndGet() },
                    onError = { failures += it.result.throwable },
                    onSuccess = { state ->
                        successes += state.result.request.memoryCacheKey to state.result.image.toBitmap().getPixel(8, 8)
                    }
                )
            }
        }
        awaitPixels("Initial red cover") { Color.red(it) > 240 && Color.blue(it) < 15 }
        val firstKey = successes.last().first
        assertEquals(firstUri, save(Color.BLUE))
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
        awaitPixels("Replacement blue cover") { Color.blue(it) > 240 && Color.red(it) < 15 }
        assertNotEquals(firstKey, successes.last().first)
        assertEquals(listOf(target.name), target.parentFile?.listFiles()?.map(File::getName))
    }

    @Test
    fun `identical local cover URI loads each profile pixels through the same memory cache`() {
        val original = getActiveProfile(context)
        val defaultProfile = "default"
        val otherProfile = "coil-cover-profile"
        val songId = "same-cover-in-both-profiles"
        assertTrue(context.writeProfileEntries(listOf(otherProfile to "Other profile")))
        fun seed(profile: String, color: Int): File {
            val file = File(context.cacheDir, "$profile-profile-cover.jpg")
            val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(color)
                file.outputStream().use {
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it))
                }
            } finally {
                bitmap.recycle()
            }
            return file
        }

        val uri = ArtworkContentProvider.uriFor(songId).toString()
        val firstData = requireNotNull(ArtworkContentProvider.scopedUriFor(context, defaultProfile, songId)).toString()
        val secondData = requireNotNull(ArtworkContentProvider.scopedUriFor(context, otherProfile, songId)).toString()
        val files = mapOf(firstData to seed(defaultProfile, Color.RED), secondData to seed(otherProfile, Color.BLUE))
        // Use a local file for the transport in Robolectric while exercising the actual Coil cache,
        // request keys and owner-bound data. Provider-side pixel decoding has its own tests.
        loader.shutdown()
        loader = ImageLoader.Builder(context)
            .allowHardware(false)
            .diskCache(null)
            .memoryCache(MemoryCache.Builder().maxSizeBytes(1024 * 1024).build())
            .components {
                add(Interceptor { chain ->
                    val file = requireNotNull(files[chain.request.data.toString()])
                    chain.withRequest(chain.request.newBuilder().data(file).build()).proceed()
                })
            }
            .build()
        every { ImageCacheFactory.LOADER } returns loader

        val quality = ImageCacheFactory.NetworkQuality.HIGH
        assertEquals(ArtworkRevisions.current(uri, defaultProfile), ArtworkRevisions.current(uri, otherProfile))

        // The synchronous test entry point waits for Coil's suspend decode.
        fun readPixel(): Int = runBlocking {
            requireNotNull(ImageCacheFactory.loadBitmap(uri, requestSize = 16, qualityOverride = quality))
                .getPixel(8, 8)
        }

        try {
            setActiveProfile(defaultProfile, context)
            val firstKey = ImageCacheFactory.generateCacheKeySync(uri, quality)
            val first = readPixel()
            assertTrue(Color.red(first) > 220 && Color.blue(first) < 30)
            setActiveProfile(otherProfile, context)
            val secondKey = ImageCacheFactory.generateCacheKeySync(uri, quality)
            assertNotEquals(firstKey, secondKey)
            val second = readPixel()
            assertTrue(Color.blue(second) > 220 && Color.red(second) < 30)
            setActiveProfile(defaultProfile, context)
            assertEquals(firstKey, ImageCacheFactory.generateCacheKeySync(uri, quality))
            assertEquals(first, readPixel())
        } finally {
            setActiveProfile(original, context)
        }
    }

    @Test
    fun `local revision changes file content and absolute-path keys while remote keys stay stable`() {
        val sources = listOf("file:///data/user/0/app/files/cover.jpg", "content://media/external/images/123", File(context.filesDir, "cover.jpg").absolutePath)
        val quality = ImageCacheFactory.NetworkQuality.HIGH
        val localKeys = sources.map { ImageCacheFactory.generateCacheKeySync(it, quality) }
        val remote = "https://example.com/cover.jpg"
        val remoteKey = ImageCacheFactory.generateCacheKeySync(remote, quality)
        ArtworkRevisions.invalidate()
        sources.forEachIndexed { index, source ->
            assertNotEquals(localKeys[index], ImageCacheFactory.generateCacheKeySync(source, quality))
        }
        assertEquals(remoteKey, ImageCacheFactory.generateCacheKeySync(remote, quality))
    }

    @Test
    fun `an avatar edit refreshes only its own file and URI keys`() {
        val avatar = File(context.filesDir, "profiles/current/avatar.jpg")
        val cover = File(context.filesDir, "profiles/current/cover.jpg")
        val avatarUri = "file://${avatar.toURI().rawPath}"
        val quality = ImageCacheFactory.NetworkQuality.HIGH
        val oldAvatar = ImageCacheFactory.generateCacheKeySync(avatarUri, quality)
        val oldCover = ImageCacheFactory.generateCacheKeySync(cover.absolutePath, quality)

        ArtworkRevisions.invalidateFile(avatar)

        assertNotEquals(oldAvatar, ImageCacheFactory.generateCacheKeySync(avatarUri, quality))
        assertEquals(oldCover, ImageCacheFactory.generateCacheKeySync(cover.absolutePath, quality))
    }
}
