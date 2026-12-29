package app.n_zik.android.core.coil.request

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ArtworkBitmapRequestTest {
    @Test
    fun `a failed learned playlist URL returns once to its original source`() {
        val original = "https://i.ytimg.com/pl_c/playlist/original"
        val learned = "https://i.ytimg.com/pl_c/playlist/cached"
        val cleared = mutableListOf<String>()
        assertEquals(original, nextArtworkAttempt(learned, original, "offline") { cleared.add(it) })
        assertNull(nextArtworkAttempt(original, original, "404") { cleared.add(it) })
        assertEquals(listOf("playlist"), cleared)
    }

    @Test
    fun `only missing video thumbnails step through smaller resolutions`() {
        val root = "https://i.ytimg.com/vi/id/"
        val urls = listOf("maxresdefault", "sddefault", "hqdefault", "mqdefault").map { "$root$it.jpg" }
        for ((current, next) in urls.zipWithNext()) {
            assertEquals(next, nextArtworkAttempt(current, urls.first(), "HTTP 404") { error(it) })
        }
        assertNull(nextArtworkAttempt(urls.last(), urls.first(), "404") { error(it) })
        assertNull(nextArtworkAttempt(urls.first(), urls.first(), "403") { error(it) })
    }
}
