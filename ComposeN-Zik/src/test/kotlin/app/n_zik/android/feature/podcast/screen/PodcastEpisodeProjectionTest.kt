package app.n_zik.android.feature.podcast.screen

import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.innertube.Innertube
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PodcastEpisodeProjectionTest {
    @Test
    fun `parental control filters both complete and partial shelves before playback`() {
        val clean = episode("Clean episode", "clean")
        val explicit = episode("${EXPLICIT_PREFIX}Explicit episode", "explicit")
        val partial = listOf(explicit, clean)
        val complete = listOf(clean, explicit)

        assertEquals(listOf(clean), podcastEpisodesForView(complete, partial, parentalControlEnabled = true))
        assertEquals(listOf(clean), podcastEpisodesForView(null, partial, parentalControlEnabled = true))
        assertEquals(complete, podcastEpisodesForView(complete, partial, parentalControlEnabled = false))
        assertEquals(emptyList<Innertube.Podcast.EpisodeItem>(), podcastEpisodesForView(emptyList(), partial, true))
    }

    private fun episode(title: String, videoId: String) = Innertube.Podcast.EpisodeItem(
        title = title,
        author = null,
        description = null,
        thumbnail = emptyList(),
        createdDay = null,
        durationString = null,
        videoId = videoId,
    )
}
