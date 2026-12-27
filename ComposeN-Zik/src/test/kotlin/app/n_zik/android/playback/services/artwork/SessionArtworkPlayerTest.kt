package app.n_zik.android.playback.services.artwork

import java.io.File

import android.app.Application
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.hideMediaKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.lifecycle.playbackServiceSpy
import app.n_zik.android.playback.services.metadata.withCurrentTrackIdentity
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.database.tables.PlaybackTrackRow
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.automotive.mapping.SessionMediaItemMapper
import app.n_zik.android.playback.utils.asSmartShuffleRecommendation
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.EXPLICIT_BUNDLE_TAG
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.profiles.preferences.writeProfileEntries

/** Verifies metadata shared by notifications and Android Auto. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SessionArtworkPlayerTest {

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

    private fun emptyUpstream(): Player {
        val upstream = mockk<Player>()
        every { upstream.getMediaMetadata() } returns MediaMetadata.Builder().build()
        every { upstream.currentMediaItem } returns null
        every { upstream.isCurrentMediaItemLive } returns false
        return upstream
    }

    private fun upstreamWith(title: String?, artist: String?, mediaId: String): Player {
        val upstream = mockk<Player>()
        every { upstream.getMediaMetadata() } returns MediaMetadata.Builder()
            .apply {
                title?.let { setTitle(it) }
                artist?.let { setArtist(it) }
            }
            .setArtworkUri("https://img.example.com/cover.jpg".toUri())
            .build()
        every { upstream.currentMediaItem } returns MediaItem.Builder().setMediaId(mediaId).build()
        every { upstream.playbackState } returns Player.STATE_READY
        every { upstream.isCurrentMediaItemLive } returns false
        every { upstream.duration } returns C.TIME_UNSET
        return upstream
    }

    private fun idleUpstreamWith(mediaId: String): Player {
        val upstream = mockk<Player>()
        every { upstream.getMediaMetadata() } returns MediaMetadata.Builder().build()
        every { upstream.currentMediaItem } returns MediaItem.Builder().setMediaId(mediaId).build()
        every { upstream.playbackState } returns Player.STATE_IDLE
        every { upstream.isCurrentMediaItemLive } returns false
        every { upstream.duration } returns C.TIME_UNSET
        return upstream
    }

    @Test
    fun `smart shuffle preserves the artists used by the car display`() {
        stubAppContext()
        val upstream = upstreamWith("Heartless", "Kanye West", "recommended")
        val source = MediaItem.Builder().setMediaId("recommended").setMediaMetadata(upstream.mediaMetadata)
            .build().asSmartShuffleRecommendation(true)
        every { upstream.currentMediaItem } returns source
        val session = SessionArtworkPlayer(upstream)

        val standard = session.mediaMetadata
        assertNull(standard.displayTitle)
        assertEquals("Kanye West", standard.artist.toString())
        assertEquals("🔀✨ Heartless", standard.title.toString())

        val customTitle = source.mediaMetadata.buildUpon().setDisplayTitle("Heartless").build()
        every { upstream.mediaMetadata } returns customTitle
        val custom = session.mediaMetadata
        assertEquals("🔀✨ Heartless", custom.displayTitle.toString())
        assertEquals("Kanye West", custom.subtitle.toString())
    }

    @Test
    fun `ordinary explicit tracks keep one badge in the queue and the notification session`() {
        stubAppContext()
        val upstream = upstreamWith("Unforgettable", "French Montana", "track")
        val metadata = upstream.mediaMetadata.buildUpon()
            .setExtras(android.os.Bundle().apply { putBoolean(EXPLICIT_BUNDLE_TAG, true) })
            .build()
        for (title in listOf("Unforgettable", "🅴 Unforgettable")) {
            val item = MediaItem.Builder().setMediaId("track")
                .setMediaMetadata(metadata.buildUpon().setTitle(title).build()).build()
            every { upstream.currentMediaItem } returns item
            every { upstream.currentTimeline } returns SinglePeriodTimeline(60_000_000, true, false, false, null, item)
            val session = SessionArtworkPlayer(upstream)
            val published = session.currentTimeline.getWindow(0, Timeline.Window()).mediaItem.mediaMetadata
            assertEquals("🅴 Unforgettable", published.title.toString())
            assertEquals("🅴 Unforgettable", session.mediaMetadata.title.toString())
            assertEquals("French Montana", session.mediaMetadata.artist.toString())
        }
    }

    @Test
    fun `the car queue decorates only the projected recommendation`() {
        stubAppContext()
        val upstream = upstreamWith("Track", "Artist", "recommended")
        val media = Song("recommended", "e:Track", "Artist", "1:00", null)
            .asMediaItem.asSmartShuffleRecommendation(true)
        val timeline = SinglePeriodTimeline(60_000_000, true, false, false, null, media)
        every { upstream.currentTimeline } returns timeline
        val session = SessionArtworkPlayer(upstream)

        val row = session.currentTimeline.getWindow(0, Timeline.Window()).mediaItem
        assertEquals("🔀✨ 🅴 Track", row.mediaMetadata.title.toString())
        assertEquals("Artist", row.mediaMetadata.artist.toString())
        assertEquals(media.mediaId, row.mediaId)
        assertEquals(media.mediaMetadata.title, timeline.getWindow(0, Timeline.Window()).mediaItem.mediaMetadata.title)
    }

    @Test
    fun `phone retains the original file and the session publishes its seekable source without artwork bytes`() {
        stubAppContext()
        val file = File.createTempFile("session-artwork-source", ".jpg", app.cacheDir)
        try {
            val source = file.toURI().toString()
            val song = Song("stream-abc", "Title", "Artist", "1:00", source)
            val item = song.asMediaItem
            assertEquals(source.toUri(), item.mediaMetadata.artworkUri)
            assertNull(item.mediaMetadata.artworkData)
            val upstream = upstreamWith("Title", "Artist", song.id)
            every { upstream.currentMediaItem } returns item
            every { upstream.mediaMetadata } returns item.mediaMetadata

            val session = SessionArtworkPlayer(upstream)
            val provider = requireNotNull(session.mediaMetadata.artworkUri)
            assertEquals("source", provider.pathSegments.first())
            assertEquals(file.canonicalFile, ArtworkContentProvider.registeredSourceFile(app, getActiveProfile(app), provider))
            assertEquals(provider, session.mediaMetadata.artworkUri)
            assertNull(session.mediaMetadata.artworkData)
        } finally {
            file.delete()
        }
    }

    @Test
    fun `selected custom provider cover wins over recoverable remote original`() {
        stubAppContext()
        val upstream = upstreamWith("Song", "Artist", "stream-abc")
        val cover = ArtworkContentProvider.uriFor("stream-abc")
        val metadata = upstream.mediaMetadata.buildUpon().setArtworkUri(cover).setExtras(Bundle().apply {
            putBoolean("isCoverModified", true)
            putString(SessionMediaItemMapper.ORIGINAL_ARTWORK_SOURCE_EXTRA, "https://img.example.com/original.jpg")
        }).build()
        every { upstream.mediaMetadata } returns metadata
        every { upstream.currentMediaItem } returns MediaItem.Builder().setMediaId("stream-abc")
            .setMediaMetadata(metadata).build()
        val published = SessionArtworkPlayer(upstream).mediaMetadata
        assertEquals(ArtworkContentProvider.bindLocalRequestUri(app, getActiveProfile(app), cover), published.artworkUri)
        assertEquals(true, published.extras?.getBoolean("isCoverModified"))
    }

    @Test
    fun `the same legacy route publishes a distinct uri for each new profile item`() {
        stubAppContext()
        check(app.writeProfileEntries(listOf("secondary" to "Secondary")))
        val songId = "local:42"
        val legacy = ArtworkContentProvider.uriFor(songId)
        val upstream = upstreamWith("Song", "Artist", songId)
        val metadata = upstream.mediaMetadata.buildUpon().setArtworkUri(legacy).build()
        val firstItem = MediaItem.Builder().setMediaId(songId).setMediaMetadata(metadata).build()
        every { upstream.mediaMetadata } returns metadata
        every { upstream.currentMediaItem } returns firstItem

        val session = SessionArtworkPlayer(upstream)
        val firstUri = requireNotNull(session.mediaMetadata.artworkUri)
        assertEquals(ArtworkContentProvider.scopedUriFor(app, "default", songId), firstUri)

        every { upstream.currentMediaItem } returns firstItem.buildUpon().build()
        setActiveProfile("secondary", app)
        session.refreshArtwork()
        assertNull(session.mediaMetadata.artworkUri)

        every { upstream.currentMediaItem } returns firstItem.buildUpon().build()
        val nextUri = requireNotNull(session.mediaMetadata.artworkUri)
        assertEquals(ArtworkContentProvider.scopedUriFor(app, "secondary", songId), nextUri)
        assertNotEquals(firstUri, nextUri)
    }

    @Test
    fun `blank title and artist are replaced with the localized placeholders`() {
        stubAppContext()
        val metadata = SessionArtworkPlayer(upstreamWith("", "", "stream-abc")).getMediaMetadata()

        assertEquals(app.getString(R.string.metadata_unknown_title), metadata.title.toString())
        assertEquals(app.getString(R.string.metadata_unknown_artist), metadata.artist.toString())
    }

    @Test
    fun `null title and artist are replaced with the localized placeholders`() {
        stubAppContext()
        val metadata = SessionArtworkPlayer(upstreamWith(null, null, "stream-abc")).getMediaMetadata()

        assertEquals(app.getString(R.string.metadata_unknown_title), metadata.title.toString())
        assertEquals(app.getString(R.string.metadata_unknown_artist), metadata.artist.toString())
    }

    @Test
    fun `present title and artist are left untouched`() {
        stubAppContext()
        val metadata = SessionArtworkPlayer(upstreamWith("Real Title", "Real Artist", "stream-abc")).getMediaMetadata()

        assertEquals("Real Title", metadata.title.toString())
        assertEquals("Real Artist", metadata.artist.toString())
    }

    private fun MediaItem.projectCredit(stored: String?, linked: String? = null): MediaItem {
        val row = PlaybackTrackRow(
            Song(mediaId, "Title", stored, durationText = null, thumbnailUrl = null),
            listOfNotNull(linked?.let { Artist("UC1234567890123456789012", it) }),
            emptyList(),
        )
        return withCurrentTrackIdentity(row) { null }
    }

    @Test
    fun `session listeners receive linked and manual credits from committed identity`() {
        stubAppContext()
        val upstream = upstreamWith("Title", "Old Credit", "stream-abc")
        justRun { upstream.addListener(any()) }
        var current = requireNotNull(upstream.currentMediaItem)
        every { upstream.currentMediaItem } answers { current }
        val session = SessionArtworkPlayer(upstream)
        val events = mutableListOf<String>()
        session.addListener(object : Player.Listener {
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                events += mediaMetadata.artist.toString()
            }
        })

        val service = playbackServiceSpy()
        try {
            justRun { service.updateDownloadedState() }
            justRun { service.updateWidgets() }
            service.currentMediaItem.value = current
            current = current.projectCredit("Old Credit", "Bigflo & Oli")
            service.events.refreshCurrentTrackIdentity(current, session)
            assertEquals(listOf("Bigflo & Oli"), session.mediaMetadata.extras?.getStringArrayList("artistNames"))
            current = current.projectCredit("modified:Manual Credit", "Bigflo & Oli")
            service.events.refreshCurrentTrackIdentity(current, session)
            service.events.refreshCurrentTrackIdentity(current, session)

            assertEquals(listOf("Bigflo & Oli", "Manual Credit"), events)
            assertEquals("Manual Credit", session.mediaMetadata.artist)
        } finally {
            service.coroutineScope.cancel()
        }
    }

    @Test
    fun `a late projection cannot replace or republish the next track`() {
        stubAppContext()
        val upstream = upstreamWith("Next Title", "Next Credit", "stream-abc")
        justRun { upstream.addListener(any()) }
        val session = SessionArtworkPlayer(upstream)
        val oldItem = requireNotNull(upstream.currentMediaItem)
        val nextItem = MediaItem.Builder().setMediaId("different-track").setMediaMetadata(upstream.mediaMetadata).build()
        val service = playbackServiceSpy()
        try {
            service.currentMediaItem.value = oldItem
            val lateResult = oldItem.projectCredit("modified:Previous Credit")
            every { upstream.currentMediaItem } returns nextItem
            service.currentMediaItem.value = nextItem
            val publications = mutableListOf<MediaMetadata>()
            session.addListener(object : Player.Listener {
                override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                    publications += mediaMetadata
                }
            })

            service.events.refreshCurrentTrackIdentity(lateResult, session)

            assertSame(nextItem, service.currentMediaItem.value)
            assertEquals("Next Credit", session.mediaMetadata.artist)
            assertEquals(emptyList<MediaMetadata>(), publications)
        } finally {
            service.coroutineScope.cancel()
        }
    }

    @Test
    fun `a projected credit stays with the owning profile`() {
        stubAppContext()
        val originalProfile = getActiveProfile(app)
        val upstream = upstreamWith("Title", "Queued Credit", "stream-abc")
        val session = SessionArtworkPlayer(upstream)
        val projected = requireNotNull(upstream.currentMediaItem).projectCredit("modified:Original Profile Credit")
        every { upstream.currentMediaItem } returns projected
        assertEquals("Original Profile Credit", session.mediaMetadata.artist)

        try {
            setActiveProfile("session-credit-test", app)
            val retained = projected.mediaMetadata.buildUpon().setSubtitle("Original Profile Credit").build()
            every { upstream.mediaMetadata } returns retained
            session.refreshArtwork()
            val hidden = session.mediaMetadata
            assertEquals(app.getString(R.string.metadata_unknown_artist), hidden.artist)
            assertNull(hidden.subtitle)
            assertNull(hidden.extras?.getStringArrayList("artistNames"))
            assertEquals("Original Profile Credit", retained.artist)
            every { upstream.mediaMetadata } returns MediaMetadata.Builder().setArtist("Queued Credit").build()
            session.refreshTrackIdentity()
            assertEquals("Queued Credit", session.mediaMetadata.artist)
        } finally {
            setActiveProfile(originalProfile, app)
        }
    }

    @Test
    fun `missing committed credit uses the localized fallback`() {
        stubAppContext()
        val upstream = upstreamWith("Title", "Stale Credit", "stream-abc")
        val projected = requireNotNull(upstream.currentMediaItem).projectCredit(null)
        every { upstream.currentMediaItem } returns projected
        assertEquals(app.getString(R.string.metadata_unknown_artist), SessionArtworkPlayer(upstream).mediaMetadata.artist)
    }

    @Test
    fun `an empty player keeps its metadata untouched without placeholders`() {
        stubAppContext()
        val metadata = SessionArtworkPlayer(emptyUpstream()).getMediaMetadata()

        assertNull(metadata.title)
        assertNull(metadata.artist)
        assertNull(metadata.artworkUri)
    }

    @Test
    fun `an empty player with artwork keeps the artwork untouched`() {
        stubAppContext()
        val upstream = mockk<Player>()
        every { upstream.getMediaMetadata() } returns MediaMetadata.Builder()
            .setArtworkUri("https://img.example.com/cover.jpg".toUri())
            .build()
        every { upstream.currentMediaItem } returns null
        every { upstream.isCurrentMediaItemLive } returns false
        val metadata = SessionArtworkPlayer(upstream).getMediaMetadata()

        assertNull(metadata.title)
        assertNull(metadata.artist)
        assertEquals("https://img.example.com/cover.jpg", metadata.artworkUri?.toString())
    }

    @Test
    fun `an IDLE player with a loaded untagged track publishes metadata without placeholders`() {
        stubAppContext()
        val metadata = SessionArtworkPlayer(idleUpstreamWith("stream-abc")).getMediaMetadata()

        assertNull(metadata.title)
        assertNull(metadata.artist)
    }

    @Test
    fun `hiding artwork redacts public session copies and restoring leaves queue data intact`() {
        stubAppContext()
        MediaVisibility.bind(app)
        val uri = "https://img.example.com/cover.jpg".toUri()
        val extras = Bundle().apply {
            putString(SessionMediaItemMapper.ORIGINAL_ARTWORK_SOURCE_EXTRA, uri.toString())
            putString("thumbnailUrl", uri.toString())
            putString("other", "kept")
        }
        val metadata = MediaMetadata.Builder()
            .setTitle("Track")
            .setArtworkUri(uri)
            .setArtworkData(byteArrayOf(1, 2, 3), MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            .setExtras(extras)
            .build()
        val item = MediaItem.Builder().setMediaId("track").setMediaMetadata(metadata).build()
        val upstream = upstreamWith("Track", "Artist", "track")
        every { upstream.currentMediaItem } returns item
        every { upstream.getMediaItemAt(0) } returns item
        every { upstream.mediaMetadata } returns metadata
        every { upstream.playlistMetadata } returns metadata
        val session = SessionArtworkPlayer(upstream)
        try {
            assertSame(item, session.currentMediaItem)
            app.preferences.edit().putBoolean(hideMediaKey, true).commit()
            session.refreshArtwork()
            for (published in listOf(
                session.mediaMetadata,
                requireNotNull(session.currentMediaItem).mediaMetadata,
                session.getMediaItemAt(0).mediaMetadata,
                session.playlistMetadata,
            )) {
                assertEquals("Track", published.title.toString())
                assertNull(published.artworkUri)
                assertNull(published.artworkData)
                assertNull(published.extras?.getString(SessionMediaItemMapper.ORIGINAL_ARTWORK_SOURCE_EXTRA))
                assertNull(published.extras?.getString("thumbnailUrl"))
                assertEquals("kept", published.extras?.getString("other"))
            }
            assertEquals(uri, item.mediaMetadata.artworkUri)
            assertEquals(uri.toString(), extras.getString("thumbnailUrl"))
            app.preferences.edit().putBoolean(hideMediaKey, false).commit()
            session.refreshArtwork()
            assertSame(item, session.currentMediaItem)
            assertEquals(uri, session.playlistMetadata.artworkUri)
        } finally {
            app.preferences.edit().remove(hideMediaKey).commit()
        }
    }

}
