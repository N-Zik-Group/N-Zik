package app.n_zik.android.feature.home.screen

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.feature.library.options.FilterBy

class HomeGroupFilterTest {
    @Test
    fun `a device view includes only scanned groups even when disliked or filtered by source`() {
        for (source in FilterBy.entries) {
            val filter = HomeGroupFilter(source, setOf("present"), deviceOnly = true, showDisliked = false)
            assertTrue(filter.accepts("present", device = true, disliked = true, youtube = false))
            assertFalse(filter.accepts("missing", device = true, disliked = false, youtube = true))
            assertFalse(filter.accepts("present", device = false, disliked = false, youtube = true))
        }
    }

    @Test
    fun `device eligibility does not override the dislike filter on ordinary tabs`() {
        val filter = HomeGroupFilter(FilterBy.YoutubeLibrary, setOf("present"), deviceOnly = false, showDisliked = false)
        assertTrue(filter.accepts("present", device = true, disliked = false, youtube = false))
        assertFalse(filter.accepts("present", device = true, disliked = true, youtube = true))
        assertFalse(filter.accepts("other", device = false, disliked = false, youtube = false))
        assertTrue(filter.accepts("other", device = false, disliked = false, youtube = true))
    }

    @Test
    fun `local and combined filters preserve the disliked collection and ignore missing scans`() {
        val local = HomeGroupFilter(FilterBy.Local, emptySet(), deviceOnly = false, showDisliked = true)
        val all = HomeGroupFilter(FilterBy.All, emptySet(), deviceOnly = false, showDisliked = true)
        assertFalse(local.accepts("missing", device = true, disliked = false, youtube = false))
        assertTrue(local.accepts("local", device = false, disliked = true, youtube = false))
        assertFalse(local.accepts("remote", device = false, disliked = true, youtube = true))
        assertTrue(all.accepts("remote", device = false, disliked = true, youtube = true))
        assertTrue(all.accepts("local", device = false, disliked = false, youtube = false))
    }
}
