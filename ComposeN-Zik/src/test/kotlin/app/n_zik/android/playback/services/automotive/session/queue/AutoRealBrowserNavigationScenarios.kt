package app.n_zik.android.playback.services.automotive.session.queue

import java.io.File

import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.SessionError
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionCallback
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.data.profiles.storage.coversDir
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.artwork.SessionArtworkPlayer
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.playback.services.automotive.browse.home.AutoSuggestedQueueLoader
import app.n_zik.android.playback.services.automotive.browse.handlers.BrowseHandler
import app.n_zik.android.playback.services.automotive.artwork.ArtworkRevisions
import app.n_zik.android.playback.services.automotive.selection.AutoSelectionStore
import app.n_zik.android.data.profiles.preferences.getActiveProfile

internal fun AutoRealSessionQueueOwnershipTest.subscriptionRefresh() {
    val songs = mockk<SongTable>()
    every { Database.songTable } returns songs
    coEvery { songs.findByIdDirect(any()) } returns null
    val root = await(first.getLibraryRoot(null)).value
    assertEquals(true, root?.mediaMetadata?.isBrowsable)
    assertEquals(0, await(first.subscribe(PlayerServiceModern.ROOT, null)).resultCode)
    assertEquals(0, await(first.subscribe(PlayerServiceModern.ARTIST, null)).resultCode)
    callback.refreshArtwork(session)
    pumpUntil { childCounts.any { it.first == PlayerServiceModern.ARTIST } }
    val tree = browseTree()
    val handler = mockk<BrowseHandler>(relaxUnitFun = true)
    every { handler.handles(any()) } returns true
    coEvery { handler.getChildren(any(), any(), any(), any(), any()) } returns
        (0 until 205).map { item("track-$it").buildUpon().setMediaMetadata(
            item("track-$it").mediaMetadata.buildUpon().setIsBrowsable(false).build()).build() }
    AutoBrowseTree::class.java.getDeclaredField("handlers").apply { isAccessible = true }.set(tree, listOf(handler))
    val rows = await(first.getChildren("album/generated", 0, 1, null)).value.orEmpty()
    val folder = rows.first()
    assertTrue(folder.mediaId.startsWith("AA_PAGE"))
    val unseenPageId = AutoMediaIdContract.page("album/generated", 1)
    assertTrue(await(first.getItem(unseenPageId)).resultCode != 0)
    assertEquals(unseenPageId, await(first.getChildren("album/generated", 1, 1, null)).value?.single()?.mediaId)
    assertEquals(0, await(first.subscribe(unseenPageId, null)).resultCode)
    assertEquals(0, await(first.subscribe(folder.mediaId, null)).resultCode)
    assertEquals(folder.mediaMetadata.title, await(first.getItem(folder.mediaId)).value?.mediaMetadata?.title)
    await(first.getChildren(PlayerServiceModern.ROOT, 0, 20, null))
    assertEquals(0, await(first.subscribe(folder.mediaId, null)).resultCode)
    assertTrue(await(first.subscribe("album/unseen", null)).resultCode != 0)
    val playable = capturedExplicit()
    gate.complete(Unit)
    assertTrue(await(first.subscribe(playable.mediaId, null)).resultCode != 0)
    callback.refreshArtwork(session)
    pumpUntil { childCounts.any { it.first == PlayerServiceModern.ROOT } }
    callback.invalidateAccess(session)
    assertTrue(await(first.getItem(folder.mediaId)).resultCode != 0)
}

private fun AutoRealSessionQueueOwnershipTest.startArtworkObservation(service: PlayerServiceModern) {
    val scope = service.coroutineScope.coroutineContext.job
    val existing = scope.children.toSet()
    service.observeSessionArtwork()
    val observer = scope.children.single { it !in existing }
    val main = shadowOf(Looper.getMainLooper())
    main.idle()
    // The initial StateFlow emission reads the browse tree on DATA before publishing on Main.
    pumpUntil { observer.children.none() }
    main.idle()
    assertTrue(observer.isActive)
}

internal fun AutoRealSessionQueueOwnershipTest.serviceArtworkRevision() {
    val profile = getActiveProfile(context)
    val remote = "https://images.example.test/changed.jpg"
    val coverDir = coversDir(context, profile).apply { mkdirs() }
    val songCover = File(coverDir, "cover_artwork-test.jpg").apply { writeBytes(byteArrayOf(1)) }
    val registeredCover = File(coverDir, "registered-artwork-test.jpg").apply { writeBytes(byteArrayOf(2)) }
    val oldArtworkBytes = byteArrayOf(1, 2, 3)
    fun row(id: String, art: Uri, local: Boolean = false): MediaItem = item(id).buildUpon().setMediaMetadata(
        MediaMetadata.Builder().setTitle(id).setArtworkUri(art).setIsBrowsable(false).setIsPlayable(true).apply {
            if (local) {
                setArtworkData(oldArtworkBytes, MediaMetadata.PICTURE_TYPE_ILLUSTRATION)
                setExtras(Bundle().apply { putBoolean("isCoverModified", true) })
            }
        }.build(),
    ).build()
    val known = listOf(
        row("remote", Uri.parse(remote)),
        row("song-path", ArtworkContentProvider.uriForSource(context, "artwork-test", songCover), local = true),
        row("registered-path", ArtworkContentProvider.uriForSource(context, "artwork-test", registeredCover), local = true),
    )
    assertEquals(1, known[1].mediaMetadata.artworkUri?.pathSegments?.size)
    assertEquals("source", known[2].mediaMetadata.artworkUri?.pathSegments?.first())
    val untouched = row("untouched", Uri.parse("https://images.example.test/untouched.jpg"))
    val handler = mockk<BrowseHandler>(relaxUnitFun = true)
    every { handler.handles(any()) } returns true
    coEvery { handler.getChildren(PlayerServiceModern.ARTIST, any(), any(), any(), any()) } returns known
    coEvery { handler.getChildren(PlayerServiceModern.ALBUM, any(), any(), any(), any()) } returns listOf(untouched)
    val tree = browseTree()
    AutoBrowseTree::class.java.getDeclaredField("handlers").apply { isAccessible = true }.set(tree, listOf(handler))
    assertEquals(0, await(first.subscribe(PlayerServiceModern.ARTIST, null)).resultCode)
    assertEquals(0, await(first.subscribe(PlayerServiceModern.ALBUM, null)).resultCode)
    val before = await(first.getChildren(PlayerServiceModern.ARTIST, 0, 20, null)).value.orEmpty()
    val untouchedUri = await(first.getChildren(PlayerServiceModern.ALBUM, 0, 20, null)).value?.single()?.mediaMetadata?.artworkUri
    val browser = session.connectedControllers.single { tree.retainedChildren(PlayerServiceModern.ALBUM, it) != null }
    assertTrue(requireNotNull(before[1].mediaMetadata.artworkData).contentEquals(oldArtworkBytes))
    assertTrue(requireNotNull(before[2].mediaMetadata.artworkData).contentEquals(oldArtworkBytes))

    session.player = SessionArtworkPlayer(session.player)
    player.setMediaItem(known[1])
    player.prepare()
    player.play()
    val oldSessionUri = known[1].mediaMetadata.artworkUri
    pumpUntil { second.isPlaying && second.mediaMetadata.artworkUri == oldSessionUri }
    val queueCalls = player.setCalls.toList()
    val service = Robolectric.buildService(PlayerServiceModern::class.java).get()
    service.session.mediaLibrarySessionCallback.release()
    service.session.mediaSession = session
    service.session.mediaLibrarySessionCallback = callback

    try {
        startArtworkObservation(service)
        childCounts.clear()

        songCover.writeBytes(byteArrayOf(4))
        registeredCover.writeBytes(byteArrayOf(5))
        ImageCacheFactory.refreshArtworkSourcesOrThrow(setOf(remote), profile)
        ArtworkRevisions.invalidateFiles(listOf(songCover, registeredCover))

        pumpUntil { childCounts.isNotEmpty() && second.mediaMetadata.artworkUri != oldSessionUri }
        assertEquals(listOf(PlayerServiceModern.ARTIST to 3), childCounts)
        val after = requireNotNull(tree.retainedChildren(PlayerServiceModern.ARTIST, browser))
        assertEquals(before.map { it.mediaId }, after.map { it.mediaId })
        before.zip(after).forEach { (old, new) ->
            assertNotEquals(old.mediaMetadata.artworkUri, new.mediaMetadata.artworkUri)
        }
        val retainedPage = requireNotNull(await(first.getChildren(PlayerServiceModern.ARTIST, 1, 1, null)).value)
        assertEquals(after[1].mediaMetadata.artworkUri, retainedPage.single().mediaMetadata.artworkUri)
        assertNull(retainedPage.single().mediaMetadata.artworkData)
        assertNull(after[2].mediaMetadata.artworkData)
        assertEquals(after[1].mediaMetadata.artworkUri, second.mediaMetadata.artworkUri)
        assertTrue(second.isPlaying)
        assertEquals(queueCalls, player.setCalls)
        val unchanged = tree.retainedChildren(PlayerServiceModern.ALBUM, browser)?.single()?.mediaMetadata?.artworkUri
        assertEquals(untouchedUri, unchanged)
    } finally {
        service.coroutineScope.cancel()
    }
}

internal fun AutoRealSessionQueueOwnershipTest.suggestedQueues() {
    mockkObject(AutoSuggestedQueueLoader)
    coEvery { AutoSuggestedQueueLoader.load(any(), any(), any(), any()) } returns listOf(
        AutoSuggestedQueueLoader.SuggestedQueue(AutoSessionConstants.ID_SONGS_FAVORITES, "Favorites", null,
            MediaMetadata.MEDIA_TYPE_PLAYLIST, listOf(item("favorite-one"), item("favorite-two"))),
        AutoSuggestedQueueLoader.SuggestedQueue("${AutoSessionConstants.ID_ALBUMS_LIBRARY}/album", "Named album",
            Uri.parse("https://images.example.test/album.jpg"), MediaMetadata.MEDIA_TYPE_ALBUM,
            listOf(item("album-one"), item("album-two")))
    )
    val params = LibraryParams.Builder().setSuggested(true).build()
    val root = requireNotNull(await(first.getLibraryRoot(params)).value)
    assertEquals(AutoSuggestedQueueLoader.ROOT_ID, root.mediaId)
    assertEquals(true, root.mediaMetadata.isBrowsable)
    assertEquals(PlayerServiceModern.ROOT, await(first.getLibraryRoot(null)).value?.mediaId)
    val normalRoots = await(first.getChildren(PlayerServiceModern.ROOT, 0, 20, null)).value.orEmpty()
    assertEquals(listOf(AutoSessionConstants.ID_QUICK_PICKS, PlayerServiceModern.SONG,
        PlayerServiceModern.ARTIST, PlayerServiceModern.ALBUM, PlayerServiceModern.PLAYLIST), normalRoots.map { it.mediaId })
    assertEquals(0, await(first.subscribe(AutoSessionConstants.ID_QUICK_PICKS, null)).resultCode)
    assertEquals(AutoSessionConstants.ID_QUICK_PICKS,
        await(first.getItem(AutoSessionConstants.ID_QUICK_PICKS)).value?.mediaId)
    assertEquals(root.mediaId, await(first.getItem(root.mediaId)).value?.mediaId)
    assertEquals(0, await(first.subscribe(root.mediaId, null)).resultCode)
    val cards = await(first.getChildren(root.mediaId, 0, 10, null)).value.orEmpty()
    assertEquals(listOf("Favorites", "Named album"), cards.map { it.mediaMetadata.title.toString() })
    assertTrue(cards.all { it.mediaMetadata.isPlayable == true && it.mediaMetadata.isBrowsable == false })
    assertTrue(cards.all { AutoMediaIdContract.isScopedAction(it.mediaId) })
    assertEquals("content", cards.last().mediaMetadata.artworkUri?.scheme)
    assertEquals("Named album", await(first.getItem(cards.last().mediaId)).value?.mediaMetadata?.title)
    first.setMediaItem(cards.first())
    pumpUntil { player.setCalls.size == 1 }
    assertEquals(listOf("favorite-one", "favorite-two"), (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId })
    first.setMediaItem(cards.last())
    pumpUntil { player.setCalls.size == 2 }
    assertEquals(listOf("album-one", "album-two"), (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId })
}

internal fun AutoRealSessionQueueOwnershipTest.suggestedQueueEviction() {
    val tree = browseTree()
    AutoBrowseTree::class.java.getDeclaredField("selectionStore").apply { isAccessible = true }
        .set(tree, AutoSelectionStore(maxEntries = 1))
    mockkObject(AutoSuggestedQueueLoader)
    coEvery { AutoSuggestedQueueLoader.load(any(), any(), any(), any()) } returns listOf("first", "second").map {
        AutoSuggestedQueueLoader.SuggestedQueue(AutoSessionConstants.ID_SONGS_FAVORITES, it, null,
            MediaMetadata.MEDIA_TYPE_PLAYLIST, listOf(item(it)))
    }
    val result = await(first.getChildren(AutoSuggestedQueueLoader.ROOT_ID, 0, 10, null))
    assertEquals(0, result.resultCode)
    val card = requireNotNull(result.value).single()
    assertEquals("second", card.mediaMetadata.title)
    first.setMediaItem(card)
    pumpUntil { player.setCalls.size == 1 }
    assertEquals("second", player.currentMediaItem?.mediaId)
}

internal fun AutoRealSessionQueueOwnershipTest.searchCategoryPages() {
    assertEquals(0, await(first.search("query/with slash", null)).resultCode)
    pumpUntil { searchCounts.isNotEmpty() }
    assertEquals(listOf(7), searchCounts)
    val pages = (0..3).flatMap { await(first.getSearchResult("query/with slash", it, 2, null)).value.orEmpty() }
    assertEquals(7, pages.size)
    assertEquals(7, pages.map { it.mediaId }.distinct().size)
    assertEquals(0, await(first.subscribe(pages.last().mediaId, null)).resultCode)
    assertTrue(await(first.getSearchResult("query/with slash", Int.MAX_VALUE, Int.MAX_VALUE, null)).value.orEmpty().isEmpty())
}

internal fun AutoRealSessionQueueOwnershipTest.standardPageCapture() {
    val tree = browseTree()
    val handler = mockk<BrowseHandler>(relaxUnitFun = true)
    every { handler.handles(any()) } returns true
    var rows = (0 until 10).map { item("track-$it") }
    coEvery { handler.getChildren(any(), any(), any(), any(), any()) } answers { rows }
    AutoBrowseTree::class.java.getDeclaredField("handlers").apply { isAccessible = true }.set(tree, listOf(handler))
    val firstPage = await(first.getChildren("album/paging", 0, 3, null)).value.orEmpty()
    val captured = requireNotNull(tree.selectionStore.resolve(firstPage.first().mediaId)).items
    rows = rows.reversed()
    await(first.getChildren("other-navigation", 0, 3, null))
    val secondPage = await(first.getChildren("album/paging", 1, 3, null)).value.orEmpty()
    assertEquals(captured.take(3).map { it.mediaId }, firstPage.map { AutoMediaIdContract.parseSelection(it.mediaId)?.songId })
    assertEquals(captured.drop(3).take(3).map { it.mediaId }, secondPage.map { AutoMediaIdContract.parseSelection(it.mediaId)?.songId })
    assertEquals(AutoMediaIdContract.parseSelection(firstPage.first().mediaId)?.token,
        AutoMediaIdContract.parseSelection(secondPage.first().mediaId)?.token)
    assertEquals(3, tree.selectionStore.resolve(secondPage.first().mediaId)?.startIndex)
    assertTrue(await(first.getChildren("album/paging", Int.MAX_VALUE, Int.MAX_VALUE, null)).value.orEmpty().isEmpty())
    val counts = AutoSessionCallback::class.java.getDeclaredField("browsedParents").apply { isAccessible = true }
    assertEquals(10, (counts.get(callback) as Map<*, *>)["album/paging"])
}

internal fun AutoRealSessionQueueOwnershipTest.independentPageCapture() {
    val tree = browseTree()
    val handler = mockk<BrowseHandler>(relaxUnitFun = true)
    every { handler.handles(any()) } returns true
    var rows = (0 until 10).map { item("track-$it") }
    coEvery { handler.getChildren(any(), any(), any(), any(), any()) } answers { rows }
    AutoBrowseTree::class.java.getDeclaredField("handlers").apply { isAccessible = true }.set(tree, listOf(handler))
    val firstPage = await(first.getChildren("album/paging", 0, 3, null)).value.orEmpty()
    val other = await(MediaBrowser.Builder(context, session.token).buildAsync())
    try {
        rows = rows.reversed()
        await(other.getChildren("album/paging", 0, 3, null))
        assertEquals(0, await(first.search("new search", null)).resultCode)
        val laterPage = await(first.getChildren("album/paging", 1, 3, null)).value.orEmpty()
        assertEquals(listOf("track-3", "track-4", "track-5"),
            laterPage.map { AutoMediaIdContract.parseSelection(it.mediaId)?.songId })
        assertEquals(AutoMediaIdContract.parseSelection(firstPage.first().mediaId)?.token,
            AutoMediaIdContract.parseSelection(laterPage.first().mediaId)?.token)
        val otherPage = await(other.getChildren("album/paging", 1, 3, null)).value.orEmpty()
        assertEquals(listOf("track-6", "track-5", "track-4"),
            otherPage.map { AutoMediaIdContract.parseSelection(it.mediaId)?.songId })
    } finally {
        other.release()
    }
}

internal fun AutoRealSessionQueueOwnershipTest.expiredPageCapture() {
    val tree = browseTree()
    val handler = mockk<BrowseHandler>(relaxUnitFun = true)
    every { handler.handles(any()) } returns true
    coEvery { handler.getChildren(any(), any(), any(), any(), any()) } returns
        (0 until 10).map { item("track-$it") }
    AutoBrowseTree::class.java.getDeclaredField("handlers").apply { isAccessible = true }.set(tree, listOf(handler))
    await(first.getChildren("album/paging", 0, 3, null))
    repeat(tree.selectionStore.maxEntries) { await(first.getChildren("album/refreshed", 0, 3, null)) }
    assertEquals(SessionError.ERROR_BAD_VALUE, await(first.getChildren("album/paging", 1, 3, null)).resultCode)
    assertEquals(0, await(first.getChildren("album/paging", 0, 3, null)).resultCode)
    val next = await(first.getChildren("album/paging", 1, 3, null))
    assertEquals(0, next.resultCode)
    assertEquals(3, tree.selectionStore.resolve(requireNotNull(next.value).first().mediaId)?.startIndex)
}
