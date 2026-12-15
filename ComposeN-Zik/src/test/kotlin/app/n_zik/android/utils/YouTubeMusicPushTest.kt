package app.n_zik.android.utils

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import timber.log.Timber

class YouTubeMusicPushTest {
    @Test
    fun `album pushes send only unambiguous playlist ids from YouTube links`() = runTest {
        val link = "https://music.youtube.com/playlist"
        val urls = listOf(
            null, "MPREb123", "$link?browseId=MPREb123", "$link?list=PLabc",
            "$link?list=OLAK5uy_a&list=OLAK5uy_b", "$link?list=OLAK5uy_a%26si%3Dtoken",
            "https://other.invalid/playlist?list=OLAK5uy_a", "$link?list=OLAK5uy_a&si=token",
        )
        val sent = mutableListOf<String>()
        assertFalse(pushLibraryEntries(urls.map(::albumBookmarkPlaylistId), { true }) { sent += it })
        assertEquals(listOf("OLAK5uy_a"), sent)
    }

    @Test
    fun `revoking the push direction during a batch prevents subsequent sends`() = runTest {
        var permitted = true
        val sent = mutableListOf<String>()
        val completed = pushLibraryEntries(listOf("first", "second"), { permitted }) {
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
