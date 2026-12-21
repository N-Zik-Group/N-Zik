package app.n_zik.android.playback.services.automotive.session.queue

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

import android.net.Uri
import android.os.Looper
import androidx.media3.common.MediaItem
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.robolectric.Shadows.shadowOf

import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.search.searchPage

internal fun AutoRealSessionQueueOwnershipTest.startsCapturedQueueWithSelectedMetadataOnly() {
    val songs = mockk<SongTable>()
    every { Database.songTable } returns songs
    every { songs.observePlaybackTracks(any()) } returns flowOf(emptyList())
    coEvery { songs.findByIdsDirect(any()) } coAnswers {
        firstArg<List<String>>().map { id -> Song(id, id, durationText = "3:35", thumbnailUrl = null) }
    }
    val ids = listOf("earlier-track", "selected-track", "later-track")
    val rows = browseTree().selectionStore.capture("album/selected-metadata", ids.map(::item))

    first.setMediaItem(rows[1], 765L)
    pumpUntil { player.setCalls.size == 1 }
    assertEquals(ids, (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId })
    assertEquals(1, player.currentMediaItemIndex)
    assertEquals(765L, player.currentPosition)
    assertEquals(215_000L, player.currentMediaItem?.mediaMetadata?.durationMs)
    coVerify(exactly = 1) { songs.findByIdsDirect(listOf("selected-track")) }
    coVerify(exactly = 0) { songs.findByIdsDirect(match { it.size > 1 || it.singleOrNull() != "selected-track" }) }
}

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

internal fun AutoRealSessionQueueOwnershipTest.preservesQueueAfterVoiceProviderFailure() {
    val current = browseTree().selectionStore.capture("album/current", listOf(item("playing"))).single()
    first.setMediaItem(current)
    pumpUntil { player.setCalls.size == 1 }
    val songs = mockk<SongTable>()
    every { Database.songTable } returns songs
    every { songs.findAllTitleArtistContains("failed voice") } returns flowOf(emptyList())
    mockkStatic("app.n_zik.innertube.requests.search.SearchPageKt")
    coEvery { Innertube.searchPage<Innertube.SongItem>("failed voice", Innertube.SearchFilter.Song.value, any()) } throws IOException("provider unavailable")
    observed.selection = null
    first.setMediaItem(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder()
        .setSearchQuery("failed voice").build()).build())
    pumpUntil { observed.selection?.isDone == true }
    assertThrows(ExecutionException::class.java) { requireNotNull(observed.selection).get() }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("playing", player.currentMediaItem?.mediaId)
    assertEquals(1, player.setCalls.size)
}

internal fun AutoRealSessionQueueOwnershipTest.resolvesVoiceAndYouTubeMetadata() {
    val songs = mockk<SongTable>()
    every { Database.songTable } returns songs
    every { songs.findAllTitleArtistContains("voice query") } returns flowOf(listOf(Song(id = "abcdefghijk", title = "Matched song", durationText = "3:00", thumbnailUrl = null)))
    every { songs.findById("abcdefghijk") } returns flowOf(Song(id = "abcdefghijk", title = "Matched song", durationText = "3:00", thumbnailUrl = null))
    val voice = MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("voice query").build()).build()
    first.setMediaItems(listOf(item("ignored"), voice), 1, 123L)
    pumpUntil { player.setCalls.size == 1 }
    assertEquals("abcdefghijk", player.currentMediaItem?.mediaId)
    assertEquals("Matched song", player.currentMediaItem?.mediaMetadata?.title)
    val link = MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder()
        .setMediaUri(Uri.parse("https://youtu.be/abcdefghijk")).build()).build()
    first.setMediaItem(link)
    pumpUntil { player.setCalls.size == 2 }
    assertEquals("abcdefghijk", player.currentMediaItem?.localConfiguration?.customCacheKey)
    assertEquals("abcdefghijk", player.currentMediaItem?.localConfiguration?.uri.toString())
}

internal fun AutoRealSessionQueueOwnershipTest.rejectsSupersededVoiceMetadata(sourceFinished: CountDownLatch) {
    val songs = mockk<SongTable>()
    every { Database.songTable } returns songs
    every { songs.findAllTitleArtistContains("slow voice") } returns flow {
        entered.countDown()
        withContext(NonCancellable) { gate.await() }
        sourceFinished.countDown()
        emit(listOf(Song.makePlaceholder("old-result")))
    }
    val voice = MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("slow voice").build()).build()
    first.setMediaItem(voice)
    pumpUntil { entered.count == 0L }
    val oldSelection = requireNotNull(observed.selection)
    val replacement = browseTree().selectionStore.capture("album/new", listOf(item("replacement"))).single()
    second.setMediaItem(replacement)
    pumpUntil { player.setCalls.size == 1 }
    assertTrue(oldSelection.isCancelled)
    gate.complete(Unit)
    assertTrue(sourceFinished.await(15, TimeUnit.SECONDS))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("replacement", player.currentMediaItem?.mediaId)
    assertEquals(1, player.setCalls.size)
}

internal fun AutoRealSessionQueueOwnershipTest.cancelsVoiceMetadataOnInvalidation(
    sourceFinished: CountDownLatch,
    searchOnly: Boolean,
) {
    val songs = mockk<SongTable>()
    every { Database.songTable } returns songs
    every { songs.findAllTitleArtistContains("slow voice") } returns flow {
        entered.countDown()
        withContext(NonCancellable) { gate.await() }
        sourceFinished.countDown()
        emit(listOf(Song.makePlaceholder("old-result")))
    }
    val voice = MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("slow voice").build()).build()
    first.setMediaItem(voice)
    pumpUntil { entered.count == 0L }
    val oldSelection = requireNotNull(observed.selection)
    if (searchOnly) callback.invalidateSearchPublication(session) else callback.invalidatePublication()
    gate.complete(Unit)
    assertTrue(sourceFinished.await(15, TimeUnit.SECONDS))
    shadowOf(Looper.getMainLooper()).idle()
    assertTrue(oldSelection.isCancelled)
    assertTrue(player.setCalls.isEmpty())
}
