package app.n_zik.android.feature.library.playlists.actions

import app.n_zik.android.data.sync.albumBookmarkPlaylistId
import app.n_zik.android.data.sync.canPushYouTubePlaylistSongs
import app.n_zik.android.data.sync.isYouTubeSyncLike
import app.n_zik.android.data.sync.matchesQueuedBookmark
import app.n_zik.android.data.sync.matchesQueuedFollow
import app.n_zik.android.data.sync.publishSavedEpisodes
import app.n_zik.android.data.sync.pushLibraryEntries
import app.n_zik.android.data.sync.withSyncRetry

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import timber.log.Timber

import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.core.media.completed

class YouTubeMusicPushTest {
    @Test
    fun `episodes recheck membership and permission after the throttle`() = runTest {
        val sent = mutableListOf<String>()
        val saved = mutableSetOf("removed", "current")
        val ids = saved.toList()
        assertTrue(publishSavedEpisodes(
            ids, 4L, { true }, { saved.remove("removed") }, { 4L },
            { id, playlist -> playlist == 4L && id in saved },
        ) { sent += it })
        assertEquals(listOf("current"), sent)
        var allowed = true
        assertFalse(publishSavedEpisodes(ids, 4L, { true }, {}, { 5L }, { _, _ -> true }) { error("redirect") })
        assertFalse(publishSavedEpisodes(
            ids, 4L, { allowed }, {}, { 4L }, { _, _ -> allowed = false; true },
        ) { error("consent revoked") })
        allowed = true
        assertFalse(publishSavedEpisodes(
            ids, 4L, { allowed }, { allowed = false }, { error("owner changed") }, { _, _ -> true },
        ) { error("owner changed") })
    }

    @Test
    fun `queued favorites skip removed and redirected targets and guard the final send`() = runTest {
        val link = "https://music.youtube.com/playlist?list=OLAK5uy_"
        val album = Album("album", shareUrl = link + "a", bookmarkedAt = 1L)
        val artist = Artist("artist", bookmarkedAt = 1L, isYoutubeArtist = true)
        val sent = mutableListOf<String>()
        val albums = mutableMapOf("first" to album.copy(id = "first"), "album" to album, "removed" to album.copy(id = "removed"))
        assertTrue(pushLibraryEntries(
            albums.values.toList(), { true }, { albumBookmarkPlaylistId(it.shareUrl) },
            { item, target -> albums[item.id]?.matchesQueuedBookmark(target) == true },
        ) {
            sent += it
            albums["album"] = album.copy(shareUrl = link + "b")
            albums["removed"] = album.copy(bookmarkedAt = null)
        })
        assertEquals(listOf("OLAK5uy_a"), sent)
        var allowed = true
        assertFalse(pushLibraryEntries(
            listOf(artist.copy(bookmarkedAt = null), artist.copy(isYoutubeArtist = false), artist),
            { allowed }, Artist::id,
            { item, target -> item.matchesQueuedFollow(target).also { if (item == artist) allowed = false } },
        ) { sent += it })
        assertEquals(listOf("OLAK5uy_a"), sent)
    }

    @Test
    fun `album pushes send only unambiguous playlist ids from YouTube links`() = runTest {
        val link = "https://music.youtube.com/playlist"
        val urls = listOf(
            null, "MPREb123", "$link?browseId=MPREb123", "$link?list=PLabc",
            "$link?list=OLAK5uy_a&list=OLAK5uy_b", "$link?list=OLAK5uy_a%26si%3Dtoken",
            "https://other.invalid/playlist?list=OLAK5uy_a", "$link?list=OLAK5uy_a&si=token",
        )
        val sent = mutableListOf<String>()
        assertFalse(pushLibraryEntries(urls, { true }, ::albumBookmarkPlaylistId, { _, _ -> true }) { sent += it })
        assertEquals(listOf("OLAK5uy_a"), sent)
    }

    @Test
    fun `revoking the push direction during a batch prevents subsequent sends`() = runTest {
        var permitted = true
        val sent = mutableListOf<String>()
        val completed = pushLibraryEntries(listOf("first", "second"), { permitted }, { it }, { _, _ -> true }) {
            sent += it
            permitted = false
        }
        assertFalse(completed)
        assertEquals(listOf("first"), sent)
    }

    @Test
    fun `import retry diagnostics omit the failed private name`() = runTest {
        val messages = mutableListOf<String>()
        val tree = object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                if (tag == "SyncYTMusicUtils") messages += message
            }
        }
        Timber.plant(tree)
        try {
            var attempts = 0
            withSyncRetry(maxRetries = 2, initialDelay = 0L) {
                if (attempts++ == 0) error("private album name")
                Unit
            }
            assertEquals(2, attempts)
            assertTrue(messages.any { "Retry" in it })
            assertFalse(messages.any { "private album name" in it })
        } finally {
            Timber.uproot(tree)
        }
    }

    @Test
    fun pushLikesRequireAPositiveLikeOnAYoutubeVideo() {
        assertTrue(isYouTubeSyncLike("aBcDeFg_-12", 1L))
        assertFalse(isYouTubeSyncLike("aBcDeFg_-12", null))
        assertFalse(isYouTubeSyncLike("aBcDeFg_-12", -1L))
        assertFalse(isYouTubeSyncLike("aBcDeFg_-12", 0L))
        assertFalse(isYouTubeSyncLike("local:12345", 1L))
        assertFalse(isYouTubeSyncLike("a/cDeFg_-12", 1L))
    }

    @Test
    fun mixedPlaylistRemainsLocalInsteadOfLinkingAFilteredCopy() {
        assertTrue(canPushYouTubePlaylistSongs(emptyList()))
        assertTrue(canPushYouTubePlaylistSongs(listOf("aBcDeFg_-12")))
        assertFalse(canPushYouTubePlaylistSongs(listOf("aBcDeFg_-12", "local:12345")))
    }
}
