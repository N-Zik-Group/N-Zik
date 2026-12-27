package app.n_zik.android.playback.services.queue

import java.util.concurrent.TimeUnit

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.metadata.beginImmediateQueueSelection
import app.n_zik.android.playback.services.metadata.bindStoredDurationSelections
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.core.coroutines.NzikDispatchers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class HomeShuffleSelectionTest {
    @Test
    fun `a direct tap during Home shuffle filtering keeps the new ExoPlayer item`() {
        val app = RuntimeEnvironment.getApplication()
        val player = ExoPlayer.Builder(app).build()
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        every { binder.player } returns player
        val scope = NzikDispatchers.fireAndForget(NzikDispatchers.UI)
        val release = CompletableDeferred<Unit>()
        val filtering = CompletableDeferred<Unit>()
        val completed = CompletableDeferred<Unit>()
        val binding = bindStoredDurationSelections(scope, currentProfile = { "default" }, enrich = { items, _ -> items }) { player }
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        mockkObject(Database)
        try {
            every { appContext() } returns app
            val table = mockk<SongTable>(relaxed = true)
            every { Database.songTable } returns table
            coEvery { table.dislikedSongIdsAmong(listOf("A")) } coAnswers {
                filtering.complete(Unit)
                release.await()
                emptyList()
            }
            coEvery { table.songIdsByDislikedArtistsAmong(listOf("A")) } returns emptyList()
            coEvery { table.songIdsByDislikedAlbumsAmong(listOf("A")) } returns emptyList()
            val claim = beginImmediateQueueSelection(player, awaitingTracks = true)
            Shuffler.playOwned(binder, listOf(item("A")), claim, { true }, onComplete = { completed.complete(Unit) })
            pumpUntil { filtering.isCompleted }
            player.setMediaItem(item("B"))
            release.complete(Unit)
            pumpUntil { completed.isCompleted }
            assertEquals("B", player.currentMediaItem?.mediaId)
            verify(exactly = 0) { binder.stopRadio() }
        } finally {
            release.complete(Unit)
            scope.cancel()
            pumpUntil { binding.isCompleted }
            unmockkObject(Database)
            unmockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
            player.release()
        }
    }

    private fun item(id: String) = MediaItem.Builder().setMediaId(id).setUri("https://example.invalid/$id").build()

    private fun pumpUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.yield()
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Timed out waiting for selection", condition())
    }
}
