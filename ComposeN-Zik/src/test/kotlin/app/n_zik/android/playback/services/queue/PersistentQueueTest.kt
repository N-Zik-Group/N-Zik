package app.n_zik.android.playback.services.queue

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertFailsWith

import android.content.Context
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContextWrapper
import android.database.sqlite.SQLiteConstraintException
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.provider.MediaStore
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.unmockkObject
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.hideMediaKey
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.artwork.PersistentQueueArtwork
import app.n_zik.android.playback.services.lifecycle.playbackField
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.renamedSongTitle
import app.n_zik.android.models.Album
import app.n_zik.android.models.QueuedMediaItem
import app.n_zik.android.models.Song
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.resumePlaybackOnStartKey
import app.n_zik.android.data.settings.persistentQueueKey
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.data.profiles.preferences.writeProfileEntries
import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.data.profiles.storage.coversDir
import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionCallback
import app.n_zik.android.playback.services.automotive.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.queue.PersistentQueueTestFixtures.mediaItem
import app.n_zik.android.playback.services.queue.PersistentQueueTestFixtures.providerUri
import app.n_zik.android.playback.services.queue.PersistentQueueTestFixtures.row
import app.n_zik.android.playback.services.queue.PersistentQueueTestFixtures.savedQueueAfterWrites
import app.n_zik.android.playback.services.queue.PersistentQueueTestFixtures.service

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PersistentQueueTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: DatabaseInitializer

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `a local track restored from the queue uses its MediaStore URI`() = runBlocking {
        val trackId = "local:42"
        val localUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, 42L)
        val item = MediaItem.Builder().setMediaId(trackId).setUri(localUri).build()
        val oldQueueItem = MediaItem.fromBundle(item.toBundle())

        assertNull(oldQueueItem.localConfiguration)
        val restored = PersistentQueueArtwork.restore(context, "default", oldQueueItem) { null }

        assertEquals(localUri, restored.localConfiguration?.uri)
        assertEquals(trackId, restored.localConfiguration?.customCacheKey)
    }

    @Test
    fun `failed replacement leaves the old queue with its duplicates and position`() = runBlocking {
        val queue = db.queueTable
        queue.replaceAll(listOf(row("z"), row("a", 7200L), row("z")))
        assertFailsWith<SQLiteConstraintException> {
            queue.replaceAll(listOf(row("partial", id = 20), row("duplicate-key", id = 20)))
        }
        val expected = listOf("z" to null, "a" to 7200L, "z" to null)
        assertEquals(expected, queue.allDirect().map { it.mediaItem.mediaId to it.position })
        assertEquals(expected, queue.all().first().map { it.mediaItem.mediaId to it.position })
    }

    @Test
    fun `saved provider token restores the original artwork without inline bytes`() = runBlocking<Unit> {
        val original = "https://example.com/cover.jpg"
        val saved = mediaItem("a", providerUri("source/obsolete"), original).let { item ->
            item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon()
                .setArtworkData(byteArrayOf(1, 2, 3), null).build()).build()
        }
        db.queueTable.replaceAll(listOf(QueuedMediaItem(mediaItem = saved, position = 456L)))
        val row = db.queueTable.allDirect().single()
        val restored = PersistentQueueArtwork.restore(context, "default", row.mediaItem) {
            error("A usable original should avoid a library lookup")
        }
        assertEquals(Uri.parse(original), restored.mediaMetadata.artworkUri)
        assertEquals(456L, row.position)
        assertNull(restored.mediaMetadata.artworkData)
        assertTrue(requireNotNull(restored.mediaMetadata.extras).getBoolean("isFromPersistentQueue"))
    }

    @Test
    fun `unsigned remote payload and a missing file fall back to the library`() = runBlocking<Unit> {
        val artwork = "https://example.com/library.jpg"
        db.songTable.upsert(Song(id = "a", title = "a", thumbnailUrl = artwork, durationText = null))
        val unsigned = providerUri("remote").buildUpon()
            .appendQueryParameter("u", "https://example.com/untrusted.jpg").build()
        val missingFile = File(context.cacheDir, "missing-queue-cover.jpg").toURI().toString()
        val saved = mediaItem("a", unsigned, missingFile)
        val restored = restore(saved)
        assertEquals(Uri.parse(artwork), restored.mediaMetadata.artworkUri)
        assertEquals(artwork, PersistentQueueArtwork.originalSource(restored))
    }

    @Test
    fun `missing artwork leaves the track intact and uses the placeholder`() {
        val saved = mediaItem("a", providerUri("source/obsolete"))
        val restored = restore(saved)
        assertEquals(saved.mediaId, restored.mediaId)
        assertEquals(saved.mediaMetadata.title, restored.mediaMetadata.title)
        assertEquals(drawableUri(context, R.drawable.ic_launcher_box), restored.mediaMetadata.artworkUri)
        assertNull(PersistentQueueArtwork.originalSource(restored))
    }

    @Test
    fun `failed library artwork lookup leaves the track in the queue`() {
        val item = mediaItem("a", providerUri("source/obsolete"))
        val restored = PersistentQueueArtwork.restore(context, "default", item) {
            throw IllegalStateException("Library read failed")
        }
        assertEquals("a", restored.mediaId)
        assertEquals(drawableUri(context, R.drawable.ic_launcher_box), restored.mediaMetadata.artworkUri)
    }

    @Test
    fun `live remote token is serialized with a portable original`() = runBlocking<Unit> {
        val original = "https://example.com/original.jpg"
        val token = requireNotNull(ArtworkContentProvider.uriForRemote(original, "default", false, 1))
        val saved = PersistentQueueArtwork.preserveSnapshotSource(context, "default", mediaItem("a", token))
        db.queueTable.replaceAll(listOf(QueuedMediaItem(mediaItem = saved, position = 765L)))
        assertEquals(original, PersistentQueueArtwork.originalSource(db.queueTable.allDirect().single().mediaItem))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `versioned modified per-song cover survives queue restoration and library insertion without an original source`() = runBlocking<Unit> {
        val file = File(coversDir(context, "default"), "cover_portable.jpg")
        file.parentFile?.mkdirs()
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            mockkObject(DatabaseInitializer.Companion)
            mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
            every { DatabaseInitializer.Instance } returns db
            every { appContext() } returns context
            val titleCover = ArtworkContentProvider.uriFor("portable", revision = 17L)
            val item = mediaItem("portable", titleCover, modified = true)
            db.queueTable.replaceAll(listOf(QueuedMediaItem(mediaItem = item, position = 100L)))
            val saved = db.queueTable.allDirect().single().mediaItem
            val restored = PersistentQueueArtwork.restore(context, "default", saved) { null }
            assertEquals(ArtworkContentProvider.scopedUriFor(context, "default", "portable", revision = 17L),
                restored.mediaMetadata.artworkUri)
            assertTrue(requireNotNull(restored.mediaMetadata.extras).getBoolean("isCoverModified"))
            assertNull(PersistentQueueArtwork.originalSource(restored))
            val preparedArtwork = Database.prepareArtworkForInsert(item)
            Database.transaction { insertIgnore(item, autoFix = false, preparedArtwork = preparedArtwork) }
            assertEquals(MODIFIED_PREFIX + Uri.fromFile(file), db.songTable.findByIdDirect("portable")?.thumbnailUrl)
        } finally {
            unmockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
            unmockkObject(DatabaseInitializer.Companion)
            bitmap.recycle()
            file.delete()
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `restoration rejects a saved cover scoped to a different profile`() {
        check(context.writeProfileEntries(listOf("secondary" to "Secondary")))
        val songId = "queue-owned-cover"
        val file = File(coversDir(context, "default"), "cover_$songId.jpg")
        file.parentFile?.mkdirs()
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val foreign = requireNotNull(ArtworkContentProvider.scopedUriFor(context, "secondary", songId))
            val saved = mediaItem(songId, foreign, modified = true)
            val fallback = "https://example.com/library.jpg"

            val restored = PersistentQueueArtwork.restore(context, "default", saved) { fallback }

            assertEquals(Uri.parse(fallback), restored.mediaMetadata.artworkUri)
            assertFalse(requireNotNull(restored.mediaMetadata.extras).getBoolean("isCoverModified"))
        } finally {
            bitmap.recycle()
            file.delete()
        }
    }

    @Test
    fun `corrupt local cover and unbacked song route yield to library artwork`() {
        val cover = "https://example.com/library.jpg"
        val file = File.createTempFile("corrupt-artwork", ".jpg", context.cacheDir)
        try {
            file.writeText("invalid image")
            val saved = mediaItem("a", ArtworkContentProvider.uriFor("a"), Uri.fromFile(file).toString())
            val restored = PersistentQueueArtwork.restore(context, "default", saved) { cover }
            assertEquals(Uri.parse(cover), restored.mediaMetadata.artworkUri)
        } finally {
            file.delete()
        }
    }

    @Test
    fun `durable saved artwork is preserved`() {
        val artwork = Uri.parse("https://example.com/display.jpg")
        val saved = mediaItem("a", artwork, "https://example.com/other.jpg")
        val restored = PersistentQueueArtwork.restore(context, "default", saved) {
            error("A durable saved URI should avoid a library lookup")
        }
        assertEquals(artwork, restored.mediaMetadata.artworkUri)
        assertEquals("https://example.com/other.jpg", PersistentQueueArtwork.originalSource(restored))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `legacy registered file token is recovered while its file remains readable`() {
        val file = File.createTempFile("legacy-artwork", ".jpg", context.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            val token = ArtworkContentProvider.uriForSource(context, "a", file)
            val restored = PersistentQueueArtwork.restore(context, "default", mediaItem("a", token)) {
                error("A live token should avoid a library lookup")
            }
            assertEquals(Uri.fromFile(file), restored.mediaMetadata.artworkUri)
        } finally {
            file.delete()
        }
    }

    @Test
    fun `unreadable local artwork falls back with the library cover marker`() = runBlocking<Unit> {
        val artwork = "https://example.com/library.jpg"
        val unavailable = Uri.parse("content://missing-provider/cover")
        val resolver = mockk<ContentResolver>()
        every { resolver.openInputStream(unavailable) } throws IllegalArgumentException()
        val localContext = contextWithResolver(resolver)
        val stale = mediaItem("a", unavailable, null, modified = true)
        db.songTable.upsert(Song(id = "a", title = "a", thumbnailUrl = artwork, durationText = null))
        assertFalse(requireNotNull(restore(stale, localContext).mediaMetadata.extras).getBoolean("isCoverModified"))
        db.songTable.upsert(Song(id = "a", title = "a", thumbnailUrl = MODIFIED_PREFIX + artwork, durationText = null))
        val restored = restore(mediaItem("a", unavailable), localContext)
        assertEquals(Uri.parse(artwork), restored.mediaMetadata.artworkUri)
        assertTrue(requireNotNull(restored.mediaMetadata.extras).getBoolean("isCoverModified"))
        assertEquals(MODIFIED_PREFIX + artwork, PersistentQueueArtwork.originalSource(restored))
    }

    @Test
    fun `prefixed original repairs the song without propagating its custom cover to the album`() = runBlocking<Unit> {
        val token = providerUri("source/obsolete")
        val custom = MODIFIED_PREFIX + "https://example.com/custom.jpg"
        val albumCover = "https://example.com/album.jpg"
        db.albumTable.upsert(Album(id = "album", title = "Album", thumbnailUrl = albumCover))
        mockkObject(DatabaseInitializer.Companion)
        try {
            every { DatabaseInitializer.Instance } returns db
            Database.insertIgnore(mediaItem("a", token, custom, albumId = "album"), autoFix = false)
            Database.insertIgnore(mediaItem("b", token, custom, albumId = "new-album"), autoFix = false)
            assertEquals(custom, db.songTable.findByIdDirect("a")?.thumbnailUrl)
            assertEquals(albumCover, db.albumTable.findByIdDirect("album")?.thumbnailUrl)
            assertNull(requireNotNull(db.albumTable.findByIdDirect("new-album")).thumbnailUrl)
        } finally {
            unmockkObject(DatabaseInitializer.Companion)
        }
    }

    @Test
    fun `service destruction saves live selection before the next service restores idle or resumes`() = runBlocking<Unit> {
        db.queueTable.replaceAll(listOf(row("old", 1L)))
        db.songTable.insertIgnore(Song.makePlaceholder("explicit").copy(title = "modified:explicit-clear:Legacy literal title"))
        val clearedTitle = renamedSongTitle("e:Original", "Deliberately cleared", explicitChoice = false)
        db.songTable.insertIgnore(Song.makePlaceholder("cleared").copy(title = clearedTitle))
        val writeBatchStarted = CompletableDeferred<Unit>()
        val finishWriteBatch = CompletableDeferred<Unit>()
        val timeline = mockk<Timeline>()
        val cover = "https://example.com/final.jpg"
        fun markedItem(id: String): MediaItem {
            val item = mediaItem(id)
            val extras = Bundle(item.mediaMetadata.extras).apply { putBoolean("androidx.media3.session.EXTRAS_KEY_IS_EXPLICIT", true) }
            return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build()).build()
        }
        val items = listOf(
            markedItem("explicit"),
            markedItem("cleared"),
            mediaItem("a", providerUri("source/obsolete"), cover),
            mediaItem("a"),
        )
        every { timeline.windowCount } returns items.size
        every { timeline.getWindow(any(), any()) } answers {
            secondArg<Timeline.Window>().apply { mediaItem = items[firstArg<Int>()] }
        }
        val oldPlayer = mockk<ExoPlayer>(relaxed = true)
        every { oldPlayer.currentTimeline } returns timeline
        every { oldPlayer.currentMediaItemIndex } returns 3
        every { oldPlayer.currentPosition } returns 6543L
        val oldService = service(oldPlayer)
        mockkObject(DatabaseInitializer.Companion)
        mockkObject(NetworkQualityHelper)
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        try {
            every { DatabaseInitializer.Instance } returns db
            every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
            every { appContext() } returns context
            Database.asyncTransaction {
                writeBatchStarted.complete(Unit)
                finishWriteBatch.await()
            }
            withTimeout(5_000) { writeBatchStarted.await() }
            playbackField(oldService.playbackLifecycle, "playbackInitializationStarted")
                .setBoolean(oldService.playbackLifecycle, true)
            oldService.onDestroy()
            verifyOrder { oldPlayer.currentPosition; oldPlayer.release() }

            context.preferences.edit().putBoolean(persistentQueueKey, true).commit()
            val auto = AutoSessionCallback(context, Database, mockk<MyDownloadHelper>(relaxed = true))
            try {
                val autoResult = auto.onPlaybackResumption(mockk<MediaSession>(), mockk<MediaSession.ControllerInfo>(), false)
                assertEquals(6543L, autoResult.get(5, TimeUnit.SECONDS).startPositionMs)
            } finally {
                auto.release()
            }
            for (scenario in listOf("idle", "resume", "live", "profile-change")) {
                val resume = scenario == "resume"
                val liveQueue = scenario == "live"
                val profileChange = scenario == "profile-change"
                val newPlayer = mockk<ExoPlayer>(relaxed = true)
                val guest = mockk<ListenTogetherGuestGuardPlayer>(relaxed = true)
                every { guest.playbackState } returns Player.STATE_IDLE
                val published = CountDownLatch(1)
                every { newPlayer.mediaItemCount } answers {
                    published.countDown()
                    if (liveQueue) 1 else 0
                }
                val service = service(newPlayer)
                service.players.guestGuardPlayer = guest
                service.preferences.edit().putBoolean(parentalControlEnabledKey, true)
                    .putBoolean(resumePlaybackOnStartKey, resume).commit()
                service.preferencesOwner.maybeRestorePlayerQueue()
                if (profileChange) context.profilePreferences.edit().putString(activeProfileKey, "other").commit()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                while ((if (profileChange) shadowOf(Looper.getMainLooper()).isIdle else published.count > 0) &&
                    System.nanoTime() < deadline
                ) {
                    shadowOf(Looper.getMainLooper()).idle()
                    Thread.sleep(5)
                }
                if (!profileChange) assertEquals(0L, published.count)
                verify(exactly = if (liveQueue || profileChange) 0 else 1) {
                    newPlayer.setMediaItems(match { queue ->
                        queue.map { it.mediaId } == listOf("cleared", "a", "a") &&
                            queue[0].mediaMetadata.title == "Deliberately cleared" &&
                            queue[1].mediaMetadata.artworkUri == Uri.parse(cover)
                    }, 2, 6543L)
                }
                if (liveQueue || profileChange) {
                    verify(exactly = 0) { newPlayer.setMediaItems(any<List<MediaItem>>(), any<Int>(), any<Long>()) }
                }
                verify(exactly = if (resume) 1 else 0) { guest.prepare() }
                verify(exactly = if (resume) 1 else 0) { guest.play() }
                service.onDestroy()
            }
        } finally {
            finishWriteBatch.complete(Unit)
            context.profilePreferences.edit().remove(activeProfileKey).commit()
            unmockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
            unmockkObject(NetworkQualityHelper)
            unmockkObject(DatabaseInitializer.Companion)
            context.preferences.edit().remove(parentalControlEnabledKey).remove(resumePlaybackOnStartKey)
                .remove(persistentQueueKey).commit()
        }
    }

    @Test
    fun `clearing the last track replaces the saved queue with an empty snapshot`() = runBlocking<Unit> {
        db.queueTable.replaceAll(listOf(row("old", 1000L)))
        val player = mockk<ExoPlayer>(relaxed = true)
        every { player.currentTimeline } returns Timeline.EMPTY
        val service = service(player)
        mockkObject(DatabaseInitializer.Companion)
        try {
            every { DatabaseInitializer.Instance } returns db
            service.onTimelineChanged(Timeline.EMPTY, Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
            assertEquals(listOf("old"), savedQueueAfterWrites().map { it.mediaItem.mediaId })

            service.onTimelineChanged(Timeline.EMPTY, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
            assertTrue(savedQueueAfterWrites().isEmpty())
        } finally {
            service.onDestroy()
            unmockkObject(DatabaseInitializer.Companion)
        }
    }

    @Test
    fun `library insertion preserves valid covers and repairs stale covers only from durable artwork`() = runBlocking<Unit> {
        val token = providerUri("source/obsolete")
        val valid = "https://example.com/existing.jpg"
        val durable = "https://example.com/original.jpg"
        db.songTable.upsert(Song(id = "existing", title = "Existing", thumbnailUrl = valid, durationText = null))
        db.songTable.upsert(Song(id = "stale", title = "Stale", thumbnailUrl = token.toString(), durationText = null))
        val deletedFile = Uri.fromFile(File(context.cacheDir, "deleted.jpg")).toString()
        db.songTable.upsert(Song(id = "deleted", title = "Deleted", thumbnailUrl = deletedFile, durationText = null))
        val custom = MODIFIED_PREFIX + valid
        db.songTable.upsert(Song(id = "custom", title = "Custom", thumbnailUrl = custom, durationText = null))

        mockkObject(DatabaseInitializer.Companion)
        try {
            every { DatabaseInitializer.Instance } returns db
            Database.insertIgnore(mediaItem("existing", token, durable), autoFix = false)
            Database.insertIgnore(mediaItem("stale", token, durable), autoFix = false)
            Database.insertIgnore(mediaItem("deleted", token, durable), autoFix = false)
            Database.insertIgnore(mediaItem("custom", Uri.parse(durable)), autoFix = false)
            Database.insertIgnore(mediaItem("new", token), autoFix = false)
            assertEquals(valid, db.songTable.findByIdDirect("existing")?.thumbnailUrl)
            assertEquals(durable, db.songTable.findByIdDirect("stale")?.thumbnailUrl)
            assertEquals(durable, db.songTable.findByIdDirect("deleted")?.thumbnailUrl)
            assertEquals(custom, db.songTable.findByIdDirect("custom")?.thumbnailUrl)
            assertNull(requireNotNull(db.songTable.findByIdDirect("new")).thumbnailUrl)
        } finally {
            unmockkObject(DatabaseInitializer.Companion)
        }
    }

    private fun contextWithResolver(resolver: ContentResolver): Context =
        object : ContextWrapper(context) {
            override fun getContentResolver(): ContentResolver = resolver
        }

    private fun restore(item: MediaItem, artworkContext: Context = context): MediaItem =
        runBlocking { PersistentQueueArtwork.restore(artworkContext, "default", item) { db.songTable.findByIdDirect(it)?.thumbnailUrl } }


    @Test
    fun `hidden queue restoration keeps local artwork references without opening the provider`() {
        MediaVisibility.bind(context)
        val artwork = Uri.parse("content://unavailable.example/artwork/7")
        val original = "content://unavailable.example/original/7"
        val saved = mediaItem("a", artwork, original)
        val resolver = mockk<ContentResolver>()
        val isolated = contextWithResolver(resolver)
        try {
            context.preferences.edit().putBoolean(hideMediaKey, true).commit()
            val restored = PersistentQueueArtwork.restore(isolated, "default", saved) {
                error("A hidden cover should not be opened or replaced")
            }
            verify(exactly = 0) { resolver.openInputStream(any()) }
            assertEquals(saved.mediaId, restored.mediaId)
            assertEquals(artwork, restored.mediaMetadata.artworkUri)
            assertEquals(original, PersistentQueueArtwork.originalSource(restored))
            assertTrue(requireNotNull(restored.mediaMetadata.extras).getBoolean("isFromPersistentQueue"))
        } finally {
            context.preferences.edit().remove(hideMediaKey).commit()
        }
    }

}
