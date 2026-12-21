package app.n_zik.android.playback.services.automotive.session.selection

import java.util.concurrent.TimeUnit

import androidx.media3.common.MediaItem
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

import app.n_zik.android.playback.services.automotive.session.commands.AutoLibraryPlaylistActionsTest
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.core.database.Database
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Event
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.SongArtistMap
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.session.commands.AutoPlaylistActionTestFixtures.onDatabase
import app.n_zik.android.playback.services.automotive.session.commands.AutoPlaylistActionTestFixtures.seed
import app.n_zik.android.utils.media.PlaybackSurface
import app.n_zik.android.utils.media.historyEvent
import app.n_zik.android.core.settings.homeAlbumsOrderKey
import app.n_zik.android.core.settings.homeArtistsOrderKey
import app.n_zik.android.core.settings.homePlaylistsOrderKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.showHistoryAlbumsKey
import app.n_zik.android.core.settings.showHistoryArtistsKey
import app.n_zik.android.core.settings.showHistoryPlaylistsKey

internal fun AutoLibraryPlaylistActionsTest.collectionHistory() {
    val sample = MediaItem.Builder().setMediaId("one").build()
    fun origin(parent: String, online: Boolean = true) =
        sample.withAutoOrigin(parent, online).historyEvent(sample.mediaId, 5L, 5000L, false)
    val chart = sample.withAutoOrigin(AutoSessionConstants.ID_QUICK_PICKS, true, "charts:0")
    assertEquals(PlaybackSurface.Charts.name, chart.historyEvent(sample.mediaId, 5L, 5000L, false).sourcePage)
    assertEquals("favorites", origin(AutoSessionConstants.ID_SONGS_FAVORITES).sourceType)
    assertEquals(PlaybackSurface.History.name, origin(AutoSessionConstants.ID_SONGS_HISTORY).sourcePage)
    val search = "${AutoSessionConstants.ID_SEARCH_SONGS}/private-query"
    assertEquals(PlaybackSurface.LocalSearch.name, origin(search, false).sourcePage)
    assertEquals(PlaybackSurface.OnlineSearch.name, origin(search).sourcePage)
    assertTrue(origin(search).sourceSection == null)
    val podcast = onDatabase { requireNotNull(autoCollectionSource(Database, "playlist/MPSPexample")) }
    assertEquals("podcast", podcast.tag(sample).historyEvent(sample.mediaId, 5L, 5000L, false).sourceType)

    seed(Playlist(1, "First"), "one")
    seed(Playlist(2, "Second"), "two")
    seed(Playlist(3, "Unplayed"), "three")
    onDatabase {
        Database.albumTable.insertIgnore(Album("album-id", title = "Album"))
        Database.artistTable.insertIgnore(Artist("artist-id", name = "Artist"))
        Database.songAlbumMapTable.map("one", "album-id", 0)
        Database.songArtistMapTable.insertIgnore(SongArtistMap(songId = "one", artistId = "artist-id"))
        for ((index, parent) in listOf("album" to "album-id", "artist" to "artist-id", "playlist" to "1", "playlist" to "2").withIndex()) {
            Database.eventTable.insertIgnore(Event(
                songId = if (index == 3) "two" else "one", timestamp = index.toLong() + 1, playTime = 5000,
                sourceType = parent.first, sourceId = parent.second,
            ))
        }
    }
    fun children(parent: String) = callback.onGetChildren(
        mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(), parent, 0, 200, null,
    ).get(15, TimeUnit.SECONDS).value.orEmpty().map { it.mediaId }

    val order = """["all","history"]"""
    context.preferences.edit().putString(homeAlbumsOrderKey, order).putString(homeArtistsOrderKey, order)
        .putString(homePlaylistsOrderKey, order).commit()
    val folders = listOf(
        Triple(PlayerServiceModern.ALBUM, AutoSessionConstants.ID_ALBUMS_HISTORY, showHistoryAlbumsKey),
        Triple(PlayerServiceModern.ARTIST, AutoSessionConstants.ID_ARTISTS_HISTORY, showHistoryArtistsKey),
        Triple(PlayerServiceModern.PLAYLIST, AutoSessionConstants.ID_PLAYLISTS_HISTORY, showHistoryPlaylistsKey),
    )
    for ((type, folder, key) in folders) {
        assertEquals(folder, children(type)[1])
        val ids = if (type == PlayerServiceModern.PLAYLIST) listOf("2", "1") else listOf("$type-id")
        val items = actionItems("${folder}_PLAY_ALL")
        assertEquals(ids, items.map { item ->
            val event = item.historyEvent(item.mediaId, 5L, 5000L, false)
            assertEquals(type, event.sourceType)
            event.sourceId
        })
        assertEquals(items.size, actionItems("${folder}_SHUFFLE").size)
        context.preferences.edit().putBoolean(key, false).commit()
        assertFalse(folder in children(type))
        assertTrue(children(folder).isEmpty())
        assertTrue(actionItems("${folder}_PLAY_ALL").isEmpty())
    }
}
