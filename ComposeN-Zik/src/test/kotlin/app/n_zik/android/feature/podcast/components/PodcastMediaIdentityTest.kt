package app.n_zik.android.feature.podcast.components

import androidx.compose.runtime.mutableStateOf
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.data.database.Converters
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.models.Song
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.asPodcastMediaItem
import app.n_zik.android.core.media.podcastBrowseId
import app.n_zik.android.core.media.withPodcastSource
import app.n_zik.innertube.Innertube
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.mockkStatic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@UnstableApi
class PodcastMediaIdentityTest {
    @Test
    fun episodeKeepsItsExactPodcastWhenTheQueueIsRestored() {
        val episode = Innertube.Podcast.EpisodeItem(
            title = "Episode",
            author = "Publisher",
            description = null,
            thumbnail = emptyList(),
            createdDay = null,
            durationString = null,
            videoId = "WAa1hUAlFmI",
        )
        val podcastId = "MPSPPLXK2KwV2tv0jwie5sRfW9Mrdz3gyZp9Vr"
        val item = episode.asPodcastMediaItem(podcastId)
        val restored = Converters.mediaItemFromByteArray(Converters.mediaItemToByteArray(item))

        assertEquals(podcastId, restored?.podcastBrowseId)
        assertEquals(episode.videoId, restored?.mediaId)
        assertNull(restored?.mediaMetadata?.albumTitle)
        assertNull(MediaItem.fromUri("https://example.org/track").podcastBrowseId)
    }

    @Test
    fun `podcast download dialogs capture only eligible episodes from the selection`() {
        val podcastId = "MPSPPLXK2KwV2tv0jwie5sRfW9Mrdz3gyZp9Vr"
        fun episode(id: String) = MediaItem.Builder().setMediaId(id).build().withPodcastSource(podcastId).asSong
        val saved = episode("saved")
        val missing = episode("missing")
        var selected = listOf(saved, missing, missing)
        val existing = setOf(saved.id)
        val pendingAdd = mutableStateOf<List<Song>?>(null)
        val pendingRemoval = mutableStateOf<List<Song>?>(null)
        val add = DownloadAllSongsDialog(pendingAdd, { selected }, null) { existing }
        val remove = DeleteAllDownloadedSongsDialog(pendingRemoval, { selected }, null) { existing }

        val context = ApplicationProvider.getApplicationContext<Application>()
        val profile = ProfileStorageIdentity("profile", "generation")
        mockkStatic(::appContext) {
            every { appContext() } returns context
            mockkObject(ProfileDownloadCommands.Companion) {
                every { ProfileDownloadCommands.capture(context) } returns ProfileDownloadCommands(profile, profile)
                add.onShortClick()
            }
        }
        remove.onShortClick()
        assertEquals(listOf(missing), pendingAdd.value)
        assertEquals(listOf(saved), pendingRemoval.value)
        assertEquals(podcastId, pendingAdd.value?.single()?.podcastBrowseId)
        selected = listOf(saved)
        assertEquals(false, add.isEnabled)
        selected = listOf(missing)
        assertEquals(false, remove.isEnabled)
    }

    @Test
    fun `locally decorated source keeps the exact provider ID in playback metadata`() {
        val item = MediaItem.fromUri("https://example.org/episode")
        val podcastId = "MPSPPLXK2KwV2tv0jwie5sRfW9Mrdz3gyZp9Vr"
        val sourced = item.withPodcastSource("$MODIFIED_PREFIX$podcastId")

        assertEquals(podcastId, sourced.podcastBrowseId)
        assertEquals(podcastId, sourced.mediaMetadata.extras?.getString("podcastBrowseId"))
        assertEquals(item.mediaId, sourced.mediaId)
        assertNull(item.withPodcastSource("${MODIFIED_PREFIX}SPOTIFY_IMPORT").podcastBrowseId)
    }
}
