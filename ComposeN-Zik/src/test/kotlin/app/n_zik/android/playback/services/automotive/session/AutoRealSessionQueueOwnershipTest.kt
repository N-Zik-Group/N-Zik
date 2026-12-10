package app.n_zik.android.playback.services.automotive.session

import android.app.Application
import android.content.Context
import android.os.Looper
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.SessionCommand
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import app.n_zik.android.models.Song
import app.n_zik.android.models.QueuedMediaItem
import app.n_zik.android.utils.persistentQueueKey
import app.n_zik.android.utils.fadeInEffect
import app.n_zik.android.utils.preferences
import app.n_zik.android.listentogether.ListenTogetherGuestGuardPlayer
import app.n_zik.android.listentogether.listenTogetherGuestLock
import app.n_zik.android.appContext
import app.n_zik.android.core.database.SongTable
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.QueuedMediaItemTable
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.playback.services.automotive.models.AutoAccessPolicy
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.pauseWithFade
import com.google.common.util.concurrent.ListenableFuture
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.io.File
import java.io.IOException
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.searchPage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import app.n_zik.android.playback.services.automotive.session.AutoRealSessionTestDoubles.ObservedCallback
import app.n_zik.android.playback.services.automotive.session.AutoRealSessionTestDoubles.RecordingPlayer

/** Real modern MediaController/MediaSession queue-application regressions. No audible or legacy transport claim. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class AutoRealSessionQueueOwnershipTest {
    internal lateinit var context: Context
        private set
    internal lateinit var callback: AutoSessionCallback
        private set
    internal lateinit var session: MediaLibrarySession
        private set
    internal lateinit var player: RecordingPlayer
        private set
    internal lateinit var first: MediaBrowser
        private set
    internal lateinit var second: MediaController
        private set
    private lateinit var transport: MediaController
    private lateinit var sharedGuard: ListenTogetherGuestGuardPlayer
    private var guardClock = 1000L
    private lateinit var observed: ObservedCallback
    internal val gate = CompletableDeferred<Unit>()
    private val entered = CountDownLatch(1)
    private val sourceFinished = CountDownLatch(1)
    private var gatedId = "explicit"
    private var failGatedSelection = false
    internal val searchCounts = mutableListOf<Int>()
    internal val childCounts = mutableListOf<Pair<String, Int>>()

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        listenTogetherGuestLock.value = false
        mockkStatic("app.n_zik.android.GlobalVarsKt")
        every { appContext() } returns context
        context.preferences.edit().clear().putBoolean(persistentQueueKey, true).commit()
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
        mockkObject(Database)
        val queue = mockk<QueuedMediaItemTable>()
        every { Database.queueTable } returns queue
        coEvery { Database.readSavedQueue() } returns listOf(QueuedMediaItem(mediaItem = item("saved"), position = 456L))
        mockkConstructor(AutoAccessPolicy::class)
        coEvery { anyConstructed<AutoAccessPolicy>().eligible(any(), any()) } coAnswers {
            val items = firstArg<List<MediaItem>>()
            if (items.firstOrNull()?.mediaId == gatedId) {
                entered.countDown()
                try { withContext(NonCancellable) { gate.await() } } finally { sourceFinished.countDown() }
                if (failGatedSelection) throw IllegalStateException("selection eligibility failed")
            }
            items.withIndex().toList()
        }
        callback = AutoSessionCallback(context, Database, mockk<MyDownloadHelper>(relaxed = true))
        observed = ObservedCallback(callback)
        player = RecordingPlayer()
        session = MediaLibrarySession.Builder(context, guardedSessionPlayer(), observed).build()
        val firstFuture = MediaBrowser.Builder(context, session.token).setListener(object : MediaBrowser.Listener {
            override fun onSearchResultChanged(browser: MediaBrowser, query: String, itemCount: Int, params: LibraryParams?) {
                searchCounts += itemCount
            }
            override fun onChildrenChanged(browser: MediaBrowser, parentId: String, itemCount: Int, params: LibraryParams?) {
                childCounts += parentId to itemCount
            }
        }).buildAsync()
        val secondFuture = MediaController.Builder(context, session.token).buildAsync()
        val transportFuture = MediaController.Builder(context, session.token).buildAsync()
        pumpUntil { firstFuture.isDone && secondFuture.isDone && transportFuture.isDone }
        transport = transportFuture.get(1, TimeUnit.SECONDS)
        first = firstFuture.get(1, TimeUnit.SECONDS)
        second = secondFuture.get(1, TimeUnit.SECONDS)
        assertTrue(first.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS))
        assertTrue(second.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
    }

    @After
    fun tearDown() {
        gate.complete(Unit)
        listenTogetherGuestLock.value = false
        if (::first.isInitialized) first.release()
        if (::second.isInitialized) second.release()
        if (::transport.isInitialized) transport.release()
        if (::session.isInitialized) session.release()
        if (::callback.isInitialized) callback.release()
        if (::player.isInitialized) player.release()
        shadowOf(Looper.getMainLooper()).idle()
        if (::context.isInitialized) context.preferences.edit().clear().commit()
        unmockkAll()
    }

    @Test
    fun `real browser retains library and transport commands while access changes`() {
        val browseCommands = listOf(
            SessionCommand.COMMAND_CODE_LIBRARY_GET_LIBRARY_ROOT,
            SessionCommand.COMMAND_CODE_LIBRARY_GET_CHILDREN,
            SessionCommand.COMMAND_CODE_LIBRARY_GET_ITEM,
            SessionCommand.COMMAND_CODE_LIBRARY_SUBSCRIBE,
            SessionCommand.COMMAND_CODE_LIBRARY_UNSUBSCRIBE,
        )
        browseCommands.forEach { assertTrue(first.availableSessionCommands.contains(it)) }
        assertTrue(first.availableSessionCommands.contains(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH))
        assertTrue(first.availableSessionCommands.contains(SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT))
        assertTrue(first.availableSessionCommands.contains(AutoSessionConstants.CommandToggleLike))
        assertTrue(first.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS))
        assertTrue(first.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
        val root = first.getLibraryRoot(null)
        pumpUntil { root.isDone }
        assertEquals(PlayerServiceModern.ROOT, root.get(1, TimeUnit.SECONDS).value?.mediaId)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns false
        callback.invalidateAccess(session)
        pumpUntil { !first.availableSessionCommands.contains(AutoSessionConstants.CommandSearch) }
        browseCommands.forEach { assertTrue(first.availableSessionCommands.contains(it)) }
        assertFalse(first.availableSessionCommands.contains(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH))
        assertFalse(first.availableSessionCommands.contains(SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT))
        assertFalse(first.availableSessionCommands.contains(AutoSessionConstants.CommandStartRadio))
        assertFalse(first.availableSessionCommands.contains(AutoSessionConstants.CommandToggleDownload))
        assertTrue(first.availableSessionCommands.contains(AutoSessionConstants.CommandToggleLike))
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
        callback.invalidateAccess(session)
        pumpUntil { first.availableSessionCommands.contains(AutoSessionConstants.CommandSearch) }
        assertTrue(first.availableSessionCommands.contains(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH))
        listenTogetherGuestLock.value = true
        sharedGuard.announceAvailableCommandsChanged()
        pumpUntil { !first.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) }
        assertFalse(first.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
        assertTrue(first.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
    }

    @Test fun `real browser subscribes root and emitted folders receives refresh and rejects unknown or playable parents`() =
        subscriptionRefresh()

    @Test fun `service observes artwork revisions for the active controller and affected browser subscription`() =
        serviceArtworkRevision()

    @Test fun `suggested root publishes named queues with independent playback and preserves normal browsing`() =
        suggestedQueues()

    @Test fun `suggested root omits actions evicted while capturing other suggestions`() = suggestedQueueEviction()

    @Test fun `real browser search announces seven folders and pages through all categories`() = searchCategoryPages()

    @Test fun `real browser standard pages reuse scoped rows and report full visible count`() = standardPageCapture()

    @Test fun `search and another browser cannot replace an existing standard page capture`() = independentPageCapture()

    @Test fun `later standard page rejects expired selections until the browser reloads`() = expiredPageCapture()

    @Test fun `failed voice provider leaves the existing real session queue intact`() {
        val current = browseTree().selectionStore.capture("album/current", listOf(item("playing"))).single()
        first.setMediaItem(current)
        pumpUntil { player.setCalls.size == 1 }
        val songs = mockk<SongTable>()
        every { Database.songTable } returns songs
        every { songs.findAllTitleArtistContains("failed voice") } returns flowOf(emptyList())
        mockkStatic("app.n_zik.innertube.requests.SearchPageKt")
        coEvery { Innertube.searchPage<Innertube.SongItem>("failed voice", Innertube.SearchFilter.Song.value, any()) } throws IOException("provider unavailable")
        observed.selection = null
        first.setMediaItem(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder()
            .setSearchQuery("failed voice").build()).build())
        pumpUntil { observed.selection?.isDone == true }
        assertThrows(ExecutionException::class.java) { requireNotNull(observed.selection).get() }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("playing", player.currentMediaItem?.mediaId)
        assertEquals(1, player.setCalls.size)
    }

    @Test fun `real browser resolves selected voice and youtube request metadata to canonical queue`() {
        val songs = mockk<SongTable>()
        every { Database.songTable } returns songs
        every { songs.findAllTitleArtistContains("voice query") } returns flowOf(listOf(Song(id = "abcdefghijk", title = "Matched song", durationText = "3:00", thumbnailUrl = null)))
        every { songs.findById("abcdefghijk") } returns flowOf(Song(id = "abcdefghijk", title = "Matched song", durationText = "3:00", thumbnailUrl = null))
        val voice = MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("voice query").build()).build()
        first.setMediaItems(listOf(item("ignored"), voice), 1, 123L)
        pumpUntil { player.setCalls.size == 1 }
        assertEquals("abcdefghijk", player.currentMediaItem?.mediaId)
        assertEquals("Matched song", player.currentMediaItem?.mediaMetadata?.title)
        val link = MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder()
            .setMediaUri(Uri.parse("https://youtu.be/abcdefghijk")).build()).build()
        first.setMediaItem(link)
        pumpUntil { player.setCalls.size == 2 }
        assertEquals("abcdefghijk", player.currentMediaItem?.localConfiguration?.customCacheKey)
        assertEquals("abcdefghijk", player.currentMediaItem?.localConfiguration?.uri.toString())
    }

    @Test fun `superseded metadata source cannot replace newer real browser queue`() {
        val songs = mockk<SongTable>()
        every { Database.songTable } returns songs
        every { songs.findAllTitleArtistContains("slow voice") } returns flow {
            entered.countDown()
            withContext(NonCancellable) { gate.await() }
            sourceFinished.countDown()
            emit(listOf(Song.makePlaceholder("old-result")))
        }
        val voice = MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("slow voice").build()).build()
        first.setMediaItem(voice)
        pumpUntil { entered.count == 0L }
        val oldSelection = requireNotNull(observed.selection)
        val replacement = browseTree().selectionStore.capture("album/new", listOf(item("replacement"))).single()
        second.setMediaItem(replacement)
        pumpUntil { player.setCalls.size == 1 }
        assertTrue(oldSelection.isCancelled)
        gate.complete(Unit)
        assertTrue(sourceFinished.await(15, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("replacement", player.currentMediaItem?.mediaId)
        assertEquals(1, player.setCalls.size)
    }

    @Test fun `access invalidation during stored duration lookup cannot publish its queue`() =
        assertDurationLookupOwnership(invalidateAccess = true)

    @Test fun `newer selection supersedes an in flight stored duration lookup`() =
        assertDurationLookupOwnership(invalidateAccess = false)

    private fun assertDurationLookupOwnership(invalidateAccess: Boolean) {
        val songs = mockk<SongTable>()
        every { Database.songTable } returns songs
        val lookupEntered = CountDownLatch(1)
        val lookupRelease = CountDownLatch(1)
        val lookupFinished = CountDownLatch(1)
        coEvery { songs.findByIdsDirect(listOf("duration-pending")) } coAnswers {
            lookupEntered.countDown()
            try {
                assertTrue(lookupRelease.await(15, TimeUnit.SECONDS))
                listOf(Song("duration-pending", "Pending", durationText = "3:35", thumbnailUrl = null))
            } finally {
                lookupFinished.countDown()
            }
        }
        val stale = browseTree().selectionStore.capture("album/duration", listOf(item("duration-pending"))).single()
        try {
            first.setMediaItem(stale)
            pumpUntil { lookupEntered.count == 0L }
            val oldSelection = requireNotNull(observed.selection)
            if (invalidateAccess) callback.invalidateAccess(session) else {
                val known = item("replacement-duration").buildUpon().setMediaMetadata(
                    item("replacement-duration").mediaMetadata.buildUpon().setDurationMs(180_000L).build()).build()
                second.setMediaItem(browseTree().selectionStore.capture("album/new", listOf(known)).single())
                pumpUntil { player.setCalls.size == 1 }
            }
            assertTrue(oldSelection.isCancelled)
            lookupRelease.countDown()
            assertTrue(lookupFinished.await(15, TimeUnit.SECONDS))
            shadowOf(Looper.getMainLooper()).idle()
            if (invalidateAccess) assertTrue(player.setCalls.isEmpty()) else {
                assertEquals("replacement-duration", player.currentMediaItem?.mediaId)
                assertEquals(1, player.setCalls.size)
            }
        } finally {
            lookupRelease.countDown()
        }
    }

    @Test fun `access invalidation cancels pending request metadata before real queue publication`() {
        val songs = mockk<SongTable>()
        every { Database.songTable } returns songs
        every { songs.findAllTitleArtistContains("slow voice") } returns flow {
            entered.countDown()
            withContext(NonCancellable) { gate.await() }
            sourceFinished.countDown()
            emit(listOf(Song.makePlaceholder("old-result")))
        }
        val voice = MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("slow voice").build()).build()
        first.setMediaItem(voice)
        pumpUntil { entered.count == 0L }
        val oldSelection = requireNotNull(observed.selection)
        callback.invalidatePublication()
        gate.complete(Unit)
        assertTrue(sourceFinished.await(15, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(oldSelection.isCancelled)
        assertTrue(player.setCalls.isEmpty())
    }

    internal fun browseTree(): AutoBrowseTree = AutoSessionCallback::class.java.getDeclaredField("autoBrowseTree").run {
        isAccessible = true
        get(callback) as AutoBrowseTree
    }

    internal fun <T> await(future: ListenableFuture<T>): T {
        pumpUntil { future.isDone }
        return future.get(1, TimeUnit.SECONDS)
    }

    @Test
    fun `completed selection owns queue until real cross controller application`() {
        first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
        pumpUntil { entered.count == 0L }
        val selection = requireNotNull(observed.selection)
        assertFalse(selection.isDone)
        // Modern controllers queue a real flush message at the end of their transaction.
        // Queue that message before DATA completion posts the queue-application runnable.
        second.play()
        assertTrue(observed.resumptions.isEmpty())
        gate.complete(Unit)
        selection.get(15, TimeUnit.SECONDS)
        assertEquals(0, player.mediaItemCount)
        pumpUntil { observed.resumptions.isNotEmpty() && player.playWhenReady }
        assertEquals(listOf("[explicit] index=0 position=999"), player.setCalls)
        assertEquals("explicit", player.currentMediaItem?.mediaId)
        assertEquals(999L, player.currentPosition)
        assertSame(observed.selection, observed.resumptions.single())
        report("completed-before-application", "selectionDoneBeforePumping=true")
    }

    @Test
    fun `pending selection shared by real consumers applies once and plays`() {
        first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
        pumpUntil { entered.count == 0L }
        var startupRestoreRan = false
        callback.restoreStartupQueueIfUnowned { startupRestoreRan = true }
        assertFalse(startupRestoreRan)
        second.play()
        pumpUntil { observed.resumptions.isNotEmpty() }
        assertSame(observed.selection, observed.resumptions.single())
        assertFalse(requireNotNull(observed.selection).isDone)
        gate.complete(Unit)
        pumpUntil { player.setCalls.isNotEmpty() && player.playWhenReady }
        assertEquals(listOf("[explicit] index=0 position=999"), player.setCalls)
        report("shared-future", "sameFuture=true")
    }

    @Test
    fun `invalidated resumption cannot prepare or play intervening paused queue`() {
        gatedId = "saved"
        second.play()
        pumpUntil { entered.count == 0L && observed.resumptions.isNotEmpty() }
        val resume = observed.resumptions.single()
        assertFalse(resume.isDone)
        player.setMediaItems(listOf(item("intervening")), 0, 321L)
        assertFalse(player.playWhenReady)
        callback.invalidatePublication()
        assertTrue(resume.isCancelled)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(player.playWhenReady)
        assertFalse(player.trace.contains("prepare"))
        gate.complete(Unit)
        assertTrue(sourceFinished.await(15, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("[intervening] index=0 position=321"), player.setCalls)
        second.play()
        pumpUntil { player.playWhenReady }
        assertEquals(321L, player.currentPosition)
        report("invalidation-fallback", "resumptionCancelled=true; interveningQueueInitiallyPaused=true")
    }

    @Test
    fun `completed data invalidated before application cannot replace queue and later choice still applies`() {
        first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
        pumpUntil { entered.count == 0L }
        gate.complete(Unit)
        requireNotNull(observed.selection).get(15, TimeUnit.SECONDS)
        assertTrue(player.setCalls.isEmpty())
        callback.invalidatePublication()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(player.setCalls.isEmpty())
        first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
        pumpUntil { player.setCalls.size == 1 }
        second.play()
        pumpUntil { player.playWhenReady }
        assertEquals("explicit", player.currentMediaItem?.mediaId)
    }

    @Test
    fun `identical deliberate selections apply twice across player facade recreation`() {
        gate.complete(Unit)
        first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
        pumpUntil { player.setCalls.size == 1 }
        // Service crossfade replaces the player facade while retaining this callback owner.
        session.player = guardedSessionPlayer()
        first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
        pumpUntil { player.setCalls.size == 2 }
        assertEquals(listOf("[explicit] index=0 position=999", "[explicit] index=0 position=999"), player.setCalls)
        second.play()
        pumpUntil { player.playWhenReady }
    }

    @Test
    fun `raw phone playlist retires pending saved resume without policy invalidation`() {
        gatedId = "saved"
        second.play()
        pumpUntil { entered.count == 0L && observed.resumptions.isNotEmpty() }
        player.setMediaItems(listOf(item("phone")), 0, 222L)
        gate.complete(Unit)
        assertTrue(sourceFinished.await(15, TimeUnit.SECONDS))
        requireNotNull(observed.resumptions.single()).get(15, TimeUnit.SECONDS)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("[phone] index=0 position=222"), player.setCalls)
        assertFalse(player.playWhenReady)
        assertFalse(player.trace.contains("prepare"))
        second.play()
        pumpUntil { player.playWhenReady }
        assertEquals("phone", player.currentMediaItem?.mediaId)
    }

    @Test
    fun `old upstream timeline after facade rebind cannot retire new pending choice`() {
        val previousPlayer = player
        player = RecordingPlayer()
        session.player = guardedSessionPlayer()
        try {
            first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
            pumpUntil { entered.count == 0L }
            previousPlayer.setMediaItems(listOf(item("old-upstream")), 0, 11L)
            gate.complete(Unit)
            pumpUntil { player.setCalls.size == 1 }
            assertEquals("explicit", player.currentMediaItem?.mediaId)
            second.play()
            pumpUntil { player.playWhenReady }
        } finally {
            previousPlayer.release()
        }
    }

    @Test fun `failed real explicit selection releases deferred phone startup`() {
        failGatedSelection = true
        first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
        pumpUntil { entered.count == 0L }
        var restored = false
        callback.restoreStartupQueueIfUnowned { restored = true }
        assertFalse(restored)
        gate.complete(Unit)
        pumpUntil { restored }
    }

    @Test fun `failed real explicit selection permits next Play to recover saved history`() {
        failGatedSelection = true
        first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
        pumpUntil { entered.count == 0L }
        gate.complete(Unit)
        assertThrows(ExecutionException::class.java) {
            requireNotNull(observed.selection).get(15, TimeUnit.SECONDS)
        }
        assertFalse(requireNotNull(observed.selection).isCancelled)
        second.play()
        pumpUntil { player.playWhenReady && player.setCalls.isNotEmpty() }
        assertEquals(listOf("[saved] index=0 position=456"), player.setCalls)
        assertEquals("saved", player.currentMediaItem?.mediaId)
    }

    @Test fun `Pause during saved resumption retains saved queue without late playback`() =
        assertLatestTransport(stop = false, explicit = false)

    @Test fun `Stop during saved resumption retains saved queue without late playback`() =
        assertLatestTransport(stop = true, explicit = false)

    @Test fun `Pause during explicit selection and Play retains chosen queue without saved fallback`() =
        assertLatestTransport(stop = false, explicit = true)

    @Test fun `Stop during explicit selection and Play retains chosen queue without saved fallback`() =
        assertLatestTransport(stop = true, explicit = true)

    private fun assertLatestTransport(stop: Boolean, explicit: Boolean) {
        gatedId = if (explicit) "explicit" else "saved"
        if (explicit) {
            first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
            pumpUntil { entered.count == 0L }
        }
        second.play()
        pumpUntil { entered.count == 0L && observed.resumptions.isNotEmpty() }
        val resume = observed.resumptions.single()
        if (explicit) assertSame(observed.selection, resume)
        assertTrue(transport.isCommandAvailable(if (stop) Player.COMMAND_STOP else Player.COMMAND_PLAY_PAUSE))
        // A separate controller delivers the newer transport command while Play awaits data.
        if (stop) transport.stop() else transport.pause()
        pumpUntil { if (stop) "stop" in player.trace else player.trace.any { it.startsWith("play(false)") } }
        gate.complete(Unit)
        resume.get(15, TimeUnit.SECONDS)
        pumpUntil { player.setCalls.size == 1 }
        assertFalse(player.playWhenReady)
        assertFalse("Old completion must not prepare after Pause/Stop", "prepare" in player.trace)
        assertEquals(if (explicit) "explicit" else "saved", player.currentMediaItem?.mediaId)
        assertEquals(if (explicit) 999L else 456L, player.currentPosition)
        // Policy invalidation after the data was chosen cannot revive the old Play fallback.
        callback.invalidatePublication()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(player.playWhenReady)
        second.play()
        pumpUntil { player.playWhenReady }
        assertEquals(1, player.setCalls.size)
        assertEquals(if (explicit) "explicit" else "saved", player.currentMediaItem?.mediaId)
        assertEquals(if (explicit) 999L else 456L, player.currentPosition)
    }

    @Test fun `new Play after Pause before explicit completion reuses chosen queue and plays`() {
        first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
        pumpUntil { entered.count == 0L }
        second.play()
        pumpUntil { observed.resumptions.size == 1 }
        transport.pause()
        pumpUntil { player.trace.any { it.startsWith("play(false)") } }
        transport.play()
        pumpUntil { observed.resumptions.size == 2 }
        assertSame(observed.selection, observed.resumptions.last())
        gate.complete(Unit)
        pumpUntil { player.playWhenReady && player.setCalls.size == 1 }
        assertEquals("explicit", player.currentMediaItem?.mediaId)
        assertEquals(999L, player.currentPosition)
    }

    @Test fun `shared phone Pause on empty paused player suppresses late saved resumption`() =
        assertSharedTransport(stop = false, explicit = false)

    @Test fun `phone graceful Pause without fade suppresses pending saved resumption and graceful Play prepares`() =
        assertGracefulPauseDuringResumption(duration = 0L)

    @Test fun `phone graceful Pause with fade configured suppresses pending saved resumption and graceful Play prepares`() =
        assertGracefulPauseDuringResumption(duration = 500L)

    private fun assertGracefulPauseDuringResumption(duration: Long) {
        gatedId = "saved"
        second.play()
        pumpUntil { entered.count == 0L && observed.resumptions.isNotEmpty() }
        assertEquals(0, player.mediaItemCount)
        assertEquals(Player.STATE_IDLE, player.playbackState)
        assertFalse(player.isPlaying)
        assertFalse(player.playWhenReady)
        // Same modern adapter as Binder.gracefulPause, including the legacy no-audio branch.
        sharedGuard.pauseWithFade(duration)
        gate.complete(Unit)
        observed.resumptions.single().get(15, TimeUnit.SECONDS)
        pumpUntil { player.setCalls.size == 1 }
        assertEquals(listOf("[saved] index=0 position=456"), player.setCalls)
        assertFalse(player.playWhenReady)
        assertFalse("Late resumption must not prepare", "prepare" in player.trace)
        // Binder.gracefulPlay uses this actual helper; merely setting playWhenReady would
        // leave the queued player IDLE and would not prove a usable later phone Play.
        sharedGuard.fadeInEffect(duration)
        assertTrue(player.playWhenReady)
        assertEquals(Player.STATE_READY, player.playbackState)
        assertEquals(1, player.trace.count { it == "prepare" })
        assertEquals(1, player.setCalls.size)
        assertEquals("saved", player.currentMediaItem?.mediaId)
        assertEquals(456L, player.currentPosition)
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
    }

    @Test fun `shared phone Stop preserves explicit queue without late playback`() =
        assertSharedTransport(stop = true, explicit = true)

    @Test fun `shared readiness false preserves explicit queue without late playback`() =
        assertSharedTransport(stop = false, explicit = true, readiness = true)

    private fun assertSharedTransport(stop: Boolean, explicit: Boolean, readiness: Boolean = false) {
        gatedId = if (explicit) "explicit" else "saved"
        if (explicit) {
            first.setMediaItems(listOf(capturedExplicit()), 0, 999L)
            pumpUntil { entered.count == 0L }
        }
        second.play()
        pumpUntil { entered.count == 0L && observed.resumptions.isNotEmpty() }
        assertEquals(0, player.mediaItemCount)
        assertFalse(player.playWhenReady)
        // Exactly the guard exposed by Binder.player and used by the noisy-audio receiver.
        // SimpleBasePlayer may no-op an already-paused empty queue; intent must still count.
        if (stop) sharedGuard.stop() else if (readiness) sharedGuard.playWhenReady = false else sharedGuard.pause()
        gate.complete(Unit)
        observed.resumptions.single().get(15, TimeUnit.SECONDS)
        pumpUntil { player.setCalls.size == 1 }
        assertFalse(player.playWhenReady)
        assertFalse("Old completion must not prepare after shared transport", "prepare" in player.trace)
        assertEquals(if (explicit) "explicit" else "saved", player.currentMediaItem?.mediaId)
        assertEquals(if (explicit) 999L else 456L, player.currentPosition)
        sharedGuard.play()
        assertTrue(player.playWhenReady)
        assertEquals(1, player.setCalls.size)
    }

    @Test fun `guest blocked Stop does not veto pending valid Play after unlock`() {
        gatedId = "saved"
        second.play()
        pumpUntil { entered.count == 0L && observed.resumptions.isNotEmpty() }
        listenTogetherGuestLock.value = true
        sharedGuard.stop()
        assertFalse("stop" in player.trace)
        listenTogetherGuestLock.value = false
        gate.complete(Unit)
        pumpUntil { player.setCalls.size == 1 && player.playWhenReady }
        assertEquals("saved", player.currentMediaItem?.mediaId)
    }

    @Test fun `guest blocked helper tail cannot rearm paused pending completion`() {
        gatedId = "saved"
        second.play()
        pumpUntil { entered.count == 0L && observed.resumptions.isNotEmpty() }
        val guestIntents = mutableListOf<Boolean>()
        sharedGuard.onGuestPlayPause = { guestIntents += it }
        listenTogetherGuestLock.value = true
        sharedGuard.pause()
        sharedGuard.setMediaItem(item("blocked"))
        sharedGuard.prepare()
        sharedGuard.playWhenReady = true
        sharedGuard.play()
        assertEquals(listOf(false), guestIntents)
        listenTogetherGuestLock.value = false
        gate.complete(Unit)
        pumpUntil { player.setCalls.size == 1 }
        assertFalse(player.playWhenReady)
        assertFalse("prepare" in player.trace)
        assertEquals("saved", player.currentMediaItem?.mediaId)
        listenTogetherGuestLock.value = true
        guardClock += ListenTogetherGuestGuardPlayer.TAIL_WINDOW_MS + 1
        sharedGuard.play()
        assertTrue(player.playWhenReady)
        assertEquals(listOf(false, true), guestIntents)
    }

    private fun guardedSessionPlayer(): Player {
        sharedGuard = ListenTogetherGuestGuardPlayer(player, context, clock = { guardClock }, toastSink = {})
        return callback.wrapPlayer(sharedGuard)
    }

    internal fun capturedExplicit(): MediaItem {
        val field = AutoSessionCallback::class.java.getDeclaredField("autoBrowseTree").apply { isAccessible = true }
        val tree = field.get(callback) as AutoBrowseTree
        return tree.selectionStore.capture("album/real-session", listOf(item("explicit"))).single()
    }

    internal fun item(id: String) = MediaItem.Builder().setMediaId(id).setUri("https://example.invalid/$id")
        .setCustomCacheKey(id).setMediaMetadata(MediaMetadata.Builder().setTitle(id).setIsPlayable(true).setIsBrowsable(false).build()).build()

    internal fun pumpUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (!condition() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertTrue("Real session did not reach expected diagnostic checkpoint: ${player.trace}", condition())
    }

    internal fun report(name: String, setup: String) {
        val path = File("build/reports/automotive-real-session/$name.txt")
        requireNotNull(path.parentFile).mkdirs()
        path.writeText(buildString {
            appendLine("QUEUE APPLICATION REGRESSION - ASSERTIONS PASSED")
            appendLine("Transport: real in-process modern MediaController + MediaSession + SimpleBasePlayer")
            appendLine("Legacy Android platform/Compat transport: unsupported by this fixture")
            appendLine(setup)
            appendLine("setCalls=${player.setCalls}")
            appendLine("finalQueue=${(0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }}")
            appendLine("finalIndex=${player.currentMediaItemIndex}; finalPosition=${player.currentPosition}; playWhenReady=${player.playWhenReady}")
            appendLine("trace:")
            player.trace.forEach { appendLine(it) }
        })
    }

}
