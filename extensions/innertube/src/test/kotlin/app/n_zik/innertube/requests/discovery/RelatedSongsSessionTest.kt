package app.n_zik.innertube.requests.discovery

import com.metrolist.innertubex.InnerTubeHttpException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.requests.catalogue.CatalogueRequestFixture
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.lyrics

internal class RelatedSongsSessionTest : CatalogueRequestFixture() {
    private val next = """{"contents":{"singleColumnMusicWatchNextResultsRenderer":{"tabbedRenderer":{
        "watchNextTabbedResultsRenderer":{"tabs":[{"tabRenderer":{"title":"Related",
        "endpoint":{"browseEndpoint":{"browseId":"MPTRold"}}}}]}}}}}"""

    @Test
    fun `failed Browse is not a successful empty result after a valid Next`() = runTest {
        fun serve(tab: String) {
            responseCode = 200
            respond = {
                if (it.url.encodedPath.endsWith("/next")) {
                    responseCode = 503
                    next.replace("MPTRold", tab)
                } else """{"error":{"code":503}}"""
            }
        }
        serve("MPTRold")
        assertEquals(503, (Innertube.relatedSongs("track")?.exceptionOrNull() as InnerTubeHttpException).status.value)
        serve("MPLYtlyrics")
        assertEquals(503, (Innertube.lyrics("track")?.exceptionOrNull() as InnerTubeHttpException).status.value)
        // Each Next resolves once. The SDK can retry only the failed Browse requests.
        val paths = requests.map { it.url.encodedPath.substringAfterLast('/') }
        assertEquals(2, paths.count { it == "next" })
        assertTrue(paths.first() == "next" && paths.last() == "browse")
        assertTrue(paths.zipWithNext().contains("browse" to "next"))
        assertTrue(paths.all { it == "next" || it == "browse" })
    }

    @Test
    fun `delegated channel change discards the old cursor`() = runTest {
        Innertube.useLoginForBrowse = true
        respond = {
            Innertube.replaceYouTubeSession(selected.copy(dataSyncId = "987654321098765432109"))
            next
        }
        assertTrue(runCatching { Innertube.relatedSongs("track")?.getOrThrow() }.isFailure)
        assertEquals(1, requests.size)
    }

    @Test
    fun `disabling Browse cancels the cursor and retry stays anonymous`() = runTest {
        Innertube.useLoginForBrowse = true
        respond = {
            Innertube.useLoginForBrowse = false
            next
        }
        assertTrue(runCatching { Innertube.relatedSongs("track")?.getOrThrow() }.isFailure)
        assertEquals(1, requests.size)
        requests.clear()
        respond = { if (requests.size == 1) next else "{}" }
        requireNotNull(Innertube.relatedSongs("track")).getOrThrow()
        assertEquals(2, requests.size)
        assertTrue(requests.all { it.header("Authorization") == null && it.header("X-Goog-PageId") == null })
    }
}
