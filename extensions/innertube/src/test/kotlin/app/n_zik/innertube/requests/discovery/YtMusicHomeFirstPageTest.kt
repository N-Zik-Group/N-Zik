package app.n_zik.innertube.requests.discovery

import app.n_zik.innertube.browse.HomeBrowseScope

import com.metrolist.innertubex.InnerTube
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.common.Continuation
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic

class YtMusicHomeFirstPageTest {
    private val scope = HomeBrowseScope(mockk(), InnerTube.SessionSnapshot(), setLogin = true)
    private val json = Json { explicitNulls = false }

    @BeforeEach
    fun mockRequests() {
        mockkObject(Innertube.browseExecution)
    }

    @AfterEach
    fun restoreRequests() {
        unmockkObject(Innertube.browseExecution)
    }

    @Test
    fun `matching Home first page is reused while continuations and later attempts load independently`() = runTest {
        coEvery { Innertube.browseExecution.homeBrowseScope(true) } returns scope
        coEvery { Innertube.browseExecution.browseHome(scope, null) } returns firstPage
        coEvery { Innertube.browseExecution.browseHome(scope, "next-page") } returns continuation

        val firstPage = YtMusic.getHomeFirstPage(setLogin = true).getOrThrow()
        assertEquals(listOf("recommended-song"), firstPage.quickPicks.map { it.key })
        coVerify(exactly = 0) { Innertube.browseExecution.browseHome(scope, "next-page") }

        val home = YtMusic.getHomePage(setLogin = true, firstPage = firstPage).getOrThrow()
        assertEquals(listOf("Quick picks", "More music"), home.sections.map { it.title })
        assertTrue(home.isComplete)
        coVerify(exactly = 1) { Innertube.browseExecution.browseHome(scope, null) }
        coVerify(exactly = 1) { Innertube.browseExecution.browseHome(scope, "next-page") }

        YtMusic.getHomePage(setLogin = true).getOrThrow()
        coVerify(exactly = 2) { Innertube.browseExecution.browseHome(scope, null) }
        coVerify(exactly = 2) { Innertube.browseExecution.browseHome(scope, "next-page") }
    }

    @Test
    fun `Home publishes an immutable first page before fetching its continuation`() = runTest {
        coEvery { Innertube.browseExecution.homeBrowseScope(true) } returns scope
        coEvery { Innertube.browseExecution.browseHome(scope, null) } returns firstPage
        val order = mutableListOf<String>()
        coEvery { Innertube.browseExecution.browseHome(scope, "next-page") } coAnswers {
            order += "continuation"
            continuation
        }
        val snapshots = mutableListOf<HomePage>()
        val home = YtMusic.getHomePage(setLogin = true) { page ->
            order += "first"
            snapshots.add(page)
        }.getOrThrow()
        assertEquals(listOf("first", "continuation"), order)
        assertFalse(snapshots.single().isComplete)
        assertEquals(listOf("Quick picks"), snapshots.single().sections.map { it.title })
        assertTrue(home.isComplete)
        assertEquals(2, home.sections.size)
    }

    @Test
    fun `Home follows each distinct section cursor after a malformed entry`() = runTest {
        val branches = json.decodeFromString<BrowseResponse>(
            """{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{
                "sectionListRenderer":{"contents":[],"continuations":[{},
                    {"nextContinuationData":{"continuation":"a"}},
                    {"nextContinuationData":{"continuation":"b"}}]}
            }}}]}}}""",
        )
        coEvery { Innertube.browseExecution.homeBrowseScope(true) } returns scope
        coEvery { Innertube.browseExecution.browseHome(scope, null) } returns branches
        coEvery { Innertube.browseExecution.browseHome(scope, "a") } returns continuation
        coEvery { Innertube.browseExecution.browseHome(scope, "b") } returns continuation
        val home = YtMusic.getHomePage(setLogin = true).getOrThrow()
        assertTrue(home.isComplete)
        assertEquals(2, home.sections.size)
        coVerify(exactly = 1) { Innertube.browseExecution.browseHome(scope, "a") }
        coVerify(exactly = 1) { Innertube.browseExecution.browseHome(scope, "b") }
    }

    @Test
    fun `Home keeps loaded sections and stops when the continuation repeats`() = runTest {
        val contents = requireNotNull(continuation.continuationContents)
        val sectionList = requireNotNull(contents.sectionListContinuation)
        val repeatedPage = continuation.copy(
            continuationContents = contents.copy(
                sectionListContinuation = sectionList.copy(
                    continuations = listOf(Continuation(Continuation.Data("next-page"))),
                ),
            ),
        )
        coEvery { Innertube.browseExecution.homeBrowseScope(true) } returns scope
        coEvery { Innertube.browseExecution.browseHome(scope, null) } returns firstPage
        coEvery { Innertube.browseExecution.browseHome(scope, "next-page") } returns repeatedPage andThenThrows
            IllegalStateException("Home requested the repeated continuation again")

        val home = YtMusic.getHomePage(setLogin = true).getOrThrow()

        assertEquals(listOf("Quick picks", "More music"), home.sections.map { it.title })
        assertFalse(home.isComplete)
        coVerify(exactly = 1) { Innertube.browseExecution.browseHome(scope, "next-page") }
    }

    @Test
    fun `Home keeps its first page and signals an unrecognized continuation`() = runTest {
        coEvery { Innertube.browseExecution.homeBrowseScope(true) } returns scope
        coEvery { Innertube.browseExecution.browseHome(scope, null) } returns firstPage
        coEvery { Innertube.browseExecution.browseHome(scope, "next-page") } returns continuation.copy(
            continuationContents = null,
        )

        val home = YtMusic.getHomePage(setLogin = true).getOrThrow()

        assertEquals(listOf("Quick picks"), home.sections.map { it.title })
        assertFalse(home.isComplete)
    }

    @Test
    fun `account or request auth changes require a new Home first page`() = runTest {
        val switched = scope.copy(session = scope.session.copy(authUser = "1"))
        val guest = switched.copy(setLogin = false)
        coEvery { Innertube.browseExecution.homeBrowseScope(true) } returnsMany listOf(scope, switched)
        coEvery { Innertube.browseExecution.homeBrowseScope(false) } returns guest
        coEvery { Innertube.browseExecution.browseHome(scope, null) } returns firstPage
        coEvery { Innertube.browseExecution.browseHome(switched, null) } returns firstPage
        coEvery { Innertube.browseExecution.browseHome(guest, null) } returns firstPage
        coEvery { Innertube.browseExecution.browseHome(switched, "next-page") } returns continuation
        coEvery { Innertube.browseExecution.browseHome(guest, "next-page") } returns continuation

        val firstPage = YtMusic.getHomeFirstPage(setLogin = true).getOrThrow()
        YtMusic.getHomePage(setLogin = true, firstPage = firstPage).getOrThrow()
        YtMusic.getHomePage(setLogin = false, firstPage = firstPage).getOrThrow()

        coVerify(exactly = 1) { Innertube.browseExecution.browseHome(switched, null) }
        coVerify(exactly = 1) { Innertube.browseExecution.browseHome(guest, null) }
        coVerify(exactly = 0) { Innertube.browseExecution.browseHome(scope, "next-page") }
    }

    @Test
    fun `quick picks can appear on a later Home page without restarting the account scope`() = runTest {
        val initial = json.decodeFromString<BrowseResponse>(
            """{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{
                "sectionListRenderer":{"contents":[],"continuations":[{"nextContinuationData":{"continuation":"a"}}]}
            }}}]}}}""",
        )
        assertLaterQuickPicks(initial)
    }

    @Test
    fun `quick picks prefer the playlist ID and recover missing or blank IDs from watch`() = runTest {
        val initial = quickPicksPage(
            responsiveSong("playlist", "different"),
            responsiveSong(null, "watch"),
            responsiveSong(" ", "fallback"),
            responsiveSong("", null),
        )
        coEvery { Innertube.browseExecution.homeBrowseScope(true) } returns scope
        coEvery { Innertube.browseExecution.browseHome(scope, null) } returns initial

        assertEquals(listOf("playlist", "watch", "fallback"), YtMusic.getQuickPicks(true).getOrThrow().map { it.key })
        coVerify(exactly = 0) { Innertube.browseExecution.browseHome(scope, "a") }
    }

    @Test
    fun `quick picks continue past missing and blank IDs in both row formats`() = runTest {
        val initial = quickPicksPage(
            responsiveSong(null, null),
            responsiveSong("", " "),
            """{"musicTwoRowItemRenderer":{"aspectRatio":"MUSIC_TWO_ROW_ITEM_THUMBNAIL_ASPECT_RATIO_SQUARE",
                "navigationEndpoint":{"watchEndpoint":{"videoId":""}}}}""",
        )
        assertLaterQuickPicks(initial)
    }

    private suspend fun assertLaterQuickPicks(initial: BrowseResponse) {
        val rows = firstPage.contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents
        val body = requireNotNull(continuation.continuationContents)
        val later = continuation.copy(continuationContents = body.copy(
            sectionListContinuation = body.sectionListContinuation?.copy(contents = rows),
        ))
        coEvery { Innertube.browseExecution.homeBrowseScope(true) } returns scope
        coEvery { Innertube.browseExecution.browseHome(scope, null) } returns initial
        coEvery { Innertube.browseExecution.browseHome(scope, "a") } returns later
        assertEquals(listOf("recommended-song"), YtMusic.getQuickPicks(true).getOrThrow().map { it.key })
    }

    private fun responsiveSong(playlist: String?, watch: String?): String {
        val data = playlist?.let { """{"videoId":"$it"}""" } ?: "null"
        val endpoint = watch?.let { """{"watchEndpoint":{"videoId":"$it"}}""" } ?: "null"
        return """{"musicResponsiveListItemRenderer":{
            "flexColumns":[], "playlistItemData":$data, "navigationEndpoint":$endpoint,
            "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[
                {"url":"https://example.invalid/art","height":96,"width":96}
            ]}}}
        }}"""
    }

    private fun quickPicksPage(vararg items: String): BrowseResponse = json.decodeFromString(
        """{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{
            "sectionListRenderer":{"contents":[{"musicCarouselShelfRenderer":{
                "header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"Quick picks"}]}}},
                "contents":[${items.joinToString()}]
            }}],"continuations":[{"nextContinuationData":{"continuation":"a"}}]}
        }}}]}}}""",
    )

    private val firstPage: BrowseResponse = json.decodeFromString(
        """
        {
          "contents": {"singleColumnBrowseResultsRenderer": {"tabs": [{"tabRenderer": {"content": {
            "sectionListRenderer": {
              "contents": [{"musicCarouselShelfRenderer": {
                "header": {"musicCarouselShelfBasicHeaderRenderer": {"title": {"runs": [{"text": "Quick picks"}]}}},
                "contents": [{"musicTwoRowItemRenderer": {
                  "title": {"runs": [{"text": "Recommended song"}]},
                  "aspectRatio": "MUSIC_TWO_ROW_ITEM_THUMBNAIL_ASPECT_RATIO_SQUARE",
                  "navigationEndpoint": {"watchEndpoint": {"videoId": "recommended-song"}}
                }}]
              }}],
              "continuations": [{"nextContinuationData": {"continuation": "next-page"}}]
            }
          }}}]}}
        }
        """.trimIndent(),
    )

    private val continuation: BrowseResponse = json.decodeFromString(
        """
        {
          "continuationContents": {"sectionListContinuation": {
            "contents": [{"musicCarouselShelfRenderer": {
              "header": {"musicCarouselShelfBasicHeaderRenderer": {"title": {"runs": [{"text": "More music"}]}}},
              "contents": []
            }}]
          }}
        }
        """.trimIndent(),
    )
}
