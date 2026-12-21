package app.n_zik.android.playback.services.metadata

import kotlin.coroutines.SuspendFunction1

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.playback.services.streaming.upsertSongInfo
import app.n_zik.android.data.database.tables.AlbumTable
import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.data.profiles.preferences.getActiveProfile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackMetadataPersistenceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val songId = "abcdefghijk"
    private val songs = mockk<SongTable>()
    private val albums = mockk<AlbumTable>()
    private val artists = mockk<ArtistTable>()
    private val preparedArtwork = mapOf<String?, String?>("source" to "validated")

    @Before
    fun setUp() {
        mockkObject(Database)
        mockkStatic("app.n_zik.android.playback.services.streaming.StreamResolverKt")
        every { Database.songTable } returns songs
        every { Database.albumTable } returns albums
        every { Database.artistTable } returns artists
        every { Database.FILE_NAME } returns Database.fileNameForProfile(getActiveProfile(context))

        val transaction = slot<SuspendFunction1<Database, Unit>>()
        coEvery { Database.transaction(capture(transaction)) } coAnswers {
            transaction.captured(Database)
        }
        coEvery { Database.prepareArtworkForInsert(any()) } returns preparedArtwork
        coEvery { Database.insertIgnore(any(), true, preparedArtwork, false) } returns Unit
        coEvery { albums.findBySongIdDirect(any()) } returns null
        coEvery { artists.findBySongIdDirect(any()) } returns emptyList()
        coEvery { upsertSongInfo(any(), any()) } returns null
    }

    @After
    fun tearDown() {
        unmockkStatic("app.n_zik.android.playback.services.streaming.StreamResolverKt")
        unmockkObject(Database)
    }

    @Test
    fun `optional repair starts after the metadata transaction returns`() = runTest {
        val item = mediaItem(songId)
        val transaction = slot<SuspendFunction1<Database, Unit>>()
        coEvery { Database.transaction(capture(transaction)) } coAnswers {
            transaction.captured(Database)
            coVerify(exactly = 0) { upsertSongInfo(any(), any()) }
        }

        persistCurrentPlaybackMetadata(item)

        coVerifyOrder {
            Database.prepareArtworkForInsert(item)
            Database.transaction(any())
            Database.insertIgnore(item, autoFix = true, preparedArtwork = preparedArtwork, reconcileExistingIdentity = false)
            albums.findBySongIdDirect(songId)
            artists.findBySongIdDirect(songId)
            upsertSongInfo(songId, null)
        }
    }

    @Test
    fun `local and malformed identities are inserted without remote repair`() = runTest {
        for (id in listOf("local:12345", "short")) {
            val item = mediaItem(id)
            persistCurrentPlaybackMetadata(item)
            coVerify(exactly = 1) { Database.insertIgnore(item, true, preparedArtwork, false) }
        }

        coVerify(exactly = 0) { albums.findBySongIdDirect(any()) }
        coVerify(exactly = 0) { artists.findBySongIdDirect(any()) }
        coVerify(exactly = 0) { upsertSongInfo(any(), any()) }
    }

    @Test
    fun `incoming album and stored artist make optional repair unnecessary`() = runTest {
        val item = mediaItem(songId, albumId = "album")
        coEvery { artists.findBySongIdDirect(songId) } returns
            listOf(Artist(id = "UC0123456789", name = "Artist", thumbnailUrl = null))

        persistCurrentPlaybackMetadata(item)

        coVerify(exactly = 1) { artists.findBySongIdDirect(songId) }
        coVerify(exactly = 0) { albums.findBySongIdDirect(any()) }
        coVerify(exactly = 0) { upsertSongInfo(any(), any()) }
    }

    @Test
    fun `repair rethrows cancellation after insertion`() = runTest {
        val item = mediaItem(songId, albumId = "album")
        val cancellation = CancellationException("optional repair cancelled")
        coEvery { upsertSongInfo(songId, "album") } throws cancellation

        val failure = runCatching { persistCurrentPlaybackMetadata(item) }.exceptionOrNull()

        assertSame(cancellation, failure)
        coVerifyOrder {
            Database.insertIgnore(item, true, preparedArtwork, false)
            upsertSongInfo(songId, "album")
        }
    }

    @Test
    fun `insertion failure reaches the caller and skips optional repair`() = runTest {
        val item = mediaItem(songId)
        val insertionFailure = IllegalStateException("insert failed")
        coEvery { Database.insertIgnore(item, true, preparedArtwork, false) } throws insertionFailure

        val failure = runCatching { persistCurrentPlaybackMetadata(item) }.exceptionOrNull()

        assertSame(insertionFailure, failure)
        coVerify(exactly = 0) { upsertSongInfo(any(), any()) }
    }

    @Test
    fun `duration update uses the exact stored value as its condition`() = runTest {
        val profile = getActiveProfile(context)
        for (previous in listOf(null, "unresolved")) {
            coEvery { songs.findByIdDirect(songId) } returns song(previous)
            coEvery { songs.updateDurationIfUnchanged(songId, previous, "1:23") } returns Unit

            backfillStoredPlaybackDuration(context, profile, songId, 83_000)

            coVerify(exactly = 1) { songs.updateDurationIfUnchanged(songId, previous, "1:23") }
        }
    }

    @Test
    fun `valid duration and missing song leave the database untouched`() = runTest {
        val profile = getActiveProfile(context)
        coEvery { songs.findByIdDirect(songId) } returnsMany listOf(song("3:42"), null)

        backfillStoredPlaybackDuration(context, profile, songId, 83_000)
        backfillStoredPlaybackDuration(context, profile, songId, 83_000)

        coVerify(exactly = 2) { songs.findByIdDirect(songId) }
        coVerify(exactly = 0) { songs.updateDurationIfUnchanged(any(), any(), any()) }
        coVerify(exactly = 0) { Database.transaction(any()) }
    }

    @Test
    fun `changed profile or mismatched database skip the song lookup`() = runTest {
        val profile = getActiveProfile(context)
        backfillStoredPlaybackDuration(context, "previous-profile", songId, 83_000)
        verify(exactly = 0) { Database.FILE_NAME }

        every { Database.FILE_NAME } returns Database.fileNameForProfile("previous-profile")
        backfillStoredPlaybackDuration(context, profile, songId, 83_000)

        verify(exactly = 0) { Database.songTable }
    }

    private fun mediaItem(id: String, albumId: String? = null): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setExtras(albumId?.let { Bundle().apply { putString("albumId", it) } })
            .build()
        return MediaItem.Builder().setMediaId(id).setMediaMetadata(metadata).build()
    }

    private fun song(durationText: String?) =
        Song(id = songId, title = "Song", durationText = durationText, thumbnailUrl = null)
}
