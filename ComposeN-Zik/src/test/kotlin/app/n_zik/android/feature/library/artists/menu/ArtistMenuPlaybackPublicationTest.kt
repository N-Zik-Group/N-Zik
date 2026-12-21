package app.n_zik.android.feature.library.artists.menu

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import app.n_zik.android.playback.controls.launchForcePlayAtIndex
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class ArtistMenuPlaybackPublicationTest {
    private val player = mockk<Player>()
    private val track = mockk<MediaItem>()
    private val applied = slot<() -> Unit>()
    private val request = CompletableDeferred<Unit>()

    @BeforeEach fun prepare() {
        mockkStatic("app.n_zik.android.playback.controls.PlayerKt")
        every { player.launchForcePlayAtIndex(any(), 0, any(), capture(applied)) } returns request
    }

    @AfterEach fun release() = unmockkStatic("app.n_zik.android.playback.controls.PlayerKt")

    @Test fun reportsPublishedCountOnlyAfterApplication() = runTest {
        val result = async(start = CoroutineStart.UNDISPATCHED) { player.playArtistMenuSongs(listOf(track, track)) { true } }
        assertFalse(result.isCompleted)
        every { player.mediaItemCount } returns 1
        applied.captured()
        assertEquals(1, result.await())
        request.complete(Unit)
    }

    @Test fun reportsFailureWhenPublicationIsSuperseded() = runTest {
        val result = async(start = CoroutineStart.UNDISPATCHED) { player.playArtistMenuSongs(listOf(track)) { true } }
        request.cancel()
        assertEquals(0, result.await())
    }
}
