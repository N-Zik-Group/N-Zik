package app.n_zik.android.playback.services.automotive.session.commands

import java.util.concurrent.TimeUnit

import android.net.Uri
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.components.ui.screens.home.library.YOUTUBE_LIBRARY_FILTER_KEY
import app.n_zik.android.core.database.Database
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.models.Playlist
import app.n_zik.android.playback.services.automotive.session.commands.AutoPlaylistActionTestFixtures.onDatabase
import app.n_zik.android.playback.services.automotive.session.commands.AutoPlaylistActionTestFixtures.seed
import app.n_zik.android.playback.services.automotive.session.commands.AutoPlaylistActionTestFixtures.song
import app.n_zik.android.utils.maxSongsInQueueAndroidAutoKey
import app.n_zik.android.utils.preferences

internal fun AutoLibraryPlaylistActionsTest.includeSavedAndImportedPodcasts() {
    seed(Playlist(1, "A podcast", "MPSPfirst", isYoutubePlaylist = false), "episode-a", "shared")
    seed(Playlist(2, "B imported podcast", "${MODIFIED_PREFIX}MPSPsecond"), "episode-b", "shared")
    seed(Playlist(3, "C playlist", "VLmusic", isYoutubePlaylist = true), "music")
    seed(Playlist(4, "D local", "provider-marker", isYoutubePlaylist = true), "local-song")
    context.preferences.edit().putString(YOUTUBE_LIBRARY_FILTER_KEY, "Playlists").commit()
    val before = context.preferences.all.toMap()
    val podcastIds = listOf("episode-a", "shared", "episode-b")
    assertEquals(podcastIds, action("PLAYLISTS_YT_PODCASTS_PLAY_ALL"))
    assertEquals(podcastIds.toSet(), action("PLAYLISTS_YT_PODCASTS_SHUFFLE").toSet())
    assertEquals(listOf("music"), action("PLAYLISTS_YT_PLAYLISTS_PLAY_ALL"))
    val all = podcastIds + "music"
    assertEquals(all, action("PLAYLISTS_YT_ALL_PLAY_ALL"))
    assertEquals(all, action("PLAYLISTS_YT_PLAY_ALL"))
    assertEquals(all.toSet(), action("PLAYLISTS_YT_SHUFFLE").toSet())
    assertEquals(before, context.preferences.all)
}

internal fun AutoLibraryPlaylistActionsTest.skipEmptyAndDislikedPodcastGroups() = runBlocking<Unit> {
    assertTrue(action("PLAYLISTS_YT_PODCASTS_PLAY_ALL").isEmpty())
    seed(Playlist(1, "Podcast", "MPSPfirst"), "blocked")
    onDatabase { Database.songTable.upsert(song("blocked").copy(likedAt = -1L)) }
    assertTrue(action("PLAYLISTS_YT_PODCASTS_SHUFFLE").isEmpty())
    assertTrue(action("PLAYLISTS_YT_PLAY_ALL").isEmpty())
}

internal fun AutoLibraryPlaylistActionsTest.retainDownloadedEpisodesOffline() = runBlocking<Unit> {
    seed(Playlist(1, "Podcast", "MPSPfirst"), "a-unavailable", "b-downloaded", "c-disliked")
    onDatabase { Database.songTable.upsert(song("c-disliked").copy(likedAt = -1L)) }
    fun download(id: String) = Download(
        DownloadRequest.Builder(id, Uri.parse("https://example.test/$id")).build(),
        Download.STATE_COMPLETED, 0L, 0L, 0L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE,
    )
    MyDownloadHelper.downloads = MutableStateFlow(mapOf(
        "b-downloaded" to download("b-downloaded"), "c-disliked" to download("c-disliked"),
    ))
    online = false
    val rows = callback.onGetChildren(
        mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
        AutoSessionConstants.ID_PLAYLISTS_YT_PODCASTS, 0, 200, null,
    ).get(15, TimeUnit.SECONDS).value.orEmpty()
    val actions = rows.filter { AutoMediaIdContract.isQueueAction(it.mediaId) }.map { it.mediaId }
    assertEquals(setOf("PLAYLISTS_YT_PODCASTS_PLAY_ALL", "PLAYLISTS_YT_PODCASTS_SHUFFLE"), actions.toSet())
    actions.forEach { assertEquals(listOf("b-downloaded"), action(it)) }
}

internal fun AutoLibraryPlaylistActionsTest.capPodcastAggregateQueue() {
    val ids = (0 until 55).map { "episode-%02d".format(it) }
    seed(Playlist(1, "Podcast", "MPSPfirst"), *ids.toTypedArray())
    context.preferences.edit().putString(maxSongsInQueueAndroidAutoKey, "50").commit()
    assertEquals(ids.take(50), action("PLAYLISTS_YT_PODCASTS_PLAY_ALL"))
}
