package app.n_zik.android.playback.services.automotive.session.selection

import java.util.concurrent.TimeUnit

import androidx.media3.session.MediaSession
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.playback.services.automotive.browse.handlers.BrowseHandler
import app.n_zik.android.playback.services.automotive.mapping.SessionMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.selection.AutoBrowseSnapshotTestFixtures.mapped
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.data.settings.preferences

internal fun AutoBrowseSnapshotSelectionTest.assertQueue(parent: String, ids: List<String>) {
    val shown = tree.selectionStore.capture(parent, mapped(parent, ids))
    val result = select(shown[1].mediaId)
    assertEquals(parent, ids, result.mediaItems.map { it.mediaId })
    assertEquals(parent, 1, result.startIndex)
    assertEquals(parent, ids[1], result.mediaItems[result.startIndex].mediaId)
}

// The synchronous scenario waits for browse refreshes before replaying captured actions.
internal fun AutoBrowseSnapshotSelectionTest.refreshKeepsCapture() = runBlocking<Unit> {
    val parent = "playlist/42"
    val ids = (0 until 205).map { "displayed-${204 - it}" }
    // Synchronous JUnit fixture setup must dispatch Room writes off its main thread.
    runBlocking { withContext(NzikDispatchers.DATA) {
        Database.playlistTable.insertIgnore(Playlist(id = 42, name = "Different persisted ordering"))
        ids.reversed().forEach { id ->
            Database.songTable.upsert(Song.makePlaceholder(id))
            Database.songPlaylistMapTable.map(id, 42)
        }
        assertEquals(ids.reversed(), Database.songPlaylistMapTable.allSongsOf(42).first().map { it.id })
    } }
    val handler = mockk<BrowseHandler>(relaxUnitFun = true)
    every { handler.handles(parent) } returns true
    coEvery { handler.getChildren(parent, context, Database, any(), null) } returnsMany listOf(
        listOf(AutoSessionConstants.shuffleItem(context, AutoMediaIdContract.playlistShuffle("42"))) + mapped(parent, ids),
        listOf(AutoSessionConstants.shuffleItem(context, AutoMediaIdContract.playlistShuffle("42"))) + mapped(parent, listOf("replacement"))
    )
    AutoBrowseTree::class.java.getDeclaredField("handlers").apply { isAccessible = true }.set(tree, listOf(handler))
    // The browse API is suspend while JUnit test methods are synchronous.
    val original = runBlocking { tree.getChildren(parent, -1, null) }
    val playAll = original.first { AutoMediaIdContract.isQueueAction(it.mediaId) && !AutoMediaIdContract.isShuffle(it.mediaId) }
    val shuffle = original.first { AutoMediaIdContract.isShuffle(it.mediaId) }
    // Reopening the same parent replaces its newest list, but the earlier actions still own their capture.
    // Finish the suspend browse refresh before replaying the previously captured action.
    runBlocking { tree.getChildren(parent, -1, null) }
    assertEquals(ids, select(playAll.mediaId).mediaItems.map { it.mediaId })
    val shuffled = select(shuffle.mediaId).mediaItems.map { it.mediaId }
    assertEquals(ids.size, shuffled.size)
    assertEquals(ids.toSet(), shuffled.toSet())
    assertTrue(shuffled.contains("displayed-204"))
}

// The synchronous scenario waits for the latest exclusions before checking playback.
internal fun AutoBrowseSnapshotSelectionTest.currentCategoryExclusions() = runBlocking<Unit> {
    val ids = listOf("kept-first", "newly-disliked", "repeated", "kept-middle", "repeated")
    val parents = listOf(
        AutoSessionConstants.ID_SONGS_ALL,
        AutoSessionConstants.ID_SONGS_FAVORITES,
        AutoSessionConstants.ID_SONGS_DOWNLOADED,
        AutoSessionConstants.ID_SONGS_CACHED,
        AutoSessionConstants.ID_SONGS_TOP,
        AutoSessionConstants.ID_SONGS_ONDEVICE,
        "${AutoSessionConstants.ID_SEARCH_SONGS}/AC/DC"
    )
    val captures = parents.map { parent ->
        tree.selectionStore.capture(parent, listOf(
            AutoSessionConstants.playAllItem(context, "${parent.substringBefore('/')}_PLAY_ALL"),
            AutoSessionConstants.shuffleItem(context, "${parent.substringBefore('/')}_SHUFFLE")
        ) + mapped(parent, ids))
    }
    // Synchronous JUnit fixture setup must dispatch Room writes off its main thread.
    runBlocking { withContext(NzikDispatchers.DATA) {
        Database.songTable.upsert(Song.makePlaceholder("newly-disliked").copy(likedAt = -1L))
    } }
    val expected = listOf("kept-first", "repeated", "kept-middle", "repeated")
    captures.forEachIndexed { index, shown ->
        val parent = parents[index]
        val playAll = select(shown[0].mediaId)
        assertEquals(parent, expected, playAll.mediaItems.map { it.mediaId })
        assertEquals(parent, 0, playAll.startIndex)
        assertEquals(parent, 0L, playAll.startPositionMs)
        val shuffle = select(shown[1].mediaId)
        assertEquals(parent, expected.groupingBy { it }.eachCount(), shuffle.mediaItems.map { it.mediaId }.groupingBy { it }.eachCount())
        assertEquals(parent, 0, shuffle.startIndex)
        val selected = select(shown.last().mediaId)
        assertEquals(parent, expected, selected.mediaItems.map { it.mediaId })
        assertEquals(parent, 3, selected.startIndex)
        assertEquals(parent, 1234L, selected.startPositionMs)
        assertTrue(parent, select(shown[3].mediaId).mediaItems.isEmpty())
    }
}

// Wait for the suspend detail browse before applying click-time shuffle exclusions.
internal fun AutoBrowseSnapshotSelectionTest.detailShuffleExclusions() = runBlocking<Unit> {
    val ids = listOf("first", "newly-disliked", "last")
    val detailParents = listOf("playlist/42", "album/A", "artist/A", "artist/A/videos")
    val parents = detailParents + listOf(
        AutoSessionConstants.ID_QUICK_PICKS,
        AutoSessionConstants.ID_SONGS_DISLIKED,
        AutoSessionConstants.ID_SEARCH_VIDEOS
    )
    withContext(NzikDispatchers.DATA) {
        Database.playlistTable.insertIgnore(Playlist(id = 42, name = "Captured playlist"))
        ids.forEachIndexed { index, id ->
            Database.songTable.upsert(Song.makePlaceholder(id))
            Database.songPlaylistMapTable.mapAtPosition(id, 42, index)
        }
    }
    val captures = parents.map { parent ->
        tree.selectionStore.capture(parent, listOf(
            AutoSessionConstants.playAllItem(context, "POLICY_PLAY_ALL"),
            AutoSessionConstants.shuffleItem(context, AutoMediaIdContract.playlistShuffle("detail"))
        ) + mapped(parent, ids))
    }
    withContext(NzikDispatchers.DATA) {
        Database.songTable.upsert(Song.makePlaceholder("newly-disliked").copy(likedAt = -1L))
    }
    captures.forEachIndexed { index, shown ->
        val parent = parents[index]
        assertEquals(parent, ids, select(shown[0].mediaId).mediaItems.map { it.mediaId })
        val shuffleIds = if (parent in detailParents) ids - "newly-disliked" else ids
        assertEquals(parent, shuffleIds.toSet(), select(shown[1].mediaId).mediaItems.map { it.mediaId }.toSet())
        val selected = select(shown[3].mediaId)
        assertEquals(parent, ids, selected.mediaItems.map { it.mediaId })
        assertEquals(parent, 1, selected.startIndex)
    }
}

// The synchronous JUnit test seeds disliked songs through Room's suspend DAO.

// The synchronous scenario waits for the device-membership update before checking playback.
internal fun AutoBrowseSnapshotSelectionTest.currentDeviceMembership() = runBlocking<Unit> {
    val retained = "local:101"
    val disliked = "local:102"
    val removed = "local:103"
    val tooLong = "local:104"
    val ids = listOf(retained, disliked, removed, tooLong)
    context.preferences.edit().putString(excludeSongsWithDurationLimitKey, DurationInMinutes.`10`.name).commit()
    val parents = listOf(
        "${AutoSessionConstants.ID_ALBUMS_ONDEVICE}/LOCAL_ALBUM_DEVICE_test",
        "${AutoSessionConstants.ID_ARTISTS_ONDEVICE}/LOCAL_ARTIST_DEVICE_test",
    )
    mockkObject(tree.deviceGroupsHandler)
    val currentSongs = listOf(retained, disliked, tooLong).map {
        Song.makePlaceholder(it).copy(durationText = if (it == tooLong) "10:00" else "2:00")
    }
    val captures = parents.associateWith { parent ->
        coEvery { tree.deviceGroupsHandler.songs(parent, context, Database) } returns currentSongs
        tree.selectionStore.capture(parent, listOf(
            AutoSessionConstants.shuffleItem(context,
                AutoMediaIdContract.playlistShuffle(AutoMediaIdContract.deviceGroupAction(parent))),
        ) + ids.map { id ->
            val song = currentSongs.firstOrNull { it.id == id } ?: Song.makePlaceholder(id)
            SessionMediaItemMapper.mapSongToMediaItem(song, parent)
        })
    }
    withContext(NzikDispatchers.DATA) {
        Database.songTable.upsert(Song.makePlaceholder(disliked).copy(likedAt = -1L))
    }

    captures.forEach { (parent, rows) ->
        val shuffle = rows.first().mediaId
        assertEquals(parent, listOf(retained), select(shuffle).mediaItems.map { it.mediaId })
        val playAll = select(AutoMediaIdContract.playAllFor(shuffle))
        assertEquals(parent, listOf(retained), playAll.mediaItems.map { it.mediaId })
        val direct = select(rows[1].mediaId)
        assertEquals(parent, listOf(retained), direct.mediaItems.map { it.mediaId })
        assertEquals(parent, 0, direct.startIndex)
        assertTrue(select(rows[2].mediaId).mediaItems.isEmpty())
        assertTrue(select(rows[4].mediaId).mediaItems.isEmpty())
    }
}

// Wait for the suspend browse and queue operations before comparing append exclusions.
internal fun AutoBrowseSnapshotSelectionTest.appendReappliesExclusions() = runBlocking<Unit> {
    val filtered = listOf(AutoSessionConstants.ID_SONGS_ALL, AutoSessionConstants.ID_SONGS_FAVORITES,
        AutoSessionConstants.ID_SONGS_DOWNLOADED, AutoSessionConstants.ID_SONGS_CACHED,
        AutoSessionConstants.ID_SONGS_TOP, AutoSessionConstants.ID_SONGS_ONDEVICE,
        "${AutoSessionConstants.ID_SEARCH_SONGS}/AC/DC")
    val unfiltered = listOf("album/A", "playlist/VL42", "artist/A/videos",
        AutoSessionConstants.ID_QUICK_PICKS, AutoSessionConstants.ID_SONGS_DISLIKED,
        AutoSessionConstants.ID_SEARCH_VIDEOS)
    val captures = (filtered + unfiltered).associateWith { parent ->
        val items = mapped(parent, listOf("first", "blocked", "repeat", "repeat")).mapIndexed { index, item ->
            item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setTrackNumber(index + 1).build()).build()
        }
        tree.selectionStore.capture(parent, items)
    }
    // Synchronous JUnit setup dispatches the click-time dislike change off Room's main thread.
    runBlocking { withContext(NzikDispatchers.DATA) {
        Database.songTable.upsert(Song.makePlaceholder("blocked").copy(likedAt = -1L))
    } }
    captures.forEach { (parent, shown) ->
        val appended = callback.onAddMediaItems(mockk<MediaSession>(), mockk<MediaSession.ControllerInfo>(),
            mutableListOf(shown[3], shown[1], shown[0], shown[2])).get(15, TimeUnit.SECONDS)
        val excluded = parent in filtered
        assertEquals(parent, if (excluded) listOf("repeat", "first", "repeat") else listOf("repeat", "blocked", "first", "repeat"),
            appended.map { it.mediaId })
        assertEquals(parent, if (excluded) listOf(4, 1, 3) else listOf(4, 2, 1, 3),
            appended.map { it.mediaMetadata.trackNumber })
    }
}
