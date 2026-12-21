package app.n_zik.android.playback.services.automotive.models.mapping

import android.app.Application
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.models.Song
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.database.tables.PlaybackTrackRow
import app.n_zik.android.playback.services.session.SessionMetadataFallbacks
import app.n_zik.android.playback.services.session.SessionMetadataFallbacks.playbackArtistTag
import app.n_zik.android.playback.services.session.SessionMetadataFallbacks.playbackTitleTag
import app.n_zik.android.playback.services.metadata.withCurrentTrackIdentity
import app.n_zik.android.core.media.asSong
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SessionMediaItemMapperMetadataFallbackTest {

    private lateinit var app: Application

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun stubAppContext() {
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        app = ApplicationProvider.getApplicationContext<Application>()
        every { appContext() } returns app
    }

    @Test
    fun `mapSongToMediaItem queue path replaces blank title and artist with the placeholders`() {
        stubAppContext()
        val song = Song(
            id = "stream-abc",
            title = "",
            durationText = "3:00",
            thumbnailUrl = "https://img.example.com/cover.jpg"
        )

        val item = SessionMediaItemMapper.mapSongToMediaItem(song, path = "album", loadArtwork = false)

        assertEquals(app.getString(R.string.metadata_unknown_title), item.mediaMetadata.title.toString())
        assertEquals(app.getString(R.string.metadata_unknown_artist), item.mediaMetadata.artist.toString())
        assertNull(item.mediaMetadata.playbackTitleTag)
        assertNull(item.mediaMetadata.playbackArtistTag)
        assertEquals("", item.asSong.title)
        assertEquals("", item.asSong.artistsText)
    }

    @Test
    fun `mapSongToMediaItem persistent queue replaces blank title and artist with the placeholders`() {
        stubAppContext()
        val song = Song(
            id = "stream-def",
            title = "",
            artistsText = null,
            durationText = "3:00",
            thumbnailUrl = "https://img.example.com/cover.jpg"
        )

        val item = SessionMediaItemMapper.mapSongToMediaItem(song, isFromPersistentQueue = true, loadArtwork = false)

        assertEquals(app.getString(R.string.metadata_unknown_title), item.mediaMetadata.title.toString())
        assertEquals(app.getString(R.string.metadata_unknown_artist), item.mediaMetadata.artist.toString())
    }

    @Test
    fun `mapSongToMediaItem local song without an artist tag keeps the filename title and uses the artist placeholder`() {
        stubAppContext()
        val song = Song(id = "local:77", title = "Filename", durationText = "3:00", thumbnailUrl = null)

        val item = SessionMediaItemMapper.mapSongToMediaItem(song, isFromPersistentQueue = true, loadArtwork = false)

        assertEquals("Filename", item.mediaMetadata.title.toString())
        assertEquals(app.getString(R.string.metadata_unknown_artist), item.mediaMetadata.artist.toString())
    }

    @Test
    fun `local Android Auto fallbacks are display-only and actual matching tags survive`() {
        stubAppContext()
        val titleLabel = app.getString(R.string.metadata_unknown_title)
        val artistLabel = app.getString(R.string.metadata_unknown_artist)
        val missing = Song(
            id = "local:78",
            title = "modified:e:" + MediaStore.UNKNOWN_STRING,
            artistsText = MediaStore.UNKNOWN_STRING,
            durationText = "3:00",
            thumbnailUrl = null,
        )
        val generated = SessionMediaItemMapper.mapSongToMediaItem(missing, isFromPersistentQueue = true, loadArtwork = false)
        val extras = checkNotNull(generated.mediaMetadata.extras)
        assertEquals(titleLabel, generated.mediaMetadata.title.toString())
        assertEquals(artistLabel, generated.mediaMetadata.artist.toString())
        assertTrue(extras.getBoolean(SessionMetadataFallbacks.LOCAL_TITLE_FALLBACK_EXTRA))
        assertTrue(extras.getBoolean(SessionMetadataFallbacks.LOCAL_ARTIST_FALLBACK_EXTRA))
        assertEquals("modified:e:", generated.asSong.title)
        assertNull(generated.asSong.artistsText)

        val missingRow = PlaybackTrackRow(missing, emptyList(), emptyList())
        val reconciled = generated.withCurrentTrackIdentity(missingRow) { null }
        assertNull(reconciled.mediaMetadata.title)
        assertNull(reconciled.mediaMetadata.artist)
        assertEquals(generated.localConfiguration, reconciled.localConfiguration)
        val published = SessionMediaItemMapper.withMetadataFallbacks(reconciled)
        assertEquals(titleLabel, published.mediaMetadata.title.toString())
        assertEquals(artistLabel, published.mediaMetadata.artist.toString())
        assertEquals("modified:e:", published.asSong.title)
        assertNull(published.asSong.artistsText)

        val tagged = missing.copy(title = titleLabel, artistsText = artistLabel)
        val taggedItem = SessionMediaItemMapper.mapSongToMediaItem(tagged, path = "album", loadArtwork = false)
        assertEquals(titleLabel, taggedItem.asSong.title)
        assertEquals(artistLabel, taggedItem.asSong.artistsText)
        val taggedExtras = taggedItem.mediaMetadata.extras
        assertFalse(taggedExtras?.getBoolean(SessionMetadataFallbacks.LOCAL_TITLE_FALLBACK_EXTRA) == true)
        assertFalse(taggedExtras?.getBoolean(SessionMetadataFallbacks.LOCAL_ARTIST_FALLBACK_EXTRA) == true)
        val taggedRow = PlaybackTrackRow(tagged, emptyList(), emptyList())
        // An unmarked replacement preserves a provisional explicit flag until explicitly cleared.
        val flagged = generated.withCurrentTrackIdentity(taggedRow) { null }
        assertEquals(titleLabel, flagged.mediaMetadata.playbackTitleTag)
        assertEquals("e:$titleLabel", flagged.asSong.title)
        assertEquals(artistLabel, flagged.asSong.artistsText)
        val unmarked = SessionMediaItemMapper.mapSongToMediaItem(
            missing.copy(title = MediaStore.UNKNOWN_STRING), isFromPersistentQueue = true, loadArtwork = false,
        )
        val refreshed = unmarked.withCurrentTrackIdentity(taggedRow) { null }
        assertEquals(titleLabel, refreshed.asSong.title)
        assertEquals(artistLabel, refreshed.asSong.artistsText)
    }

    @Test
    fun `remote tags identical to the localized display labels stay real`() {
        stubAppContext()
        val title = app.getString(R.string.metadata_unknown_title)
        val artist = app.getString(R.string.metadata_unknown_artist)
        val song = Song("stream-real", title, artist, durationText = null, thumbnailUrl = null)
        val item = SessionMediaItemMapper.mapSongToMediaItem(song, isFromPersistentQueue = true, loadArtwork = false)
        val projected = item.withCurrentTrackIdentity(PlaybackTrackRow(song, emptyList(), emptyList())) { null }

        assertEquals(title, projected.mediaMetadata.playbackTitleTag)
        assertEquals(artist, projected.mediaMetadata.playbackArtistTag)
        assertEquals(title, projected.asSong.title)
        assertEquals(artist, projected.asSong.artistsText)
    }

    @Test
    fun `mapSongToMediaItem keeps present title and artist untouched`() {
        stubAppContext()
        val song = Song(
            id = "stream-ghi",
            title = "Real Title",
            artistsText = "Real Artist",
            durationText = "3:00",
            thumbnailUrl = "https://img.example.com/cover.jpg"
        )

        val item = SessionMediaItemMapper.mapSongToMediaItem(song, path = "album", loadArtwork = false)

        assertEquals("Real Title", item.mediaMetadata.title.toString())
        assertEquals("Real Artist", item.mediaMetadata.artist.toString())
    }
}
