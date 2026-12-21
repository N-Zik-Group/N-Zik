package app.n_zik.android.feature.library.playlists.screen.tracks

import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.library.playlists.screen.actions.removablePlaylistDownloads
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint

/** Successive searches must always filter the original list (issue #606). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlaylistFilterTest {
    // Non-empty queries must return results and the fixtures require titles, so !! fails the test on either violation.

    @Test
    fun `parental playlist excludes provider and locally marked explicit tracks`() {
        val clean = songItem("clean", "Clean")
        val edited = songItem("edited", "Previously clean")
        val explicit = songItem("explicit", "Explicit", explicit = true)
        val tracks = listOf(clean, edited, explicit)
        val stored = mapOf(edited.key to edited.asSong.copy(title = "modified:e:Edited"))

        assertEquals(listOf(clean), tracks.parentallyAllowedPlaylistTracks(stored, true))
        assertSame(tracks, tracks.parentallyAllowedPlaylistTracks(stored, false))
    }

    @Test
    fun `both playlist shuffle entry points only mix the visible recommendations`() {
        val query = "match"
        val song = songItem("song", "Matching song")
        val visible = songItem("visible", "Original title").asSong.copy(thumbnailUrl = "https://example.org/cover.jpg")
        val hidden = songItem("hidden", "Hidden suggestion").asSong.copy(thumbnailUrl = "https://example.org/hidden.jpg")
        val recommendations = listOf(visible, hidden)
        val normal = CollectionSmartShuffle(true, true, false, recommendations, mockk(), {}, 10)
        val stored = mapOf(visible.id to visible.copy(title = "Matching suggestion"))
        val rows = playlistDisplayRows(listOf(song), recommendations, query, stored)
        val filtered = normal.forPlaylistPlayback(rows, query)
        val source = listOf(song.asMediaItem)

        assertEquals(setOf(song.key, visible.id), filtered.mix(source).map { it.mediaId }.toSet())
        val (mixed, index) = filtered.mixPlayback(source, 0)
        assertEquals(setOf(song.key, visible.id), mixed.map { it.mediaId }.toSet())
        assertEquals(song.key, mixed[index].mediaId)
        val (fromRecommendation, recommendationIndex) = filtered.mixPlayback(source + mixed.single { it.mediaId == visible.id }, 1)
        assertEquals(setOf(song.key, visible.id), fromRecommendation.map { it.mediaId }.toSet())
        assertEquals(visible.id, fromRecommendation[recommendationIndex].mediaId)

        val unfilteredRows = playlistDisplayRows(listOf(song), recommendations, "", stored)
        val restored = normal.forPlaylistPlayback(unfilteredRows, "")
        assertEquals(setOf(song.key, visible.id, hidden.id), restored.mix(source).map { it.mediaId }.toSet())
    }

    private fun songItem(
        id: String,
        title: String,
        artist: String? = null,
        album: String? = null,
        explicit: Boolean = false
    ) = Innertube.SongItem(
        info = Innertube.Info(
            name = title,
            endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id)
        ),
        authors = artist?.let {
            listOf(Innertube.Info(name = it, endpoint = NavigationEndpoint.Endpoint.Browse(browseId = "artist_$id")))
        },
        album = album?.let {
            Innertube.Info(name = it, endpoint = NavigationEndpoint.Endpoint.Browse(browseId = "album_$id"))
        },
        durationText = "3:00",
        thumbnail = null,
        explicit = explicit
    )

    private val fullList = listOf(
        songItem("id_a1", "Alpha One", artist = "Bob", album = "Album X"),
        songItem("id_b1", "Beta Two", artist = "Cara", album = "Album Y"),
        songItem("id_ab2", "Alpha Beta", artist = "Dan", album = "Album Z")
    )

    @Test
    fun `removal only offers current targets with download requests and counts each once`() {
        val (first, second, third) = fullList
        val selected = listOf(third, first, third)
        assertTrue(selected.removablePlaylistDownloads(emptySet()).none())
        assertTrue(selected.removablePlaylistDownloads(setOf(second.key)).none())
        assertEquals(listOf(third, first), selected.removablePlaylistDownloads(fullList.map { it.key }.toSet()).toList())
    }

    @Test
    fun `filtered rows count and time include only matching Smart Shuffle recommendations`() {
        val suggestion = songItem("extra", "Suggestion").asSong.copy(durationText = "1:15")
        val other = songItem("other", "Unrelated").asSong
        fun rows(query: String) = playlistDisplayRows(
            fullList.applyFilter(query).orEmpty(), listOf(suggestion, other), query, emptyMap(),
        )

        assertEquals(5, rows("").size)
        assertEquals(2, rows("").visibleRecommendationCount())
        assertEquals(795_000L, rows("").visiblePlaylistDuration())
        assertEquals(suggestion, rows("suggestion").single().song)
        assertEquals(1, rows("suggestion").visibleRecommendationCount())
        assertEquals(75_000L, rows("suggestion").visiblePlaylistDuration())
        assertEquals(0, rows("alpha").visibleRecommendationCount())
        assertTrue(rows("missing").isEmpty())
        assertEquals(0, rows("missing").visibleRecommendationCount())
        assertEquals(0L, rows("missing").visiblePlaylistDuration())
    }

    @Test
    fun `total uses the displayed duration from storage or the online fallback for each row`() {
        val withoutDuration = fullList[0].copy(durationText = null)
        val withDuration = fullList[1]
        val recommendation = songItem("extra", "Suggestion").asSong.copy(durationText = "0:30")
        val stored = listOf(
            withoutDuration.asSong.copy(durationText = "2:00"),
            withDuration.asSong.copy(durationText = null),
            recommendation.copy(durationText = "1:15"),
        ).associateBy { it.id }
        val rows = playlistDisplayRows(listOf(withoutDuration, withDuration), listOf(recommendation), "", stored)

        assertEquals(mapOf("id_a1" to "2:00", "id_b1" to "3:00", "extra" to "1:15"),
            rows.associate { it.song.id to it.song.durationText })
        assertEquals(375_000L, rows.visiblePlaylistDuration())
    }

    @Test
    fun `null list returns null`() {
        val list: List<Innertube.SongItem>? = null

        assertNull(list.applyFilter("alpha"))
    }

    @Test
    fun `null filter returns the list unchanged`() {
        assertSame(fullList, fullList.applyFilter(null))
    }

    @Test
    fun `blank filter returns the list unchanged`() {
        assertSame(fullList, fullList.applyFilter("   "))
    }

    @Test
    fun `title match is case-insensitive`() {
        val result = fullList.applyFilter("beta")!!

        assertEquals(2, result.size)
        assertTrue(result.all { it.asMediaItem.mediaMetadata.title!!.contains("beta", true) })
    }

    @Test
    fun `artist match is case-insensitive`() {
        val result = fullList.applyFilter("cara")!!

        assertEquals(1, result.size)
        assertEquals("id_b1", result.single().key)
    }

    @Test
    fun `search matches the title and artist shown after editing metadata`() {
        val original = fullList.first()
        val edited = original.asSong.copy(title = "Renamed track", artistsText = "Edited artist")
        val storedSongs = mapOf(edited.id to edited)

        assertEquals(listOf(original), fullList.applyFilter("renamed", storedSongs))
        assertEquals(listOf(original), fullList.applyFilter("edited artist", storedSongs))
        assertTrue(fullList.applyFilter("alpha one", storedSongs).orEmpty().isEmpty())
    }

    @Test
    fun `recommendation search follows the displayed edits and preserves its playback source`() {
        val source = songItem("extra", "Provider title", artist = "Provider artist").asSong
        val edited = source.copy(title = "Edited title", artistsText = "Edited artist")
        val stored = mapOf(edited.id to edited)
        fun rows(query: String) = playlistDisplayRows(
            fullList.applyFilter(query, stored).orEmpty(), listOf(source), query, stored,
        )

        for (query in listOf("edited title", "EDITED ARTIST")) {
            val row = rows(query).single()
            assertEquals(edited, row.song)
            assertSame(source, row.source.recommendation)
        }
        assertTrue(rows("provider").isEmpty())
    }

    @Test
    fun `album match is case-insensitive`() {
        val result = fullList.applyFilter("ALBUM Y")!!

        assertEquals(1, result.size)
        assertEquals("id_b1", result.single().key)
    }

    @Test
    fun `explicit song title still matches its plain title text`() {
        val explicitList = listOf(songItem("id_exp", "Gamma", explicit = true))

        val result = explicitList.applyFilter("gamma")!!

        assertEquals(1, result.size)
        assertEquals("id_exp", result.single().key)
    }

    @Test
    fun `a filter always applies to the full list, not an already filtered one`() {
        val filteredAlpha = fullList.applyFilter("alpha")!!
        assertEquals(2, filteredAlpha.size)

        val filteredBeta = fullList.applyFilter("beta")!!
        assertEquals(2, filteredBeta.size)
        assertTrue(filteredBeta.any { it.key == "id_b1" })

        assertEquals(3, fullList.size)
    }

    @Test
    fun `a playlist row that cannot enter the queue retains only its non-playback swipes`() {
        for (action in PlaylistSwipeAction.entries) {
            assertEquals(action, action.withQueueAvailability(true))
            val expected = when (action) {
                PlaylistSwipeAction.PlayNext, PlaylistSwipeAction.Enqueue -> PlaylistSwipeAction.NoAction
                else -> action
            }
            assertEquals(expected, action.withQueueAvailability(false))
        }
    }

    @Test
    fun `playlist search playback indexes the matching playable rows by track id`() {
        val matches = fullList.applyFilter("beta").orEmpty()
        val disliked = setOf("id_b1")
        val (tracks, index) = checkNotNull(matches.playlistSongPlayback("id_ab2", disliked))
        assertEquals(listOf("id_ab2"), tracks.map(Innertube.SongItem::key))
        assertEquals(0, index)
        assertNull(matches.playlistSongPlayback("id_a1", disliked))
        assertNull(matches.playlistSongPlayback("id_b1", disliked))
    }
}
