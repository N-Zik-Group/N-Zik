package app.n_zik.innertube.requests.playlist

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.browse.PlaylistBrowseParsing
import app.n_zik.innertube.clients.YouTubeLocale
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.transport.WebRemixBrowseContinuation
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.utils.collectPlaylistSongs
import app.n_zik.innertube.utils.pagination.collectPlaylistSnapshot

class YtMusicPlaylistContinuationTest {
    private val json = Json {
        explicitNulls = false
        ignoreUnknownKeys = true
    }

    @Test
    fun `snapshot counts repeated occurrences across pages and rejects unidentified gaps`() = runTest {
        fun song(id: String) = Innertube.SongItem(
            Innertube.Info(id, NavigationEndpoint.Endpoint.Watch(videoId = id)), null, null, null, null,
        )
        val first = PlaylistPage(mockk(), null, listOf(song("a")), "more", null)
        val next = PlaylistContinuationPage(listOf(song("b"), song("a")), null)
        for (total in listOf(null, 3)) {
            val page = first.copy(declaredSongCount = total).collectPlaylistSnapshot(1) { next }
            assertEquals(3, page.loadedEntries)
            assertEquals(listOf("a", "b", "a"), page.songs.map { it.key })
        }
        val missing = runCatching { first.copy(declaredSongCount = 4).collectPlaylistSnapshot(1) { next } }
        assertInstanceOf(IllegalArgumentException::class.java, missing.exceptionOrNull())
        val unknown = runCatching { first.collectPlaylistSnapshot(1) { next.copy(loadedEntries = 3) } }
        assertInstanceOf(IllegalArgumentException::class.java, unknown.exceptionOrNull())
    }

    private fun albumShelf(contents: String) = json.decodeFromString<BrowseResponse>(
        """{"contents":{"twoColumnBrowseResultsRenderer":{"secondaryContents":{"sectionListRenderer":{
            "contents":[$contents]
        }}}}}""",
    )

    @Test
    fun `empty album shelves never authorize replacement`() = runTest {
        suspend fun complete(shelf: String) = YtMusic.collectAlbumTracks("PLone", albumShelf(shelf)) {
            error("Unexpected continuation")
        }.complete

        assertEquals(false, complete("""{"musicPlaylistShelfRenderer":{"contents":[]}}"""))
        assertEquals(false, complete(""))
        assertEquals(false, complete("""{"musicPlaylistShelfRenderer":{}}"""))
        assertEquals(false, complete("""{"musicPlaylistShelfRenderer":{"contents":[{}]}}"""))
        assertEquals(false, complete("""{"musicPlaylistShelfRenderer":{"playlistId":"another","contents":[]}}"""))
        assertEquals(false, complete("""{"musicPlaylistShelfRenderer":{"contents":[]}},{"musicShelfRenderer":{"contents":[]}}"""))
        assertEquals(false, complete("""{"musicPlaylistShelfRenderer":{"contents":[],
            "continuations":[{"nextContinuationData":{}}]}}"""))
    }

    @Test
    fun `album pagination preserves loaded rows and distinguishes terminal failure and cycle`() = runTest {
        val start = albumShelf("""{"musicPlaylistShelfRenderer":{"contents":[],
            "continuations":[{"nextContinuationData":{"continuation":"1"}}]}}""")
        val song = Innertube.SongItem(
            info = Innertube.Info("Track", NavigationEndpoint.Endpoint.Watch(videoId = "track")),
            authors = null, album = null, durationText = null, thumbnail = null,
        )
        fun page(token: String?) = Result.success(PlaylistContinuationPage(listOf(song), token))
        val progress = mutableListOf<Int>()
        val finished = YtMusic.collectAlbumTracks("PLone", start, { progress += it }) { page(null) }
        assertEquals(true, finished.complete)
        assertEquals(listOf(song), finished.songs)
        assertEquals(listOf(0, 1), progress)

        val failed = YtMusic.collectAlbumTracks("PLone", start) { token ->
            if (token == "1") page("2") else Result.failure(IllegalStateException("offline"))
        }
        assertEquals(false, failed.complete)
        assertEquals(listOf(song), failed.songs)
        var requests = 0
        val repeated = YtMusic.collectAlbumTracks("PLone", start) { token ->
            page(if (++requests == 2) null else token)
        }
        assertEquals(false, repeated.complete)
        val longAlbum = YtMusic.collectAlbumTracks("PLone", start) { current ->
            page((current.toInt() + 1).takeIf { it <= 62 }?.toString())
        }
        assertEquals(true, longAlbum.complete)
        assertEquals(62, longAlbum.songs.size)
    }

    @Test
    fun `metadata only guest variant recovers playable mix tracks without making a complete snapshot`() = runTest {
        val initial = json.decodeFromString<BrowseResponse>(
            """{"responseContext":{},"trackingParams":"meta","microformat":{"microformatDataRenderer":{"noindex":true}}}""",
        )
        val full = json.decodeFromString<BrowseResponse>(
            """
            {"contents":{"twoColumnBrowseResultsRenderer":{
                "tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
                    {"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"New Release Mix"}]},"subtitle":{}}}
                ]}}}}],
                "secondaryContents":{"sectionListRenderer":{
                    "targetId":"VLRDTMAKexample",
                    "contents":[{"musicPlaylistShelfRenderer":{"targetId":"RDTMAKexample","contents":[
                        {"musicResponsiveListItemRenderer":{"flexColumns":[],"playlistItemData":{"videoId":"availableTrack"}}},
                        {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{
                            "token":"next-guest","request":"CONTINUATION_REQUEST_TYPE_BROWSE"
                        }}}}
                    ]}}]
                }}
            }}}
            """.trimIndent(),
        )
        val preferredLocale = YouTubeLocale("US", "en")
        val alternateLocale = YouTubeLocale("FR", "fr")
        val requests = mutableListOf<YouTubeLocale>()
        val page = YtMusic.parsePlaylistForViewing("VLRDTMAKexample", initial, preferredLocale) { locale ->
            requests.add(locale)
            if (locale == alternateLocale) full else initial
        }

        assertEquals(listOf(preferredLocale, alternateLocale), requests)
        assertEquals(alternateLocale, page.guestBrowseLocale)
        assertEquals(listOf("availableTrack"), page.songs.map(Innertube.SongItem::key))
        assertEquals("next-guest", page.songsContinuation)
        assertThrows(IllegalArgumentException::class.java) {
            YtMusic.parsePlaylistFirstPage("VLRDTMAKexample", initial)
        }
        val strictRead = runCatching {
            page.collectPlaylistSongs(maxPages = 1) { error("Guest mix should be rejected before loading more tracks") }
        }
        assertInstanceOf(IllegalArgumentException::class.java, strictRead.exceptionOrNull())
    }

    @Test
    fun `web remix browse sends the continuation query and reads appended tracks`() = runTest {
        val token = "next+A/B=="
        val continuationBrowse = """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{
            "continuationItems":[
                {"musicResponsiveListItemRenderer":{"flexColumns":[],"playlistItemData":{"videoId":"testVideoId"}}},
                {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"next-page"}}}}
            ]
        }}]}"""
        HttpClient(OkHttp) {
            install(ContentNegotiation) { json(json) }
            engine {
                config {
                    addInterceptor(WebRemixBrowseContinuation)
                    addInterceptor { chain ->
                        val request = chain.request()
                        assertEquals("music.youtube.com", request.url.host)
                        assertEquals("/youtubei/v1/browse", request.url.encodedPath)
                        assertEquals(YouTubeClient.WEB_REMIX.clientId, request.header("X-YouTube-Client-Name"))
                        assertEquals(token, request.url.queryParameter("continuation"))
                        Response.Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Type", "application/json")
                            .body(continuationBrowse.toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                }
            }
        }.use { transport ->
            val source = InnerTube(transport)
            try {
                val response = source.browse(YouTubeClient.WEB_REMIX, continuation = token).innertubeBody<BrowseResponse>()
                val page = YtMusic.parsePlaylistContinuation(response)

                assertEquals(listOf("testVideoId"), page.songs.map(Innertube.SongItem::key))
                assertEquals("next-page", page.continuation)
            } finally {
                source.close()
            }
        }
    }

    @Test
    fun `playlist parser rejects an advertised shelf continuation without a token`() {
        val response = json.decodeFromString<BrowseResponse>(
            """{"continuationContents":{"musicPlaylistShelfContinuation":{
                "contents":[],"continuations":[{"nextContinuationData":{"continuation":null}}]
            }}}""",
        )

        assertThrows(IllegalArgumentException::class.java) { YtMusic.parsePlaylistContinuation(response) }
    }

    @Test
    fun `playlist parser rejects conflicting continuation tokens instead of choosing a partial branch`() {
        val response = json.decodeFromString<BrowseResponse>(
            """{"continuationContents":{"sectionListContinuation":{
                "continuations":[{"nextContinuationData":{"continuation":"section"}}],
                "contents":[{"musicPlaylistShelfRenderer":{"contents":[],
                    "continuations":[{"nextContinuationData":{"continuation":"shelf"}}]}}]
            }}}""",
        )

        assertThrows(IllegalArgumentException::class.java) { YtMusic.parsePlaylistContinuation(response) }
    }

    @Test
    fun `playlist parser checks agreement among all tokens within one shelf`() {
        fun response(inlineToken: String) = json.decodeFromString<BrowseResponse>(
            """{"continuationContents":{"musicPlaylistShelfContinuation":{
                "contents":[{"continuationItemRenderer":{"continuationEndpoint":{
                    "continuationCommand":{"token":"$inlineToken"}}}}],
                "continuations":[{"nextContinuationData":{"continuation":"shelf"}}]
            }}}""",
        )

        assertEquals("shelf", YtMusic.parsePlaylistContinuation(response("shelf")).continuation)
        assertThrows(IllegalArgumentException::class.java) { YtMusic.parsePlaylistContinuation(response("conflict")) }
    }

    @Test
    fun `playlist page without songs retains its shelf continuation`() {
        val response = json.decodeFromString<BrowseResponse>(
            """
            {"continuationContents":{"musicPlaylistShelfContinuation":{
                "contents":[],
                "continuations":[{"nextContinuationData":{"continuation":"next-shelf"}}]
            }}}
            """.trimIndent(),
        )

        val page = YtMusic.parsePlaylistContinuation(response)

        assertEquals(emptyList<Innertube.SongItem>(), page.songs)
        assertEquals("next-shelf", page.continuation)
    }

    @Test
    fun `empty continuation section follows a token on its nested playlist shelf`() {
        val response = json.decodeFromString<BrowseResponse>(
            """
            {
                "continuationContents": {
                    "sectionListContinuation": {
                        "contents": [{"musicPlaylistShelfRenderer": {
                            "contents": [],
                            "continuations": [{"nextContinuationData": {"continuation": "next-nested"}}]
                        }}]
                    }
                }
            }
            """.trimIndent(),
        )

        val page = YtMusic.parsePlaylistContinuation(response)

        assertEquals(emptyList<Innertube.SongItem>(), page.songs)
        assertEquals("next-nested", page.continuation)
    }

    @Test
    fun `mismatched provider playlist and append identity fail even at the expected count`() {
        val wrong = json.decodeFromString<BrowseResponse>(
            """{"contents":{"twoColumnBrowseResultsRenderer":{
                "tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
                    {"musicResponsiveHeaderRenderer":{"subtitle":{},"title":{"runs":[{"text":"Playlist"}]}}}
                ]}}}}],
                "secondaryContents":{"sectionListRenderer":{"contents":[
                    {"musicPlaylistShelfRenderer":{"playlistId":"PLother","contents":[]}}
                ]}}
            }}}""",
        )
        YtMusic.parsePlaylistFirstPage("VLPLother", wrong)
        assertThrows(IllegalArgumentException::class.java) { YtMusic.parsePlaylistFirstPage("VLPLexpected", wrong) }
        fun append(id: String) = json.decodeFromString<BrowseResponse>(
            """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"targetId":"$id","continuationItems":[]}}]}""",
        )
        PlaylistBrowseParsing.parsePlaylistContinuation(append("generic-shelf"), "VLPLexpected")
        assertThrows(IllegalArgumentException::class.java) {
            PlaylistBrowseParsing.parsePlaylistContinuation(append("PLother"), "VLPLexpected")
        }
    }

    @Test
    fun `legacy first page follows its continuation item even without tracks`() {
        val response = json.decodeFromString<BrowseResponse>(
            """
            {
                "header": {"musicDetailHeaderRenderer": {
                    "title": {"runs": [{"text": "Playlist"}]},
                    "subtitle": {},
                    "secondSubtitle": {},
                    "thumbnail": {},
                    "menu": {"menuRenderer": {}}
                }},
                "contents": {"singleColumnBrowseResultsRenderer": {
                    "tabs": [{"tabRenderer": {"content": {"sectionListRenderer": {
                        "contents": [{"musicPlaylistShelfRenderer": {
                            "contents": [{"continuationItemRenderer": {
                                "continuationEndpoint": {"continuationCommand": {"token": "next-legacy"}}
                            }}]
                        }}]
                    }}}}]
                }}
            }
            """.trimIndent(),
        )

        val page = YtMusic.parsePlaylistFirstPage("VLPLexample", response)

        assertEquals(emptyList<Innertube.SongItem>(), page.songs)
        assertEquals("next-legacy", page.songsContinuation)
    }

    @Test
    fun `section token marks the first playlist page as incomplete`() {
        val response = json.decodeFromString<BrowseResponse>(
            """
            {
                "header": {"musicDetailHeaderRenderer": {
                    "title": {"runs": [{"text": "Playlist"}]},
                    "subtitle": {},
                    "secondSubtitle": {},
                    "thumbnail": {},
                    "menu": {"menuRenderer": {}}
                }},
                "contents": {"singleColumnBrowseResultsRenderer": {
                    "tabs": [{"tabRenderer": {"content": {"sectionListRenderer": {
                        "continuations": [{"nextContinuationData": {"continuation": "next-section"}}],
                        "contents": [{"musicPlaylistShelfRenderer": {"contents": []}}]
                    }}}}]
                }}
            }
            """.trimIndent(),
        )

        val page = YtMusic.parsePlaylistFirstPage("VLPLexample", response)

        assertEquals("next-section", page.songsContinuation)
        assertNull(page.continuation)
    }

    @Test
    fun `track shelf and outer recommendations can advertise separate tokens`() {
        fun response(shelfRows: String, shelfTarget: String = "RDCLexample") =
            json.decodeFromString<BrowseResponse>(
                """
                {"contents":{"twoColumnBrowseResultsRenderer":{
                    "tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
                        {"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"Playlist"}]},"subtitle":{}}}
                    ]}}}}],
                    "secondaryContents":{"sectionListRenderer":{
                        "targetId":"VLRDCLexample",
                        "continuations":[{"nextContinuationData":{"continuation":"recommended"}}],
                        "contents":[{"musicPlaylistShelfRenderer":{
                            "targetId":"$shelfTarget",
                            "contents":$shelfRows
                        }}]
                    }}
                }}}
                """.trimIndent(),
            )
        val track = """{"musicResponsiveListItemRenderer":{"flexColumns":[],"playlistItemData":{"videoId":"testVideoId"}}}"""
        val nextTracks = """{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"next-tracks"}}}}"""

        val paginated = YtMusic.parsePlaylistFirstPage("VLRDCLexample", response("[$track,$nextTracks]"))
        val terminal = YtMusic.parsePlaylistFirstPage("VLRDCLexample", response("[$track]"))

        assertEquals(listOf("testVideoId"), paginated.songs.map(Innertube.SongItem::key))
        assertEquals("next-tracks", paginated.songsContinuation)
        assertEquals(listOf("testVideoId"), terminal.songs.map(Innertube.SongItem::key))
        assertNull(terminal.songsContinuation)
        assertThrows(IllegalArgumentException::class.java) {
            YtMusic.parsePlaylistFirstPage("VLRDCLexample", response("[$track,$nextTracks]", "unknown-target"))
        }
    }

    @Test
    fun `playlist page with only an append continuation retains its token`() {
        val response = json.decodeFromString<BrowseResponse>(
            """
            {"onResponseReceivedActions":[{},{"appendContinuationItemsAction":{"continuationItems":[
                {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"next-append"}}}}
            ]}}]}
            """.trimIndent(),
        )

        val page = YtMusic.parsePlaylistContinuation(response)

        assertEquals(emptyList<Innertube.SongItem>(), page.songs)
        assertEquals("next-append", page.continuation)
    }

    @Test
    fun `command append continues a playlist and mirrored action batches are read once`() {
        val append = """{"appendContinuationItemsAction":{"continuationItems":[
            {"musicResponsiveListItemRenderer":{"flexColumns":[],"playlistItemData":{"videoId":"testVideoId"}}},
            {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"next"}}}}
        ]}}"""
        val commands = """"onResponseReceivedCommands":[$append]"""
        for (payload in listOf("{$commands}", """{$commands,"onResponseReceivedActions":[$append]}""")) {
            val page = YtMusic.parsePlaylistContinuation(json.decodeFromString<BrowseResponse>(payload))
            assertEquals(listOf("testVideoId"), page.songs.map(Innertube.SongItem::key))
            assertEquals("next", page.continuation)
        }
    }

    @Test
    fun `identical batches in a single envelope are separate occurrences`() {
        val batch = """{"appendContinuationItemsAction":{"continuationItems":[
            {"musicResponsiveListItemRenderer":{"flexColumns":[],"playlistItemData":{"videoId":"same"}}}
        ]}}"""
        val response = json.decodeFromString<BrowseResponse>("""{"onResponseReceivedActions":[$batch,$batch]}""")
        val page = YtMusic.parsePlaylistContinuation(response)
        assertEquals(listOf("same", "same"), page.songs.map { it.key })
        assertEquals(2, page.loadedEntries)
    }

    @Test
    fun `an unrecognized shelf cannot be hidden beside a valid terminal shelf`() {
        val response = json.decodeFromString<BrowseResponse>(
            """{"continuationContents":{"sectionListContinuation":{
                "contents":[{"musicPlaylistShelfRenderer":{"contents":[]}},{}]
            }}}""",
        )
        assertThrows(IllegalArgumentException::class.java) { YtMusic.parsePlaylistContinuation(response) }
    }

    @Test
    fun `missing append rows fail even beside a valid terminal batch`() {
        val response = json.decodeFromString<BrowseResponse>(
            """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[
                {"musicResponsiveListItemRenderer":{"flexColumns":[],"playlistItemData":{"videoId":"track"}}}
            ]}}],"onResponseReceivedCommands":[{"appendContinuationItemsAction":{}}]}""",
        )
        assertThrows(IllegalArgumentException::class.java) { YtMusic.parsePlaylistContinuation(response) }
    }

    @Test
    fun `playlist parser rejects an unknown append row alongside a valid token`() {
        val response = json.decodeFromString<BrowseResponse>(
            """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[
                {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"next"}}}},
                {}
            ]}}]}""",
        )

        assertThrows(IllegalArgumentException::class.java) { YtMusic.parsePlaylistContinuation(response) }
    }

    @Test
    fun `an explicit empty terminal page completes but a missing payload fails`() {
        val terminal = json.decodeFromString<BrowseResponse>(
            """{"continuationContents":{"musicPlaylistShelfContinuation":{"contents":[]}}}""",
        )
        val missing = json.decodeFromString<BrowseResponse>("{}")
        val unknown = json.decodeFromString<BrowseResponse>(
            """{"continuationContents":{"sectionListContinuation":{"contents":[{}]}}}""",
        )

        assertNull(YtMusic.parsePlaylistContinuation(terminal).continuation)
        assertThrows(IllegalArgumentException::class.java) { YtMusic.parsePlaylistContinuation(missing) }
        assertThrows(IllegalArgumentException::class.java) { YtMusic.parsePlaylistContinuation(unknown) }
    }
}
