package app.n_zik.android.playback.services.automotive.session

import android.os.Looper
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.SongTable
import app.n_zik.android.models.Song
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf

internal fun AutoRealSessionQueueOwnershipTest.assertDurationLookupOwnership(invalidateAccess: Boolean) {
    val songs = mockk<SongTable>()
    every { Database.songTable } returns songs
    val lookupEntered = CountDownLatch(1)
    val lookupRelease = CountDownLatch(1)
    val lookupFinished = CountDownLatch(1)
    coEvery { songs.findByIdsDirect(listOf("duration-pending")) } coAnswers {
        lookupEntered.countDown()
        try {
            assertTrue(lookupRelease.await(15, TimeUnit.SECONDS))
            listOf(Song("duration-pending", "Pending", durationText = "3:35", thumbnailUrl = null))
        } finally {
            lookupFinished.countDown()
        }
    }
    val stale = browseTree().selectionStore.capture("album/duration", listOf(item("duration-pending"))).single()
    try {
        first.setMediaItem(stale)
        pumpUntil { lookupEntered.count == 0L }
        val oldSelection = requireNotNull(observed.selection)
        if (invalidateAccess) callback.invalidateAccess(session) else {
            val known = item("replacement-duration").buildUpon().setMediaMetadata(
                item("replacement-duration").mediaMetadata.buildUpon().setDurationMs(180_000L).build()).build()
            second.setMediaItem(browseTree().selectionStore.capture("album/new", listOf(known)).single())
            pumpUntil { player.setCalls.size == 1 }
        }
        assertTrue(oldSelection.isCancelled)
        lookupRelease.countDown()
        assertTrue(lookupFinished.await(15, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
        if (invalidateAccess) assertTrue(player.setCalls.isEmpty()) else {
            assertEquals("replacement-duration", player.currentMediaItem?.mediaId)
            assertEquals(1, player.setCalls.size)
        }
    } finally {
        lookupRelease.countDown()
    }
}
