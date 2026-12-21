package app.n_zik.android.data.ondevice

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.device.localAudioTitle
import app.n_zik.android.models.Album
import app.n_zik.android.models.Format
import app.n_zik.android.models.Song

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DeviceTrackMetadataTest {
    private lateinit var db: DatabaseInitializer

    @Before
    fun openDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries()
            .build()
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns db
    }

    @After
    fun closeDatabase() {
        unmockkObject(DatabaseInitializer.Companion)
        db.close()
    }

    // JUnit 4 needs a synchronous entry point to the suspending Room transaction.
    @Test
    fun `rescan repairs old missing tags without replacing valid metadata or the format`() = runBlocking {
        val legacy = song("local:1", "<unknown>", " <UNKNOWN> ").also { it.playCount = 8 }
        val marked = song("local:2", "modified:e:Marked", "Original artist")
        val markedMissing = song("local:3", "modified:e:<unknown>", null)
        val baseFormat = Format(legacy.id, 0, "audio/flac", 512, 2048, 10)
        val probedFormat = baseFormat.copy(codecs = "flac", sampleRate = 48_000)
        Database.songTable.insertIgnore(legacy)
        Database.songTable.insertIgnore(marked)
        Database.songTable.insertIgnore(markedMissing)
        Database.formatTable.upsert(probedFormat)
        Database.formatTable.upsert(probedFormat.copy(songId = marked.id))
        Database.formatTable.upsert(probedFormat.copy(songId = markedMissing.id))

        val filename = localAudioTitle(" <UNKNOWN> ", "track.flac")
        val tracks = listOf(
            IndexedDeviceTrack(song(legacy.id, filename.orEmpty(), "New artist"), baseFormat, null, null, null),
            IndexedDeviceTrack(
                song(marked.id, "other.flac", "Other artist"),
                baseFormat.copy(songId = marked.id),
                null,
                null,
                null,
            ),
            IndexedDeviceTrack(
                song(markedMissing.id, filename.orEmpty(), null),
                baseFormat.copy(songId = markedMissing.id),
                null,
                null,
                null,
                hasTaggedTitle = false,
            ),
        )
        val (_, toProbe) = Database.indexDeviceTracks(tracks) { true }

        val repaired = Database.songTable.findByIdDirect(legacy.id)
        assertEquals("track.flac", repaired?.title)
        assertEquals("New artist", repaired?.artistsText)
        assertEquals(8, repaired?.playCount)
        assertEquals(marked, Database.songTable.findByIdDirect(marked.id))
        assertEquals("modified:e:track.flac", Database.songTable.findByIdDirect(markedMissing.id)?.title)
        assertEquals(probedFormat, Database.formatTable.findBySongIdDirect(legacy.id))
        assertTrue(toProbe.isEmpty())
    }

    // JUnit 4 needs a synchronous entry point to the suspending Room transaction.
    @Test
    fun `absent tags keep the file and previously matched real groups`() = runBlocking {
        val known = song("local:1", "Tagged title", "Tagged artist")
        val missing = song("local:2", " <unknown> ", " null ")
        val knownFormat = Format(known.id, 0, "audio/flac", 512, 2048, 10)
        val missingFormat = knownFormat.copy(songId = missing.id)
        val (original) = Database.indexDeviceTracks(
            listOf(IndexedDeviceTrack(known, knownFormat, "Tagged album", null, 1)),
        ) { true }
        val (rescanned) = Database.indexDeviceTracks(
            listOf(
                IndexedDeviceTrack(known.copy(title = "", artistsText = null), knownFormat, null, null, null),
                IndexedDeviceTrack(missing, missingFormat, "null", " <UNKNOWN> ", null),
            ),
        ) { true }

        assertEquals(setOf(known.id, missing.id), rescanned.songIds)
        assertEquals(original.albumSongIds, rescanned.albumSongIds)
        assertEquals(original.artistSongIds, rescanned.artistSongIds)
        assertEquals(known, Database.songTable.findByIdDirect(known.id))
        val untagged = Database.songTable.findByIdDirect(missing.id)
        assertEquals("", untagged?.title)
        assertNull(untagged?.artistsText)
        assertNull(localAudioTitle(null, " "))
        assertEquals("track.flac", localAudioTitle("null", "track.flac"))
    }

    // JUnit 4 needs a synchronous entry point to the suspending Room transaction.
    @Test
    fun `changed source refreshes real tags and protects manual and previously valid fields`() = runBlocking {
        val known = song("local:1", "First title", "First artist")
        val edited = song("local:2", "modified:e:Manual title", "modified:Manual artist")
        val format = Format(known.id, 0, "audio/flac", 512, 2048, 10)
        Database.indexDeviceTracks(
            listOf(
                IndexedDeviceTrack(known, format, null, null, null),
                IndexedDeviceTrack(known.copy(id = edited.id), format.copy(songId = edited.id), null, null, null),
            ),
        ) { true }
        Database.songTable.upsert(edited)

        val updated = known.copy(title = "Second title", artistsText = "Second artist")
        val changed = format.copy(lastModified = 20)
        Database.indexDeviceTracks(
            listOf(
                IndexedDeviceTrack(updated, changed, null, null, null),
                IndexedDeviceTrack(updated.copy(id = edited.id), changed.copy(songId = edited.id), null, null, null),
            ),
        ) { true }
        assertEquals(updated, Database.songTable.findByIdDirect(known.id))
        assertEquals(edited, Database.songTable.findByIdDirect(edited.id))

        Database.indexDeviceTracks(
            listOf(IndexedDeviceTrack(
                updated.copy(title = "Filename.flac", artistsText = null),
                changed.copy(lastModified = 30),
                null,
                null,
                null,
                hasTaggedTitle = false,
            )),
        ) { true }
        assertEquals(updated, Database.songTable.findByIdDirect(known.id))
    }

    // JUnit 4 needs a synchronous entry point to the suspending Room transaction.
    @Test
    fun `rescan removes an invalid synthetic album link and retains real links`() = runBlocking {
        val song = song("local:1", "Tagged title", "Tagged artist")
        val format = Format(song.id, 0, "audio/flac", 512, 2048, 10)
        val synthetic = Album(DEVICE_ALBUM_PREFIX + "old", "null")
        val unrelated = Album("manual-album", "Real manual album")
        Database.songTable.insertIgnore(song)
        Database.albumTable.insertIgnore(synthetic)
        Database.albumTable.insertIgnore(unrelated)
        Database.songAlbumMapTable.map(song.id, synthetic.id, 1)
        Database.songAlbumMapTable.map(song.id, unrelated.id, 2)

        val (snapshot) = Database.indexDeviceTracks(
            listOf(IndexedDeviceTrack(song, format, "Real local album", null, 3)),
        ) { true }

        assertNull(Database.songAlbumMapTable.findPairPosition(song.id, synthetic.id))
        assertEquals(2, Database.songAlbumMapTable.findPairPosition(song.id, unrelated.id))
        val real = snapshot.albumIds.single()
        assertEquals(3, Database.songAlbumMapTable.findPairPosition(song.id, real))
    }

    private fun song(id: String, title: String, artist: String?) =
        Song(id, title, artist, durationText = "01:00", thumbnailUrl = null)
}
