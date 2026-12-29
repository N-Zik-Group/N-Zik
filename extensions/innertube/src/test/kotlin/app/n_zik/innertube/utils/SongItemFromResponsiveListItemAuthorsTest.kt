package app.n_zik.innertube.utils

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.models.common.Runs
import app.n_zik.innertube.models.renderers.SectionListRenderer
import app.n_zik.innertube.requests.artist.ArtistItemsPage
import app.n_zik.innertube.requests.artist.ArtistPage
import app.n_zik.innertube.utils.conversions.albumDescription
import app.n_zik.innertube.utils.conversions.convert
import app.n_zik.innertube.utils.MusicShelfFixture.browseEndpoint
import app.n_zik.innertube.utils.MusicShelfFixture.run
import app.n_zik.innertube.utils.MusicShelfFixture.songRenderer
import app.n_zik.innertube.utils.MusicShelfFixture.watchRun
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * `Innertube.SongItem.Companion.from` (the related-songs parser) builds the
 * `SongItem`s behind the Quick Picks "related songs". YTM bylines can carry
 * plain-text runs that are not artists (play counts such as "162K plays",
 * timestamps such as "51:03"): only the runs linked to a browse endpoint are
 * artists, and they alone must end up in `authors`.
 */
class SongItemFromResponsiveListItemAuthorsTest {

    @Test
    fun `album fallback keeps duplicate credits and excludes mixed credit groups and release year`() {
        val byline = listOf(
            run("Album"), run("•"), run("Alice"), run("•"), run("Bob"), run("3 songs"),
            run("•"), run("Alice"), run("•"), run("2024"), run("•"), run("51:03"),
        )
        val renderer = songRenderer(byline, null).copy(navigationEndpoint = browseEndpoint("album"))
        val album = requireNotNull(Innertube.AlbumItem.convert(MusicShelfRenderer.Content(renderer, null, null)))
        assertEquals(listOf("Alice", "Bob", "Alice"), album.authors?.map { it.name })
        assertEquals("2024", album.year)
        assertEquals("51:03", album.description)
    }

    @Test
    fun `album description checks each unrelated group once regardless of fallback author count`() {
        val authors = List(250) { "Author " + "A".repeat(it + 1) }.toSet()
        var lookups = 0
        val names = object : Set<String?> by authors {
            override fun contains(element: String?): Boolean {
                lookups++
                return element in authors
            }
        }
        val groups = List(400) { listOf(run("$it tracks")) }
        var comparisons = 0
        val expected = groups.filterNot { group ->
            authors.any { name ->
                group.any { run ->
                    comparisons++
                    run.text == name
                }
            }
        }.joinToString(" • ") { it.single().text.orEmpty() }

        assertEquals(expected, groups.albumDescription(names))
        assertEquals(100_000, comparisons)
        assertEquals(groups.size, lookups)
    }

    private fun parse(byline: List<Runs.Run>, durationText: String? = "51:03"): Innertube.SongItem =
        Innertube.SongItem.from(songRenderer(byline, durationText))
            ?: error("the renderer must parse as a SongItem")

    @Test
    fun `polluted byline keeps only the artist run with a browse endpoint`() {
        // "Laur, 162K plays" as served by the related-songs page: the byline mixes an
        // artist run with a plain-text play count.
        val song = parse(
            listOf(
                run("Laur", browseId = "artist-1"),
                run("•"),
                run("162K plays"),
            )
        )

        assertEquals(listOf("Laur"), song.authors?.map { it.name })
        assertEquals("artist-1", song.authors?.firstOrNull()?.endpoint?.browseId)
    }

    @Test
    fun `multi-artist byline keeps every artist run`() {
        val song = parse(
            listOf(
                run("Artist A", browseId = "artist-a"),
                run("•"),
                run("Artist B", browseId = "artist-b"),
            )
        )

        assertEquals(listOf("Artist A", "Artist B"), song.authors?.map { it.name })
        assertEquals(listOf("artist-a", "artist-b"), song.authors?.map { it.endpoint?.browseId })
    }

    @Test
    fun `byline without browse endpoints yields no authors`() {
        val song = parse(
            listOf(
                run("162K plays"),
                run("•"),
                run("51:03"),
            )
        )

        assertNull(song.authors)
    }

    @Test
    fun `byline run with a watch endpoint is excluded from authors`() {
        // The filter keeps browse endpoints only: a run that navigates to a watch
        // endpoint (browseEndpoint = null) is not an artist and must be dropped,
        // even though it does carry a navigation endpoint.
        val song = parse(
            listOf(
                run("Laur", browseId = "artist-1"),
                run("•"),
                watchRun("162K plays", "vid-plays"),
            )
        )

        assertEquals(listOf("Laur"), song.authors?.map { it.name })
    }

    @Test
    fun `fixedColumns duration is preserved alongside the authors filter`() {
        val song = parse(
            listOf(
                run("Laur", browseId = "artist-1"),
                run("•"),
                run("162K plays"),
            ),
            durationText = "51:03",
        )

        assertEquals("51:03", song.durationText)
        assertEquals("vid-1", song.key)
        assertEquals("Some Song", song.title)
    }

    @Test
    fun `artist song rows preserve supplied durations and allow missing durations`() {
        val byline = listOf(run("Laur", browseId = "artist-1"))
        for (duration in listOf("51:03", null)) {
            val renderer = songRenderer(byline, durationText = duration)
            val section = requireNotNull(
                ArtistPage.fromSectionListRendererContent(
                    SectionListRenderer.Content(
                        musicCarouselShelfRenderer = null,
                        musicShelfRenderer = MusicShelfRenderer(
                            bottomEndpoint = null,
                            contents = listOf(MusicShelfRenderer.Content(renderer, null, null)),
                            continuations = null,
                            title = Runs(listOf(run("Songs"))),
                        ),
                        gridRenderer = null,
                        musicDescriptionShelfRenderer = null,
                        musicPlaylistShelfRenderer = null,
                        musicEditablePlaylistDetailHeaderRenderer = null,
                        musicResponsiveHeaderRenderer = null,
                    ),
                ),
            )
            val overview = assertInstanceOf(Innertube.SongItem::class.java, section.items.single())
            val allSongs = requireNotNull(ArtistItemsPage.fromMusicResponsiveListItemRenderer(renderer))

            assertEquals("vid-1", overview.key)
            assertEquals(duration, overview.durationText)
            assertEquals(overview, allSongs)
        }
    }
}
