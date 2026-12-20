package app.n_zik.android.playback.services.automotive.session.commands

import java.util.concurrent.TimeUnit

import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.database.MatrixCursor
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionCallback
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.EXPLICIT_PREFIX
import app.n_zik.android.R
import app.n_zik.android.components.ui.screens.home.ondevice.getProfileLocalSongs
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.core.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.core.ondevice.scanDeviceLibrary
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.models.Album
import app.n_zik.android.models.Playlist
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.AutoSuggestedQueueLoader
import app.n_zik.android.playback.services.automotive.session.commands.AutoPlaylistActionTestFixtures.download
import app.n_zik.android.playback.services.automotive.session.commands.AutoPlaylistActionTestFixtures.onDatabase
import app.n_zik.android.playback.services.automotive.session.commands.AutoPlaylistActionTestFixtures.seed
import app.n_zik.android.playback.services.automotive.session.commands.AutoPlaylistActionTestFixtures.song
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.podcastBrowseId
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.showOnDevicePlaylistsKey
import app.n_zik.android.widget.PlaylistQuickPickSource

internal fun AutoLibraryPlaylistActionsTest.capturedRowsDropMissingFiles() {
    val removed = song("local:101").copy(title = "A")
    val remote = song("online12345").copy(title = "B", totalPlayTimeMs = 20_000L, podcastBrowseId = "MPSPsource")
    val present = song("local:102").copy(title = "C")
    onDatabase {
        listOf(removed, remote, present).forEach { Database.songTable.upsert(it) }
    }
    val deviceLibrary = "app.n_zik.android.core.ondevice.DeviceLibraryKt"
    val localSongs = "app.n_zik.android.components.ui.screens.home.ondevice.ProfileLocalSongsKt"
    mockkStatic(deviceLibrary, localSongs)
    var snapshot = DeviceLibrarySnapshot(songIds = setOf(removed.id, present.id))
    var scans = 0
    every { any<Context>().isDeviceLibraryEnabled(any()) } returns true
    coEvery { any<Context>().scanDeviceLibrary(false) } answers {
        scans++
        snapshot
    }
    every { any<Context>().getProfileLocalSongs(any(), any(), any()) } returns
        flowOf(linkedMapOf(removed to "", present to ""))
    try {
        val categories = listOf(AutoSessionConstants.ID_SONGS_ALL, AutoSessionConstants.ID_SONGS_ONDEVICE)
        val listings = categories.associateWith { parent ->
            callback.onGetChildren(mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
                parent, 0, 200, null).get(15, TimeUnit.SECONDS).value.orEmpty()
        }
        snapshot = DeviceLibrarySnapshot(songIds = setOf(present.id))
        for ((parent, rows) in listings) {
            val scansBeforeClick = scans
            val missingRow = rows.single { AutoMediaIdContract.parseSelection(it.mediaId)?.songId == removed.id }
            assertTrue(action(missingRow.mediaId).isEmpty())
            assertEquals(scansBeforeClick + 1, scans)
            val playAll = rows.single { AutoMediaIdContract.parseScopedAction(it.mediaId)?.shuffle == false }
            val expected = if (parent == AutoSessionConstants.ID_SONGS_ALL) listOf(remote.id, present.id)
                else listOf(present.id)
            val queue = actionItems(playAll.mediaId)
            assertEquals(expected, queue.map { it.mediaId })
            if (parent == AutoSessionConstants.ID_SONGS_ALL) assertEquals(remote.podcastBrowseId, queue.first().podcastBrowseId)
            assertEquals(scansBeforeClick + 2, scans)
        }
    } finally {
        unmockkStatic(deviceLibrary, localSongs)
    }
}

internal fun AutoLibraryPlaylistActionsTest.mixedDetailsKeepSelectedTrack() {
    val removed = song("local:101").copy(title = "A")
    val remote = song("remoteTrack").copy(title = "B")
    val present = song("local:102").copy(title = "C")
    val album = Album(id = "LOCAL_ALBUM_archive", title = "Archive")
    val playlist = Playlist(1, "Mix")
    onDatabase {
        Database.albumTable.insertIgnore(album)
        Database.playlistTable.insertIgnore(playlist)
        listOf(removed, remote, present).forEachIndexed { index, song ->
            Database.songTable.upsert(song)
            Database.songAlbumMapTable.map(song.id, album.id, index)
            Database.songPlaylistMapTable.map(song.id, playlist.id)
        }
    }
    val mediaResolver = mockk<ContentResolver>(relaxed = true)
    var deviceIds = setOf("101", "102")
    every {
        mediaResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, any(), any(), any(), null)
    } answers {
        val requestedIds = arg<Array<String>>(3)
        MatrixCursor(arrayOf(MediaStore.Audio.Media._ID)).apply {
            requestedIds.filter { it in deviceIds }.forEach { addRow(arrayOf(it.toLong())) }
        }
    }
    callback.release()
    callback = AutoSessionCallback(object : ContextWrapper(context) {
        override fun getContentResolver(): ContentResolver = mediaResolver
    }, Database, MyDownloadHelper)
    val parents = listOf("${PlayerServiceModern.ALBUM}/${album.id}", "${PlayerServiceModern.PLAYLIST}/${playlist.id}")
    val listings = parents.map { parent ->
        callback.onGetChildren(mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
            parent, 0, 200, null).get(15, TimeUnit.SECONDS).value.orEmpty()
    }
    deviceIds = setOf("102")
    for (rows in listings) {
        fun selection(id: String) = rows.single { AutoMediaIdContract.parseSelection(it.mediaId)?.songId == id }.mediaId
        assertTrue(action(selection(removed.id)).isEmpty())
        val queue = resolveAction(selection(present.id))
        assertEquals(listOf(remote.id, present.id), queue.mediaItems.map { it.mediaId })
        assertEquals(1, queue.startIndex)
        val playAll = rows.single { AutoMediaIdContract.parseScopedAction(it.mediaId)?.shuffle == false }
        assertEquals(listOf(remote.id, present.id), action(playAll.mediaId))
    }
}

internal fun AutoLibraryPlaylistActionsTest.suggestionsRecheckMembership() {
    val playlist = Playlist(1, "Road trip")
    seed(playlist, "removed", "local:101", "z-kept", "a-kept", "local:102", "local:103")
    val mediaResolver = mockk<ContentResolver>(relaxed = true)
    var deviceIds = setOf("101", "102")
    every {
        mediaResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, any(), any(), any(), null)
    } answers {
        val requestedIds = arg<Array<String>>(3)
        MatrixCursor(arrayOf(MediaStore.Audio.Media._ID)).apply {
            requestedIds.filter { it in deviceIds }.forEach { addRow(arrayOf(it.toLong())) }
        }
    }
    callback.release()
    callback = AutoSessionCallback(object : ContextWrapper(context) {
        override fun getContentResolver(): ContentResolver = mediaResolver
    }, Database, MyDownloadHelper)
    val source = PlaylistQuickPickSource()
    mockkObject(PlaylistQuickPickSource.Companion)
    every { PlaylistQuickPickSource.shared } returns source
    try {
        val rows = callback.onGetChildren(
            mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
            AutoSuggestedQueueLoader.ROOT_ID, 0, 20, null,
        ).get(15, TimeUnit.SECONDS).value.orEmpty()
        val suggestion = rows.single {
            it.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_PLAYLIST && it.mediaMetadata.title == playlist.name
        }
        assertEquals(false, AutoMediaIdContract.parseScopedAction(suggestion.mediaId)?.shuffle)
        assertEquals(listOf("removed", "local:101", "z-kept", "a-kept", "local:102"), action(suggestion.mediaId))

        onDatabase {
            Database.songPlaylistMapTable.deleteBySongId("removed", playlist.id)
            Database.songTable.upsert(song("added"))
            Database.songPlaylistMapTable.map("added", playlist.id)
        }
        deviceIds = setOf("102")

        val resolved = resolveAction(suggestion.mediaId)
        assertEquals(listOf("z-kept", "a-kept", "local:102"), resolved.mediaItems.map(MediaItem::mediaId))
        assertEquals(0, resolved.startIndex)
    } finally {
        unmockkObject(PlaylistQuickPickSource.Companion)
    }
}

internal fun AutoLibraryPlaylistActionsTest.deviceBrowseMatchesPlayback() {
    seed(Playlist(1, "Mixed"), "local:101", "local:102", "online")
    seed(Playlist(2, "Unavailable"), "local:103")
    seed(Playlist(3, "YouTube", "VLplaylist"), "local:101")
    val category = AutoSessionConstants.ID_PLAYLISTS_ON_DEVICE
    val detail = "${PlayerServiceModern.PLAYLIST}/1/${AutoMediaIdContract.ON_DEVICE_PLAYLIST_ROW}"
    val deviceSection = "${PlayerServiceModern.PLAYLIST}/1/${AutoMediaIdContract.PLAYLIST_SECTION_DEVICE}"
    var snapshot = DeviceLibrarySnapshot(songIds = setOf("local:101"))
    val deviceLibrary = "app.n_zik.android.core.ondevice.DeviceLibraryKt"
    mockkStatic(deviceLibrary)
    every { any<Context>().isDeviceLibraryEnabled(any()) } returns true
    coEvery { any<Context>().scanDeviceLibrary(false) } answers { snapshot }
    try {
        fun children(parent: String): List<MediaItem> = callback.onGetChildren(
            mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(), parent, 0, 200, null,
        ).get(15, TimeUnit.SECONDS).value.orEmpty()
        fun item(mediaId: String): MediaItem? = callback.onGetItem(
            mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(), mediaId,
        ).get(15, TimeUnit.SECONDS).value

        assertEquals("Mixed", item(detail)?.mediaMetadata?.title)
        assertEquals(context.getString(R.string.library_on_device_title), item(deviceSection)?.mediaMetadata?.title)
        val row = children(category).single { it.mediaMetadata.isBrowsable == true }
        assertEquals(detail, row.mediaId)
        assertEquals("Mixed", row.mediaMetadata.title)
        assertEquals(listOf("local:101"), action("${category}_PLAY_ALL"))
        assertEquals(listOf("local:101"), action("${category}_SHUFFLE"))

        val capturedTrack = children(detail).single { AutoMediaIdContract.isScopedSelection(it.mediaId) }
        assertEquals(listOf("local:101"), action(capturedTrack.mediaId))
        context.preferences.edit().putBoolean(showOnDevicePlaylistsKey, false).commit()
        assertTrue(children(category).isEmpty())
        assertTrue(children("${PlayerServiceModern.PLAYLIST}/1").any { it.mediaId == deviceSection })
        assertTrue(children(deviceSection).any { AutoMediaIdContract.isScopedSelection(it.mediaId) })
        context.preferences.edit().remove(showOnDevicePlaylistsKey).commit()
        snapshot = DeviceLibrarySnapshot()
        assertTrue(action(capturedTrack.mediaId).isEmpty())
        assertTrue(action("${category}_PLAY_ALL").isEmpty())
        assertTrue(children(category).isEmpty())
    } finally {
        unmockkStatic(deviceLibrary)
    }
}

internal fun AutoLibraryPlaylistActionsTest.offlinePlaylistEligibility() {
    seed(Playlist(1, "Mixed"), "local:101", "unavailable", "downloaded", "explicit")
    seed(Playlist(2, "Remote"), "unavailable", "downloaded", "explicit")
    onDatabase { Database.songTable.upsert(song("explicit").copy(title = "${EXPLICIT_PREFIX}Explicit")) }
    context.preferences.edit().putBoolean(parentalControlEnabledKey, true).commit()
    online = false
    MyDownloadHelper.downloads.value = mapOf("downloaded" to download("downloaded"))
    val deviceLibrary = "app.n_zik.android.core.ondevice.DeviceLibraryKt"
    mockkStatic(deviceLibrary)
    every { any<Context>().isDeviceLibraryEnabled(any()) } returns true
    coEvery { any<Context>().scanDeviceLibrary(false) } returns DeviceLibrarySnapshot(songIds = setOf("local:101"))
    try {
        fun children(id: String) = callback.onGetChildren(mockk<MediaLibrarySession>(),
            mockk<MediaSession.ControllerInfo>(), id, 0, 200, null).get(15, TimeUnit.SECONDS).value.orEmpty()
        val parent = "${PlayerServiceModern.PLAYLIST}/1"
        val all = children(parent).single { it.mediaId == "$parent/${AutoMediaIdContract.PLAYLIST_SECTION_ALL}" }
        val songs = children(all.mediaId).mapNotNull { AutoMediaIdContract.parseSelection(it.mediaId)?.songId }
        assertEquals(setOf("local:101", "unavailable", "downloaded"), songs.toSet())
        assertEquals(songs.size.toString(), all.mediaMetadata.subtitle)
        val device = children("$parent/${AutoMediaIdContract.PLAYLIST_SECTION_DEVICE}")
        assertEquals(listOf("local:101"), device.mapNotNull { AutoMediaIdContract.parseSelection(it.mediaId)?.songId })

        val direct = children("${PlayerServiceModern.PLAYLIST}/2")
        val selections = direct.mapNotNull { row -> AutoMediaIdContract.parseSelection(row.mediaId)?.let { it.songId to row.mediaId } }.toMap()
        assertEquals(setOf("unavailable", "downloaded"), selections.keys)
        val unavailable = selections.getValue("unavailable")
        assertEquals(unavailable, callback.onGetItem(mockk<MediaLibrarySession>(), mockk<MediaSession.ControllerInfo>(),
            unavailable).get(15, TimeUnit.SECONDS).value?.mediaId)
        assertTrue(action(unavailable).isEmpty())
        assertTrue(callback.onAddMediaItems(mockk<MediaSession>(), mockk<MediaSession.ControllerInfo>(),
            mutableListOf(MediaItem.Builder().setMediaId(unavailable).build())).get(15, TimeUnit.SECONDS).isEmpty())
        assertEquals(listOf("downloaded"), action(selections.getValue("downloaded")))
        val actions = direct.filter { AutoMediaIdContract.isQueueAction(it.mediaId) }
        assertEquals(2, actions.size)
        actions.forEach { assertEquals(listOf("downloaded"), action(it.mediaId)) }
        MyDownloadHelper.downloads.value = emptyMap()
        val unavailableRows = children("${PlayerServiceModern.PLAYLIST}/2")
        assertEquals(2, unavailableRows.count { AutoMediaIdContract.isScopedSelection(it.mediaId) })
        assertFalse(unavailableRows.any { AutoMediaIdContract.isQueueAction(it.mediaId) })
    } finally {
        unmockkStatic(deviceLibrary)
    }
}

internal fun AutoLibraryPlaylistActionsTest.appendDropsRemovedTracks() {
    seed(Playlist(1, "Saved"), "kept", "removed")
    val session = mockk<MediaLibrarySession>()
    val controller = mockk<MediaSession.ControllerInfo>()
    val selections = callback.onGetChildren(session, controller, "${PlayerServiceModern.PLAYLIST}/1", 0, 20, null)
        .get(15, TimeUnit.SECONDS).value.orEmpty()
        .mapNotNull { item -> AutoMediaIdContract.parseSelection(item.mediaId)?.songId?.let { it to item } }.toMap()
    val request = mutableListOf(selections.getValue("removed"), selections.getValue("kept"))
    fun append() = callback.onAddMediaItems(session, controller, request)
        .get(15, TimeUnit.SECONDS).map(MediaItem::mediaId)

    assertEquals(listOf("removed", "kept"), append())
    onDatabase { Database.songPlaylistMapTable.deleteBySongId("removed", 1) }
    assertEquals(listOf("kept"), append())
}
