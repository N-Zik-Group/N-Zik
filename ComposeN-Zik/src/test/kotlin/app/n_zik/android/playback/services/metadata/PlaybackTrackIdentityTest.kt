package app.n_zik.android.playback.services.metadata

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.n_zik.android.playback.services.streaming.CommittedExplicitMarker
import app.n_zik.android.playback.services.streaming.PROVISIONAL_EXPLICIT_MARKER_EXTRA
import app.n_zik.android.playback.services.streaming.committedExplicitMarker
import app.n_zik.android.playback.services.streaming.provisionalExplicitMarker
import app.n_zik.android.playback.services.streaming.withoutControllerTitleDecisions
import app.n_zik.android.data.metadata.EXPLICIT_CLEAR_PREFIX
import app.n_zik.android.data.database.tables.PlaybackTrackRow
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.data.metadata.renamedSongTitle
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.core.media.ARTIST_LINKED_NAMES_EXTRA
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.isExplicit
import app.n_zik.android.core.media.withPlaybackAlbum
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaybackTrackIdentityTest {
    @Test
    fun `manual credits win over linked names and leave Listen Together metadata untouched`() {
        val manual = row.copy(song = row.song.copy(artistsText = "modified:Bigflo & Oli"))
        val projected = item.withCurrentTrackIdentity(manual) { null }
        assertEquals("Bigflo & Oli", projected.mediaMetadata.artist)
        assertEquals(listOf("Bigflo & Oli"), projected.mediaMetadata.extras?.getStringArrayList("artistNames"))
        assertTrue(projected.mediaMetadata.extras?.getBoolean("isArtistModified") == true)
        assertSame(projected, projected.withCurrentTrackIdentity(manual) { null })

        val hostMetadata = item.mediaMetadata.buildUpon().setExtras(Bundle().apply {
            putBoolean(ListenTogetherPlayerBridge.LISTEN_TOGETHER_EXTRA, true)
        }).build()
        val host = item.buildUpon().setMediaMetadata(hostMetadata).build()
        assertSame(host, host.withCurrentTrackIdentity(manual) { null })
    }

    @Test
    fun `an ID-only snapshot adopts the discovered cover without replacing the media source`() {
        val sparse = item.buildUpon().setMediaMetadata(MediaMetadata.EMPTY).build()
        val source = "https://example.test/discovered-cover"
        val filled = row.copy(song = row.song.copy(thumbnailUrl = source, durationText = "3:48"))

        val updated = sparse.withCurrentTrackIdentity(filled) { null }

        assertEquals(Uri.parse(source), updated.mediaMetadata.artworkUri)
        assertEquals("Corrected Title", updated.mediaMetadata.title.toString())
        assertEquals("3:48", updated.mediaMetadata.extras?.getString("durationText"))
        assertEquals(sparse.localConfiguration, updated.localConfiguration)
        assertSame(updated, updated.withCurrentTrackIdentity(filled) { null })
    }

    @Test
    fun `stale snapshots keep their chosen edition and audio source while adopting committed identity`() {
        val snapshot = item.withPlaybackAlbum("MPRE-deluxe", "Old Deluxe")
        val corrected = snapshot.withCurrentTrackIdentity(row) { null }

        assertEquals("Corrected Title", corrected.mediaMetadata.title.toString())
        assertEquals("Verified Artist", corrected.mediaMetadata.artist.toString())
        assertEquals(listOf("UC1234567890123456789012"), corrected.mediaMetadata.extras?.getStringArrayList("artistIds"))
        assertEquals("MPRE-deluxe", corrected.mediaMetadata.extras?.getString("albumId"))
        assertEquals("Deluxe", corrected.mediaMetadata.albumTitle.toString())
        assertEquals(snapshot.localConfiguration, corrected.localConfiguration)
        assertEquals(snapshot.mediaMetadata.artworkUri, corrected.mediaMetadata.artworkUri)
        assertSame(corrected, corrected.withCurrentTrackIdentity(row) { null })
    }

    @Test
    fun `a corrected byline with no linked ID leaves no stale or invented artist destination`() {
        val unlinked = row.copy(artists = emptyList())
        val corrected = item.withCurrentTrackIdentity(unlinked) { null }

        assertEquals("Verified Artist", corrected.mediaMetadata.artist.toString())
        assertEquals(emptyList<String>(), corrected.mediaMetadata.extras?.getStringArrayList("artistIds"))
        assertEquals(emptyList<String>(), corrected.mediaMetadata.extras?.getStringArrayList(ARTIST_LINKED_NAMES_EXTRA))
    }

    @Test
    fun `a derived album association follows a committed replacement`() {
        val snapshot = item.withPlaybackAlbum("MPRE-previous", "Previous", derived = true)
        val current = row.copy(albums = listOf(Album("MPRE-current", "Current")))
        val corrected = snapshot.withCurrentTrackIdentity(current) { null }

        assertEquals("MPRE-current", corrected.mediaMetadata.extras?.getString("albumId"))
        assertEquals("Current", corrected.mediaMetadata.albumTitle.toString())
    }

    @Test
    fun `old local queued snapshots drop missing tags and keep explicit marking and the source`() {
        val snapshot = MediaItem.Builder().setMediaId("local:42")
            .setUri("content://media/external/audio/media/42").setCustomCacheKey("local:42")
            .setMediaMetadata(MediaMetadata.Builder().setTitle(" <unknown> ").setArtist("<unknown>")
                .setAlbumTitle("<unknown>").build())
            .build()
        val local = PlaybackTrackRow(
            Song("local:42", "modified:e:<unknown>", "<unknown>", durationText = null, thumbnailUrl = null),
            emptyList(),
            emptyList(),
        )

        val normalized = snapshot.withCurrentTrackIdentity(local) { null }
        assertNull(normalized.mediaMetadata.title)
        assertNull(normalized.mediaMetadata.artist)
        assertNull(normalized.mediaMetadata.albumTitle)
        assertNull(snapshot.asSong.artistsText)
        assertTrue(normalized.isExplicit)
        assertEquals(snapshot.localConfiguration, normalized.localConfiguration)

        val repaired = local.copy(song = local.song.copy(title = "modified:e:File Name.wav"))
        assertEquals("File Name.wav", snapshot.withCurrentTrackIdentity(repaired) { null }.mediaMetadata.title)
    }

    @Test
    fun `marker-only local titles keep the explicit extra without exposing a glyph as a title`() {
        val marker = Song(
            "local:42", "modified:e:", null, durationText = null, thumbnailUrl = "content://media/42",
        )
        val item = marker.asMediaItem
        assertNull(item.mediaMetadata.title)
        assertTrue(item.isExplicit)
        val oldSnapshot = item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setTitle("\uD83C\uDD74").build()).build()
        assertEquals("modified:e:", oldSnapshot.asSong.title)
        val row = PlaybackTrackRow(marker, emptyList(), emptyList())
        val repaired = oldSnapshot.withCurrentTrackIdentity(row) { null }
        assertNull(repaired.mediaMetadata.title)
        assertTrue(repaired.isExplicit)

        val named = marker.copy(title = "modified:e:File Name.wav").asMediaItem
        assertEquals("\uD83C\uDD74 File Name.wav", named.mediaMetadata.title)
        assertTrue(named.isExplicit)
    }

    @Test
    fun `committed local and canonical remote markers include first explicit rows and ignore ordinary metadata edits`() {
        fun row(id: String, title: String) = PlaybackTrackRow(
            Song(id, title, null, durationText = null, thumbnailUrl = null), emptyList(), emptyList(),
        )
        val previous = listOf(
            row("local:7", "Ordinary"),
            row("local:8", "modified:e:Was marked"),
            row("local:9", "modified:e:Unchanged marker"),
            row("abcdefghijk", "Remote"),
            row("lmnopqrstuv", "Previously unmarked"),
            row("synthetic", "Old simulated source"),
        ).associateBy { it.song.id }
        val latest = listOf(
            row("local:7", "modified:e:Now marked"),
            row("local:8", "Now clear"),
            row("local:9", "e:Reworded title"),
            row("abcdefghijk", "modified:e:Remote"),
            row("123456789ab", "e:Newly stored marked remote"),
            row("lmnopqrstuv", renamedSongTitle("e:Original", "Cleared by the user", explicitChoice = false)),
            row("synthetic", "e:Simulated source"),
        ).associateBy { it.song.id }

        assertEquals(
            setOf("local:7", "local:8", "abcdefghijk", "123456789ab", "lmnopqrstuv"),
            changedPlaybackMarkers(previous, latest),
        )
    }

    @Test
    fun `committed identity retains the source flag through projection and a manual override`() {
        val marked = item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(
            Bundle(item.mediaMetadata.extras).apply {
                putBoolean("androidx.media3.session.EXTRAS_KEY_IS_EXPLICIT", true)
            },
        ).build()).build()
        val legacy = row.copy(song = row.song.copy(title = "modified:explicit-clear:Renamed"))
        val projected = marked.withCurrentTrackIdentity(legacy) { null }
        val clearedTitle = renamedSongTitle(legacy.song.title, "Renamed", explicitChoice = false)
        val override = row.copy(song = row.song.copy(title = clearedTitle))
        val allowed = projected.withCurrentTrackIdentity(override) { null }

        assertTrue(projected.isExplicit)
        assertEquals("modified:explicit-clear:Renamed", projected.asSong.title)
        assertEquals(false, allowed.isExplicit)
        assertEquals("Renamed", allowed.mediaMetadata.title.toString())
        assertEquals("modified:Renamed", allowed.asSong.title)
        assertTrue(allowed.withCurrentTrackIdentity(legacy) { null }.isExplicit)
    }

    @Test
    fun `untrusted provider and media titles cannot create a clear decision`() {
        val rawTitle = renamedSongTitle("e:Original", "Literal provider title", explicitChoice = false)
        val provider = Innertube.SongItem(
            info = Innertube.Info(rawTitle, NavigationEndpoint.Endpoint.Watch(videoId = "abcdefghijk")),
            authors = emptyList(),
            album = null,
            durationText = null,
            thumbnail = null,
        )
        val externalItem = MediaItem.Builder().setMediaId("abcdefghijk")
            .setMediaMetadata(MediaMetadata.Builder().setTitle(rawTitle).build()).build()
        val externalModifiedItem = externalItem.buildUpon().setMediaMetadata(
            externalItem.mediaMetadata.buildUpon().setTitle("Literal provider title").setExtras(Bundle().apply {
                putBoolean("isTitleModified", true)
                putString("storedModifiedTitleMarker", EXPLICIT_CLEAR_PREFIX)
                putInt(PROVISIONAL_EXPLICIT_MARKER_EXTRA, 0)
                putBoolean("androidx.media3.session.EXTRAS_KEY_IS_EXPLICIT", true)
            }).build(),
        ).build()

        assertEquals(CommittedExplicitMarker.Unmarked, provider.asSong.title.committedExplicitMarker())
        assertEquals(CommittedExplicitMarker.Explicit, provider.copy(explicit = true).asSong.title.committedExplicitMarker())
        assertEquals(CommittedExplicitMarker.Unmarked, provider.asMediaItem.asSong.title.committedExplicitMarker())
        assertEquals(CommittedExplicitMarker.Unmarked, externalItem.asSong.title.committedExplicitMarker())
        assertTrue(externalModifiedItem.provisionalExplicitMarker() == true)
        assertEquals(CommittedExplicitMarker.Explicit, externalModifiedItem.asSong.title.committedExplicitMarker())
        assertEquals("explicit-clear:Literal provider title", externalItem.asSong.cleanTitle())
    }

    @Test
    fun `controller entries retain positive flags without internal title decisions`() {
        val extras = Bundle().apply {
            putBoolean("isTitleModified", true)
            putString("storedModifiedTitleMarker", "")
            putInt(PROVISIONAL_EXPLICIT_MARKER_EXTRA, 0)
            putBoolean("androidx.media3.session.EXTRAS_KEY_IS_EXPLICIT", true)
        }
        val controllerItem = item.buildUpon().setMediaMetadata(
            item.mediaMetadata.buildUpon().setExtras(extras).build(),
        ).build().withoutControllerTitleDecisions()

        assertTrue(controllerItem.isExplicit)
        assertEquals(true, controllerItem.provisionalExplicitMarker())
        assertEquals(CommittedExplicitMarker.Explicit, controllerItem.asSong.title.committedExplicitMarker())
    }

    private val item = MediaItem.Builder().setMediaId("track").setUri("https://example.test/track")
        .setCustomCacheKey("track").setMediaMetadata(
            MediaMetadata.Builder().setTitle("Stale Title").setArtist("Stale Artist")
                .setArtworkUri(Uri.parse("https://example.test/cover")).setExtras(Bundle().apply {
                    putStringArrayList("artistIds", arrayListOf("UC1234567890123456789013"))
                    putStringArrayList("artistNames", arrayListOf("Stale Artist"))
                }).build()
        ).build()

    private val row = PlaybackTrackRow(
        Song("track", "Corrected Title", "Verified Artist", durationText = null, thumbnailUrl = null),
        listOf(Artist("UC1234567890123456789012", "Verified Artist")),
        listOf(Album("MPRE-deluxe", "Deluxe"), Album("modified:MPRE-standard", "Other Edition")),
    )
}
