package app.n_zik.android.playback.services.streaming

import android.content.Context
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.playback.exceptions.StreamResolutionOfflineException
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.nextPage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * S5 (offline gate, 2026-10-22): call-site pin for the offline fast-fail in
 * [resolvePlaybackStream] — while offline, a network-only stream id (11 chars) throws
 * [StreamResolutionOfflineException] BEFORE the first Innertube call. The pure predicate
 * is pinned in its own tests; this pins the wiring at the call site (appContext +
 * NetworkQualityHelper, no device context — appContext is stubbed).
 */
class StreamResolutionFastFailCallSiteTest {

    @AfterEach
    fun tearDown() {
        unmockkAll()
    }

    @Test
    @OptIn(UnstableApi::class)
    fun offlineNetworkOnlyStreamFailsFastWithTheMarkerBeforeAnyInnertubeCall() {
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns mockk<Context>(relaxed = true)
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns false
        mockkStatic("app.n_zik.innertube.requests.playback.NextPageKt")

        assertThrows(StreamResolutionOfflineException::class.java) {
            resolvePlaybackStream("abcdefghijk", AudioQualityFormat.High, connectionMetered = false)
        }

        coVerify(exactly = 0) { Innertube.nextPage(videoId = "abcdefghijk") }
    }
}
