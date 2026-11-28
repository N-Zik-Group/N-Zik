package app.n_zik.innertube

import app.n_zik.innertube.models.BrowseResponse
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class YtMusicPlaylistContinuationTest {
    private val json = Json { explicitNulls = false }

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
