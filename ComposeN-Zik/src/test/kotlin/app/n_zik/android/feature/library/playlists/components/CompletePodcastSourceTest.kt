package app.n_zik.android.feature.library.playlists.components

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

import app.n_zik.innertube.models.podcasts.BrowsePodcastsResponse

// Synchronous JUnit methods bridge the suspend network coordinator without a real transport.
class CompletePodcastSourceTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val id = "MPSPopaque"

    private fun episode(id: String, playedText: String? = null): String {
        val played = playedText?.let { """, "playedText":{"runs":[{"text":" • "},{"text":"$it"}]}""" }.orEmpty()
        return """{"musicMultiRowListItemRenderer":{"title":{"runs":[{"text":"$id"}]},"onTap":{"watchEndpoint":{"videoId":"$id"}},"playbackProgress":{"musicPlaybackProgressRenderer":{"durationText":{"runs":[{"text":" • "},{"text":"12 min"}]}$played}}}}"""
    }
    private fun continuations(token: String?) = token?.let {
        """, "continuations":[{"nextContinuationData":{"continuation":"$it"}}]"""
    }.orEmpty()
    private fun initial(
        token: String? = "next",
        playedText: String? = null,
        creator: String = """{"text":"Host"}""",
        extraShelves: String = "",
    ) = json.decodeFromString<BrowsePodcastsResponse>(
        """{"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"Podcast"}]},"straplineTextOne":{"runs":[${creator}]},"description":{"musicDescriptionShelfRenderer":{"description":{"runs":[{"text":"A podcast"}]}}}}}]}}}}],"secondaryContents":{"sectionListRenderer":{"contents":[{"musicShelfRenderer":{"contents":[${episode("first", playedText)}]${continuations(token)}}}$extraShelves]}}}}}"""
    )
    private fun next(token: String? = null, playedText: String? = null) = json.decodeFromString<BrowsePodcastsResponse>(
        """{"continuationContents":{"musicShelfContinuation":{"contents":[${episode("second", playedText)}]${continuations(token)}}}}"""
    )

    @Test fun `localized played labels deserialize through initial and continuation responses`() = runBlocking {
        for (label in listOf("Lue", "Played", "Reproduzido", "再生済み", null)) {
            val first = initial(playedText = label)
            val continuation = next(playedText = label)
            val firstProgress = first.contents?.twoColumnBrowseResultsRenderer?.secondaryContents
                ?.sectionListRenderer?.contents?.single()?.musicShelfRenderer?.contents?.single()
                ?.musicMultiRowListItemRenderer?.playbackProgress?.musicPlaybackProgressRenderer
            val nextProgress = continuation.continuationContents?.musicShelfContinuation?.contents?.single()
                ?.musicMultiRowListItemRenderer?.playbackProgress?.musicPlaybackProgressRenderer
            if (label == null) {
                assertNull(firstProgress?.playedText)
                assertNull(nextProgress?.playedText)
            } else {
                assertEquals(listOf(" • ", label), firstProgress?.playedText?.runs?.map { it.text })
                assertEquals(listOf(" • ", label), nextProgress?.playedText?.runs?.map { it.text })
            }
            val page = loadCompletePodcastPage(id) { _, token -> if (token == null) first else continuation }
            assertEquals("Podcast", page.title)
            assertEquals("Host", page.author)
            assertEquals("A podcast", page.description)
            assertEquals(listOf("first", "second"), page.listEpisode.map { it.videoId })
            assertEquals(listOf("12:00", "12:00"), page.listEpisode.map { it.durationString })
        }
    }

    @Test fun `complete pages preserve opaque browse identity and only continuation token follows`() = runBlocking {
        val requests = mutableListOf<Pair<String?, String?>>()
        val episodes = loadCompletePodcastEpisodes(id) { browse, continuation ->
            requests += browse to continuation
            if (continuation == null) initial() else next()
        }
        assertEquals(listOf(id to null, null to "next"), requests)
        assertEquals(listOf("first", "second"), episodes.map { it.videoId })
    }

    @Test fun `creator identity survives with or without a browse endpoint`() = runBlocking {
        val exact = """{"text":"Host","navigationEndpoint":{"browseEndpoint":{"browseId":"UCHost"}}}"""
        val named = """{"text":"Host"}"""
        for ((creator, author, channel) in listOf(
            Triple(exact, "Host", "UCHost"), Triple(named, "Host", null), Triple("", null, null),
        )) {
            val page = loadCompletePodcastPage(id) { _, token ->
                if (token == null) initial(creator = creator) else next()
            }
            assertEquals(author, page.owner?.name)
            assertEquals(channel, page.owner?.endpoint?.browseId)
            assertEquals(listOf("first", "second"), page.listEpisode.map { it.videoId })
        }
    }

    @Test fun `episode counts update after each shelf without publishing a partial page`() = runBlocking {
        val counts = mutableListOf<Int>()
        val page = loadCompletePodcastPage(id, onEpisodeCount = { counts.add(it) }) { _, continuation ->
            if (continuation == null) {
                initial()
            } else {
                assertEquals(listOf(1), counts)
                next()
            }
        }
        assertEquals(listOf(1, 2), counts)
        assertEquals(listOf("first", "second"), page.listEpisode.map { it.videoId })
    }

    // JUnit checks both partial snapshots from the suspend loader.
    @Test fun `broken first cursor or unknown second shelf preserves the validated initial episodes`() = runBlocking {
        for (page in listOf(initial(" "), initial(null, extraShelves = ",{}"))) {
            val failure = runCatching {
                loadCompletePodcastPage(id) { _, token ->
                    assertNull(token)
                    page
                }
            }.exceptionOrNull() as PodcastContinuationFailure
            assertEquals(listOf("first"), failure.availableEpisodes.map { it.videoId })
            assertEquals("Podcast", failure.partialPage?.title)
            assertEquals(failure.availableEpisodes, failure.partialPage?.listEpisode)
            assertNull(failure.checkpoint)
        }
    }

    @Test fun `missing continuation shelf only exposes the validated prefix on failure`() = runBlocking {
        val outcome = runCatching {
            loadCompletePodcastEpisodes(id) { _, continuation ->
                when (continuation) {
                    null -> initial()
                    "next" -> next("last")
                    else -> BrowsePodcastsResponse()
                }
            }
        }
        assertNull(outcome.getOrNull())
        val failure = outcome.exceptionOrNull() as PodcastContinuationFailure
        assertEquals(listOf("first", "second"), failure.availableEpisodes.map { it.videoId })
    }

    @Test fun `retry fetches only the interrupted cursor and retains prior episode metadata`() = runBlocking {
        val attempts = mutableListOf<Pair<String?, String?>>()
        val firstPass = runCatching {
            loadCompletePodcastPage(id) { browseId, cursor ->
                attempts += browseId to cursor
                when (cursor) {
                    null -> initial()
                    "next" -> next("last")
                    else -> error("Interrupted")
                }
            }
        }
        val failure = firstPass.exceptionOrNull() as PodcastContinuationFailure
        assertEquals("Podcast", failure.partialPage?.title)
        assertEquals(listOf("first", "second"), failure.availableEpisodes.map { it.videoId })
        val resumed = loadCompletePodcastPage(id, checkpoint = requireNotNull(failure.checkpoint)) { browseId, cursor ->
            attempts += browseId to cursor
            json.decodeFromString<BrowsePodcastsResponse>(
                """{"continuationContents":{"musicShelfContinuation":{"contents":[${episode("third")}]}}}""",
            )
        }
        assertEquals(listOf(id to null, null to "next", null to "last", null to "last"), attempts)
        assertEquals(listOf("first", "second", "third"), resumed.listEpisode.map { it.videoId })
    }

    @Test fun `revoked browse scope prevents a further continuation and any partial result`() = runBlocking {
        val requests = mutableListOf<String?>()
        var allowed = true
        val result = runCatching {
            loadCompletePodcastPage(id, requestAllowed = { allowed }) { _, cursor ->
                requests.add(cursor)
                if (cursor == null) initial() else {
                    allowed = false
                    next("must-not-be-sent")
                }
            }
        }
        assertTrue(result.exceptionOrNull() is CancellationException)
        assertEquals(listOf(null, "next"), requests)
    }

    @Test fun `repeated continuation aborts within bounded requests`() = runBlocking {
        var requests = 0
        val outcome = runCatching {
            loadCompletePodcastEpisodes(id) { _, continuation ->
                requests++
                if (continuation == null) initial() else next("next")
            }
        }
        assertTrue(outcome.isFailure)
        assertEquals(2, requests)
    }

    @Test fun `inline and section continuations reach a terminal episode page`() = runBlocking {
        val inline = """{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"last"}}}}"""
        val append = json.decodeFromString<BrowsePodcastsResponse>(
            """{"onResponseReceivedCommands":[{"appendContinuationItemsAction":{"continuationItems":[${episode("second")},$inline]}}]}"""
        )
        val terminal = json.decodeFromString<BrowsePodcastsResponse>(
            """{"continuationContents":{"sectionListContinuation":{"contents":[{"musicShelfRenderer":{"contents":[${episode("third")}]}}]}}}"""
        )
        val episodes = loadCompletePodcastEpisodes(id) { _, token ->
            when (token) {
                null -> initial()
                "next" -> append
                "last" -> terminal
                else -> error("Unexpected token $token")
            }
        }
        assertEquals(listOf("first", "second", "third"), episodes.map { it.videoId })
    }

    // The JUnit fixture drives the suspended checkpoint and retry in one synchronous test.
    @Test fun `retry retains sibling shelves and the section cursor in episode order`() = runBlocking {
        val section = json.decodeFromString<BrowsePodcastsResponse>(
            """{"continuationContents":{"sectionListContinuation":{"contents":[
                {"musicShelfRenderer":{"contents":[${episode("second")}],
                    "continuations":[{},{"nextContinuationData":{"continuation":"a"}}]}},
                {"musicShelfRenderer":{"contents":[${episode("fourth")}]${continuations("b")}}}]
                ,"continuations":[{"nextContinuationData":{"continuation":"a"}},
                    {"nextContinuationData":{"continuation":"section"}}]}}}""",
        )
        val failure = runCatching {
            loadCompletePodcastPage(id) { _, token ->
                when (token) {
                    null -> initial()
                    "next" -> section
                    else -> error("Interrupted")
                }
            }
        }.exceptionOrNull() as PodcastContinuationFailure
        assertEquals(listOf("first", "second"), failure.availableEpisodes.map { it.videoId })
        val resumed = loadCompletePodcastPage(id, checkpoint = requireNotNull(failure.checkpoint)) { _, token ->
            json.decodeFromString<BrowsePodcastsResponse>(
                """{"continuationContents":{"musicShelfContinuation":{"contents":[${episode(requireNotNull(token))}]}}}""",
            )
        }
        assertEquals(listOf("first", "second", "a", "fourth", "b", "section"), resumed.listEpisode.map { it.videoId })
    }

    @Test fun `podcast follows distinct tokens past the old page limit`() = runBlocking {
        var requests = 0
        val episodes = loadCompletePodcastEpisodes(id) { _, token ->
            if (token == null) initial("0") else {
                requests++
                val page = token.toInt()
                next((page + 1).toString().takeIf { page < 1_000 })
            }
        }
        assertEquals(1_001, requests)
        assertEquals(1_002, episodes.size)
    }

    @Test fun `transport failure cancellation and malformed first page never return partial episodes`() = runBlocking {
        assertTrue(runCatching {
            loadCompletePodcastEpisodes(id) { _, continuation ->
                if (continuation == null) initial() else error("network failed")
            }
        }.isFailure)
        val cancelled = runCatching {
            loadCompletePodcastEpisodes(id) { _, _ -> throw CancellationException("cancelled") }
        }
        assertTrue(cancelled.exceptionOrNull() is CancellationException)
        assertTrue(runCatching {
            loadCompletePodcastEpisodes(id) { _, _ -> BrowsePodcastsResponse() }
        }.isFailure)
    }
}
