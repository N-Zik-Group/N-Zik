package app.n_zik.android.feature.search.components.paging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import app.n_zik.android.data.metadata.renamedSongTitle
import app.n_zik.android.core.media.options.ContentType
import app.n_zik.android.models.Song
import app.n_zik.android.feature.player.screen.components.video.mergeManualVideos
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint

class OnlineSearchTrackRowsTest {
    @Test
    fun `recommendations hide pending and explicit tracks but preserve queries and manual clear choices`() {
        val song = song("song", explicit = false)
        val video = video("video", explicit = true)
        val suggestions = Innertube.SearchSuggestions(listOf("query"), song, null, null, null, video)
        val hidden = suggestions.copy(recommendedSong = null, recommendedVideo = null)
        val pending = OnlineSearchTrackRows(setOf("old"), emptyMap())
        val ready = OnlineSearchTrackRows(setOf(song.key, video.key), emptyMap())
        val marked = ready.copy(rows = mapOf(song.key to stored(song.key, true)))
        val edited = marked.copy(rows = marked.rows + (video.key to stored(video.key, false)))

        assertEquals(hidden, suggestions.visibleRecommendations(pending))
        assertEquals(suggestions.copy(recommendedVideo = null), suggestions.visibleRecommendations(ready))
        assertEquals(hidden, suggestions.visibleRecommendations(marked))
        assertEquals(suggestions.copy(recommendedSong = null), suggestions.visibleRecommendations(edited))
        val cleanVideo = this.video("video", explicit = false)
        val local = marked.copy(rows = marked.rows + (video.key to stored(video.key, true)))
        assertEquals(hidden, suggestions.copy(recommendedVideo = cleanVideo).visibleRecommendations(local))
    }

    @Test
    fun `song and video results use committed choices before provider flags`() {
        val markedSong = song("marked-song", explicit = false)
        val clearedSong = song("cleared-song", explicit = true)
        val markedVideo = video("marked-video", explicit = false)
        val clearedVideo = video("cleared-video", explicit = true)
        val explicitVideo = video("explicit-video", explicit = true)
        val explicitSong = song("explicit-song", explicit = true)
        val unmarkedVideo = video("unmarked-video", explicit = false)
        val items = listOf(markedSong, clearedSong, markedVideo, clearedVideo, explicitVideo, explicitSong, unmarkedVideo)
        val rows = listOf(
            stored(markedSong.key, explicit = true),
            stored(clearedSong.key, explicit = false),
            stored(markedVideo.key, explicit = true),
            stored(clearedVideo.key, explicit = false),
            stored(explicitVideo.key, explicit = null),
        ).associateBy(Song::id)

        val projection = projectItemsPage(items, ContentType.All, true, OnlineSearchTrackRows(items.onlineSearchTrackIds(), rows))

        assertEquals(listOf(clearedSong, clearedVideo, unmarkedVideo), projection.visibleItems)
        assertFalse(projection.waitingForTrackRows)
    }

    @Test
    fun `parental results wait for the matching batch and allow a completed empty lookup`() {
        val item = song("track", explicit = false)
        val items = listOf(item)
        val ids = items.onlineSearchTrackIds()

        val previous = projectItemsPage(items, ContentType.All, true, OnlineSearchTrackRows(setOf("older"), emptyMap()))
        val pending = projectItemsPage(items, ContentType.All, true, OnlineSearchTrackRows(emptySet(), emptyMap()))
        val ready = projectItemsPage(items, ContentType.All, true, OnlineSearchTrackRows(ids, emptyMap()))

        assertTrue(previous.waitingForTrackRows)
        assertTrue(previous.visibleItems.isEmpty())
        assertTrue(pending.waitingForTrackRows)
        assertTrue(pending.visibleItems.isEmpty())
        assertFalse(ready.waitingForTrackRows)
        assertEquals(items, ready.visibleItems)
    }

    @Test
    fun `disabled parental filter never waits and a remote badge also protects nonsearch videos`() {
        val items = listOf(song("track", explicit = true), video("video", explicit = true))
        val pending = OnlineSearchTrackRows(emptySet(), emptyMap())

        val disabled = projectItemsPage(items, ContentType.All, false, pending)
        val otherPage = projectItemsPage(items, ContentType.All, true, searchTrackRows = null)

        assertEquals(items, disabled.visibleItems)
        assertFalse(disabled.waitingForTrackRows)
        assertTrue(otherPage.visibleItems.isEmpty())
    }

    @Test
    fun `a pending continuation keeps resolved tracks and hides only new IDs`() {
        val existing = song("existing", explicit = false)
        val blocked = song("blocked", explicit = false)
        val incoming = video("incoming", explicit = false)
        val knownRows = mapOf(blocked.key to stored(blocked.key, explicit = true))
        val checked = OnlineSearchTrackRows(setOf(existing.key, blocked.key), knownRows)
        val merged = listOf(existing, blocked, incoming)
        val pending = projectItemsPage(merged, ContentType.All, true, checked)
        val completed = projectItemsPage(merged, ContentType.All, true, OnlineSearchTrackRows(merged.onlineSearchTrackIds(), knownRows))
        assertTrue(pending.waitingForTrackRows)
        assertEquals(listOf(existing), pending.visibleItems)
        assertFalse(completed.waitingForTrackRows)
        assertEquals(listOf(existing, incoming), completed.visibleItems)
    }

    @Test
    fun `manual video continuation cannot reveal a restricted duplicate or an unchecked local row`() {
        val first = video("duplicate", false)
        val local = video("local", false)
        val page = mergeManualVideos(listOf(first), listOf(video("duplicate", true), local, first))
        val pending = OnlineSearchTrackRows(setOf(first.key), emptyMap())
        assertTrue(projectItemsPage(page, ContentType.All, true, pending).visibleItems.isEmpty())
        val rows = OnlineSearchTrackRows(page.onlineSearchTrackIds(), mapOf(local.key to stored(local.key, true)))
        assertTrue(projectItemsPage(page, ContentType.All, true, rows).visibleItems.isEmpty())
        assertEquals(2, projectItemsPage(page, ContentType.All, false, rows).visibleItems.size)
    }

    private fun song(id: String, explicit: Boolean) = Innertube.SongItem(
        info = info(id), authors = null, album = null, durationText = null, thumbnail = null, explicit = explicit,
    )

    private fun video(id: String, explicit: Boolean) = Innertube.VideoItem(
        info = info(id), authors = null, viewsText = null, durationText = null, thumbnail = null, explicit = explicit,
    )

    private fun info(id: String) = Innertube.Info(
        name = id, endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id),
    )

    private fun stored(id: String, explicit: Boolean?) = Song(
        id = id, title = renamedSongTitle(id, id, explicit), durationText = null, thumbnailUrl = null,
    )
}
