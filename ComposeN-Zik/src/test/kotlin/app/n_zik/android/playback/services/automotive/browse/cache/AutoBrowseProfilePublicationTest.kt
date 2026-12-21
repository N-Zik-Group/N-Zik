package app.n_zik.android.playback.services.automotive.browse.cache

import android.app.Application
import android.content.Context
import android.graphics.Color
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.customThemeDark_accentKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.automotive.browse.handlers.BrowseHandler
import app.n_zik.android.playback.services.automotive.models.artwork.ArtworkRevisions
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.search.searchPage
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AutoBrowseProfilePublicationTest {
    private lateinit var context: Context
    private lateinit var tree: AutoBrowseTree
    private lateinit var handler: BrowseHandler
    private val parent = "album/shared-parent"

    @Before
    fun setUp() {
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
        context = RuntimeEnvironment.getApplication()
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns context
        switchProfile("A")
        tree = AutoBrowseTree(context, Database, mockk<MyDownloadHelper>(relaxed = true))
        handler = mockk()
        every { handler.invalidateAccess() } returns Unit
        every { handler.handles(parent) } returns true
        AutoBrowseTree::class.java.getDeclaredField("handlers").apply {
            isAccessible = true
        }.set(tree, listOf(handler))
    }

    @After
    fun tearDown() {
        context.profilePreferences.edit().remove(activeProfileKey).commit()
        unmockkAll()
    }

    @Test
    fun `late publication cannot replace another profile page or a newer generation of the same profile`() {
        coEvery { handler.getChildren(parent, context, Database, any(), null) } answers {
            rows(getActiveProfile(context))
        }
        // The suspend browse API is exercised from a synchronous JUnit test.
        runBlocking {
            val shownA = tree.getChildren(parent, 0, null)
            val generationA = generation()
            assertNotNull(tree.selectionStore.resolve(shownA.first().mediaId))

            switchProfile("B")
            val shownB = tree.getChildren(parent, 0, null)
            assertFalse(tree.publishCached("A", generationA, parent, shownA))
            val pageB = tree.getChildren(AutoMediaIdContract.page(parent, 1), -1, null)
            assertEquals((200 until 205).map { "B title $it" }, pageB.map { it.mediaMetadata.title.toString() })
            assertEquals(List(5) { "B artist" }, pageB.map { it.mediaMetadata.artist.toString() })
            assertNull(tree.selectionStore.resolve(shownA.first().mediaId))
            assertEquals("B-200", tree.selectionStore.resolve(pageB.first().mediaId)?.items?.get(200)?.mediaId)

            switchProfile("A")
            tree.getChildren(parent, 0, null)
            assertTrue(generation() > generationA)
            assertFalse(tree.publishCached("A", generationA, parent, shownA))
            val pageA = tree.getChildren(AutoMediaIdContract.page(parent, 1), -1, null)
            assertEquals((200 until 205).map { "A title $it" }, pageA.map { it.mediaMetadata.title.toString() })
            assertNotNull(tree.selectionStore.resolve(pageA.first().mediaId))
            assertNull(tree.selectionStore.resolve(shownA.first().mediaId))
            assertNull(tree.selectionStore.resolve(shownB.first().mediaId))
        }
        coVerify(exactly = 3) { handler.getChildren(parent, context, Database, any(), null) }
    }

    @Test
    fun `playlist refresh keeps displayed tokens and standard pages while future browse sees new rows`() {
        val playlist = "playlist/42"
        every { handler.handles(playlist) } returns true
        var snapshot = "before"
        coEvery { handler.getChildren(playlist, context, Database, any(), null) } answers { rows(snapshot) }
        // The browse API is suspend while JUnit methods are synchronous.
        runBlocking {
            val firstBrowser = Any()
            val old = tree.getChildren(playlist, 0, null, firstBrowser)
            val oldToken = old.first().mediaId
            snapshot = "after"
            tree.invalidateSavedPlaylistContent()

            assertEquals(old, tree.retainedChildren(playlist, firstBrowser))
            val changed = tree.getChildren(AutoMediaIdContract.page(playlist, 1), -1, null)
            assertEquals("after title 200", changed.first().mediaMetadata.title.toString())
            assertEquals("before-0", tree.selectionStore.resolve(oldToken)?.items?.first()?.mediaId)
        }
    }

    @Test
    fun `an obsolete first page cannot replace a delivered playlist snapshot`() {
        val playlist = "playlist/42"
        val browser = Any()
        every { handler.handles(playlist) } returns true
        coEvery { handler.getChildren(playlist, context, Database, any(), null) } answers { rows("before") }
        // The synchronous JUnit test waits for both suspend browse requests.
        runBlocking {
            val before = tree.getChildren(playlist, 0, null, browser)
            val outdatedRevision = tree.savedPlaylistRevision(playlist)
            val candidate = tree.getChildren(playlist, 0, null, browser, retainVisible = false)
            tree.invalidateSavedPlaylistContent()

            assertNull(tree.publishChildren(playlist, browser, outdatedRevision, candidate) { "published" })
            assertEquals(before, tree.retainedChildren(playlist, browser))
            assertEquals("before-0", tree.selectionStore.resolve(before.first().mediaId)?.items?.first()?.mediaId)
        }
    }

    @Test
    fun `profile change while loading rejects the old capture before publishing any rows`() {
        coEvery { handler.getChildren(parent, context, Database, any(), null) } answers {
            rows("A").also { switchProfile("B") }
        }
        // The suspend browse API is exercised from a synchronous JUnit test.
        runBlocking {
            assertTrue(tree.getChildren(parent, 0, null).isEmpty())
            assertNull(tree.selectionStore.itemsForParent(parent))

            coEvery { handler.getChildren(parent, context, Database, any(), null) } returns rows("B")
            val pageB = tree.getChildren(AutoMediaIdContract.page(parent, 1), -1, null)
            assertEquals((200 until 205).map { "B title $it" }, pageB.map { it.mediaMetadata.title.toString() })
            val selection = requireNotNull(tree.selectionStore.resolve(pageB.first().mediaId))
            assertEquals(200, selection.startIndex)
            assertEquals((0 until 205).map { "B-$it" }, selection.items.map { it.mediaId })
        }
    }

    @Test
    fun `late handler after A B A cannot mutate current captures or legacy parent lookup`() {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var requests = 0
        coEvery { handler.getChildren(parent, context, Database, any(), null) } coAnswers {
            if (requests++ == 0) {
                started.complete(Unit)
                release.await()
                rows("stale-A")
            } else rows(if (getActiveProfile(context) == "A") "fresh-A" else "B")
        }
        // JUnit is synchronous; async lets the real suspend handler outlive two profile switches.
        runBlocking {
            val old = async(start = CoroutineStart.UNDISPATCHED) { tree.getChildren(parent, 0, null) }
            try {
                started.await()
                switchProfile("B")
                tree.getChildren(parent, 0, null)
                switchProfile("A")
                val current = tree.getChildren(parent, 0, null)
                val token = current.first().mediaId
                release.complete(Unit)
                assertTrue(old.await().isEmpty())
                assertEquals("fresh-A-0", tree.selectionStore.itemsForParent(parent)?.first()?.mediaId)
                assertNotNull(tree.selectionStore.resolve(token))
                val cached = tree.getChildren(AutoMediaIdContract.page(parent, 0), -1, null)
                assertEquals("fresh-A title 0", cached.first().mediaMetadata.title.toString())
            } finally {
                release.complete(Unit)
                old.cancel()
            }
        }
    }
    @Test
    fun `new search reset rejects late same query without replacing fresh capture or cache`() {
        tree = AutoBrowseTree(context, Database, mockk<MyDownloadHelper>(relaxed = true))
        mockkStatic("app.n_zik.innertube.requests.search.SearchPageKt")
        val searchParent = "${AutoSessionConstants.ID_SEARCH_SONGS}/same/query"
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var requests = 0
        fun response(id: String): Result<Innertube.ItemsPage<Innertube.Item>?>? {
            val song = Innertube.SongItem(
                info = Innertube.Info(name = id, endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id)),
                authors = emptyList(), album = null, durationText = "3:00", thumbnail = null,
            )
            // Nullable inline Result suspend APIs use the same boxing fixture as the handler tests.
            @Suppress("UNCHECKED_CAST")
            return Result.success(Result.success(Innertube.ItemsPage<Innertube.Item>(listOf(song), null)))
                as Result<Innertube.ItemsPage<Innertube.Item>?>?
        }
        coEvery { Innertube.searchPage<Innertube.Item>("same/query", Innertube.SearchFilter.Song.value, any()) } coAnswers {
            if (requests++ == 0) {
                started.complete(Unit)
                release.await()
                response("stale-song")
            } else response("fresh-song")
        }
        // JUnit is synchronous; suspend the real provider boundary while a second search publishes.
        runBlocking {
            val old = async(start = CoroutineStart.UNDISPATCHED) { tree.getChildren(searchParent, 0, null) }
            try {
                started.await()
                val retained = tree.selectionStore.capture(parent, rows("retained")).first().mediaId
                tree.clearCache()
                assertNotNull(tree.selectionStore.resolve(retained))
                val current = tree.getChildren(searchParent, 0, null)
                val token = current.single().mediaId
                assertEquals("fresh-song", tree.selectionStore.itemsForParent(searchParent)?.single()?.mediaId)
                release.complete(Unit)
                assertTrue(old.await().isEmpty())
                assertEquals("fresh-song", tree.selectionStore.itemsForParent(searchParent)?.single()?.mediaId)
                assertNotNull(tree.selectionStore.resolve(token))
                assertNotNull(tree.selectionStore.resolve(retained))
                val cached = tree.getChildren(AutoMediaIdContract.page(searchParent, 0), -1, null)
                assertEquals(listOf(token), cached.map { it.mediaId })
                assertEquals("fresh-song", cached.single().mediaMetadata.title.toString())
            } finally {
                release.complete(Unit)
                old.cancel()
            }
        }
        coVerify(exactly = 2) {
            Innertube.searchPage<Innertube.Item>("same/query", Innertube.SearchFilter.Song.value, any())
        }
    }

    @Test
    fun `search login changes reject retained and in flight search pages while keeping other pages`() {
        val searchParent = "${AutoSessionConstants.ID_SEARCH_ALBUMS}/query"
        val continuationParent = AutoMediaIdContract.searchContinuation("token")
        val browser = Any()
        val previousMode = Innertube.useLoginForSearch
        val searchRows = rows("search")
        val albumRows = rows("album")
        coEvery { handler.getChildren(parent, context, Database, any(), null) } returns emptyList()
        // Initialize the tree through the suspend API before changing login mode.
        runBlocking { tree.getChildren(parent, 0, null) }
        try {
            val searchOwner = tree.searchOwnerForParent(searchParent)
            assertNotNull(searchOwner)
            for (id in listOf(searchParent, continuationParent)) {
                assertNotNull(tree.publishChildren(id, browser, null, searchRows) { Unit })
                assertEquals(searchRows, tree.retainedChildren(id, browser))
            }
            assertNotNull(tree.publishChildren(parent, browser, null, albumRows) { Unit })

            Innertube.useLoginForSearch = !previousMode

            for (id in listOf(searchParent, continuationParent)) {
                assertNull(tree.retainedChildren(id, browser))
                assertNull(tree.publishChildren(id, browser, null, searchRows, searchOwner) { true })
            }
            tree.invalidateSearch()
            assertEquals(albumRows, tree.retainedChildren(parent, browser))
        } finally {
            Innertube.useLoginForSearch = previousMode
        }
    }

    @Test
    fun `offline browsable artist album and playlist art never exposes a direct network URI`() {
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns false
        tree = AutoBrowseTree(context, Database, MyDownloadHelper)
        AutoBrowseTree::class.java.getDeclaredField("handlers").apply { isAccessible = true }.set(tree, listOf(handler))
        val sources = listOf("https://images.example.test/artist=w1200-h1200", "https://images.example.test/album=w1200-h1200",
            "https://i.ytimg.com/pl_c/example/cover.jpg")
        coEvery { handler.getChildren(parent, context, Database, any(), null) } returns sources.mapIndexed { index, source ->
            MediaItem.Builder().setMediaId("container-$index").setMediaMetadata(MediaMetadata.Builder()
                .setIsBrowsable(true).setIsPlayable(false).setArtworkUri(Uri.parse(source)).build()).build()
        }
        // JUnit is synchronous; exercise the real suspend tree publication boundary.
        runBlocking {
            val published = tree.getChildren(parent, -1, null)
            assertEquals(sources.size, published.size)
            published.forEachIndexed { index, item ->
                val uri = requireNotNull(item.mediaMetadata.artworkUri)
                assertEquals("content", uri.scheme)
                assertEquals(ArtworkContentProvider.AUTHORITY, uri.authority)
                assertEquals(sources[index], ArtworkContentProvider.remoteSource(uri, "A")?.first)
            }
        }
    }

    // JUnit is synchronous; bridge the actual tree publication and lookup methods.
    @Test fun `emitted continuation and page folders retain navigation history but not profile or access ownership`() = runBlocking {
        val continuation = MediaItem.Builder().setMediaId(AutoMediaIdContract.searchContinuation("token"))
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Next").setIsBrowsable(true).setIsPlayable(false).build()).build()
        coEvery { handler.getChildren(parent, context, Database, any(), null) } returns rows("A") + continuation
        val shown = tree.getChildren(parent, -1, null)
        tree.retainFolders(shown, "A")
        val page = shown.first()
        assertNotNull(tree.folder(page.mediaId, null))
        assertEquals("Next", tree.folder(continuation.mediaId, null)?.mediaMetadata?.title)
        tree.clearCache()
        assertNotNull(tree.folder(page.mediaId, null))
        assertNull(tree.folder(continuation.mediaId, null))
        tree.invalidateAccess()
        assertNull(tree.folder(page.mediaId, null))
        tree.retainFolders(tree.getChildren(parent, -1, null), "A")
        switchProfile("B")
        assertNull(tree.folder(continuation.mediaId, null))
        assertNull(tree.retainedChildren(parent))
        assertNull(tree.folder("album/unseen", null))
    }

    // JUnit is synchronous; exercise artwork invalidation through the actual tree methods.
    @Test fun `artwork refresh updates retained folders and pages without replacing their rows`() = runBlocking {
        val folder = MediaItem.Builder().setMediaId("album/artwork-folder").setMediaMetadata(
            MediaMetadata.Builder().setIsBrowsable(true).setIsPlayable(false)
                .setArtworkUri(Uri.parse("https://images.example.test/cover.jpg")).build()
        ).build()
        coEvery { handler.getChildren(parent, context, Database, any(), null) } returns listOf(folder)
        val shown = tree.getChildren(parent, -1, null)
        tree.retainFolders(shown, "A")
        val previous = requireNotNull(tree.folder(folder.mediaId, null)).mediaMetadata.artworkUri
        ArtworkRevisions.invalidate()
        tree.refreshArtwork()
        val updated = requireNotNull(tree.folder(folder.mediaId, null))
        assertNotEquals(previous, updated.mediaMetadata.artworkUri)
        assertEquals("https://images.example.test/cover.jpg",
            ArtworkContentProvider.remoteSource(requireNotNull(updated.mediaMetadata.artworkUri), "A")?.first)
        assertEquals(listOf(updated), tree.retainedChildren(parent))
        tree.releaseBrowser(Unit)
        assertNull(tree.retainedChildren(parent))
    }

    // JUnit waits for both suspend folder and page lookups.
    @Test fun `theme change refreshes direct folders even after their page is released`() = runBlocking {
        val folder = MediaItem.Builder().setMediaId("album/themed").setMediaMetadata(
            MediaMetadata.Builder().setIsBrowsable(true).setIsPlayable(false).build()
        ).build()
        coEvery { handler.getChildren(parent, context, Database, any(), null) } returns listOf(folder)
        fun accent(color: Int) {
            context.preferences.edit().putEnum(colorPaletteNameKey, ColorPaletteName.Customized)
                .putInt(customThemeDark_accentKey, color).apply()
        }
        accent(Color.RED)
        val shown = tree.getChildren(parent, -1, null)
        tree.retainFolders(shown, "A")
        assertTrue(tree.refreshChangedArtwork().isEmpty())
        accent(Color.BLUE)
        assertEquals(parent, tree.refreshChangedArtwork().single().parentId)
        val updated = requireNotNull(tree.folder(folder.mediaId, null))
        assertNotEquals(shown.single().mediaMetadata.artworkUri, updated.mediaMetadata.artworkUri)
        assertEquals(listOf(updated), tree.retainedChildren(parent))
        tree.releaseBrowser(Unit)
        accent(Color.RED)
        assertTrue(tree.refreshChangedArtwork().isEmpty())
        assertEquals(shown.single(), tree.folder(folder.mediaId, null))
    }

    private fun switchProfile(profile: String) {
        check(context.profilePreferences.edit().putString(activeProfileKey, profile).commit())
    }

    private fun generation(): Long = AutoBrowseTree::class.java.getDeclaredField("profileGeneration").run {
        isAccessible = true
        getLong(tree)
    }

    private fun rows(profile: String): List<MediaItem> = (0 until 205).map { index ->
        MediaItem.Builder()
            .setMediaId("$parent/$profile-$index")
            .setUri("https://example.test/$profile/$index")
            .setCustomCacheKey("$profile-$index")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle("$profile title $index")
                    .setArtist("$profile artist")
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .build()
            )
            .build()
    }
}
