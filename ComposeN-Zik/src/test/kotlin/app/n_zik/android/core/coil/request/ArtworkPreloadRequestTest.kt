package app.n_zik.android.core.coil.request

import java.io.IOException
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.runtime.appContext

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ArtworkPreloadRequestTest {
    @Test
    fun `Coil failures distinguish transient and permanent errors and reject late results`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        mockkStatic("app.n_zik.android.core.runtime.ApplicationContextKt")
        every { appContext() } returns context
        mockkObject(ImageCacheFactory)
        try {
            every { ImageCacheFactory.getDownloadDecision(any()) } returns ImageCacheFactory.DownloadDecision(
                useNetwork = true, quality = ImageCacheFactory.NetworkQuality.HIGH,
            )
            var saved = 0
            var eligible = true
            val url = "https://example.test/cover.jpg"
            suspend fun load(error: Throwable?) = preloadArtwork(
                url, null,
                load = {
                    if (error == null) {
                        eligible = false
                        mockk<SuccessResult>()
                    } else {
                        mockk<ErrorResult> { every { throwable } returns error }
                    }
                },
                saveMetadata = { _, _ -> saved++ },
                eligible = { eligible },
            )
            assertEquals(ArtworkPreloadResult.RETRY, load(IOException("connection lost")))
            assertEquals(ArtworkPreloadResult.FINISHED, load(IllegalArgumentException("bad image")))
            assertEquals(ArtworkPreloadResult.FINISHED, load(IOException("HTTP 404")))
            assertEquals(ArtworkPreloadResult.INTERRUPTED, load(null))
            assertEquals(0, saved)
        } finally {
            unmockkObject(ImageCacheFactory)
            unmockkStatic("app.n_zik.android.core.runtime.ApplicationContextKt")
        }
    }
}
