package app.n_zik.android.feature.library.playlists.actions

import android.app.Application
import android.content.Context
import java.io.File
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.findPlaylistThumbnail
import app.n_zik.android.data.profiles.storage.ownedPlaylistThumbnail
import app.n_zik.android.playback.services.automotive.models.artwork.ArtworkRevisions
import app.n_zik.android.data.profiles.preferences.PROFILE_NAMES_FILE_NAME
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import app.n_zik.android.design.image.PosixAtomicFileShadow
import org.robolectric.annotation.Config
import io.mockk.just
import io.mockk.Runs
import android.net.Uri
import app.n_zik.android.design.image.ownedCoverMutationMutex
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import org.junit.After
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.Before
import org.junit.Test

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, shadows = [PosixAtomicFileShadow::class])
class PlaylistThumbnailTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val editedUri = mockk<Uri>()

    @Before
    fun prepare() {
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns context
        mockkObject(ImageCacheFactory)
        every { ImageCacheFactory.clearCacheForKey(any(), any(), any()) } just Runs

    }

    @After
    fun cleanup() { unmockkAll() }

    @Test
    fun `confirmed edited copy is saved off caller thread`() = runBlocking {
        val caller = Thread.currentThread()
        val permanent = mockk<Uri>()
        val result = savePlaylistThumbnail(context, editedUri, "playlist_42") { _, uri, directory, name ->
            assertSame(editedUri, uri)
            assertEquals("playlist-thumbnails/default", directory)
            assertEquals("playlist_42", name)
            assertNotEquals(caller, Thread.currentThread())
            permanent
        }
        assertSame(permanent, result)
    }

    @Test
    fun `playlist edit waits for a database import to finish replacing profile covers`() = runBlocking {
        val target = File(context.filesDir, "playlist-thumbnails/default/playlist_42").apply {
            parentFile?.mkdirs()
            writeText("old")
        }
        val edit = ownedCoverMutationMutex.withLock {
            val pending = async(start = CoroutineStart.UNDISPATCHED) {
                savePlaylistThumbnail(context, editedUri, "playlist_42") { _, _, _, _ ->
                    assertEquals("restored", target.readText())
                    val acquired = ownedCoverMutationMutex.tryLock()
                    if (acquired) ownedCoverMutationMutex.unlock()
                    assertFalse(acquired)
                    target.writeText("edited")
                    Uri.fromFile(target)
                }
            }
            assertFalse(pending.isCompleted)
            target.writeText("restored")
            pending
        }

        assertEquals(Uri.fromFile(target), edit.await())
        assertEquals("edited", target.readText())
    }

    @Test
    fun `failed apply restores an existing thumbnail after a partial replacement`() = runBlocking {
        val target = File(context.filesDir, "playlist-thumbnails/default/playlist_1").apply { parentFile?.mkdirs(); writeText("old") }
        assertNull(savePlaylistThumbnail(context, editedUri, "playlist_1") { _, _, _, _ ->
            target.writeText("partial replacement")
            null
        })
        assertEquals("old", target.readText())
    }

    @Test
    fun `target change during blocking save restores previous thumbnail and invalidates cached pixels`() = runBlocking {
        val target = File(context.filesDir, "playlist-thumbnails/default/playlist_1").apply { parentFile?.mkdirs(); writeText("old") }
        val previousRevision = ArtworkRevisions.current()
        var current = true
        val result = savePlaylistThumbnail(context, editedUri, "playlist_1", isCurrentTarget = { current }) { _, _, _, _ ->
            target.writeText("stale new")
            current = false
            Uri.fromFile(target)
        }
        assertNull(result)
        assertEquals("old", target.readText())
        assertTrue(ArtworkRevisions.current() > previousRevision)
        verify { ImageCacheFactory.clearCacheForKey(target.absolutePath, any(), any()) }
    }

    @Test
    fun `cancellation inside blocking save rolls back before cleanup completes`() = runBlocking {
        val target = File(context.filesDir, "playlist-thumbnails/default/playlist_1").apply { parentFile?.mkdirs(); writeText("old") }
        val worker = launch {
            val job = requireNotNull(currentCoroutineContext()[Job])
            savePlaylistThumbnail(context, editedUri, "playlist_1") { _, _, _, _ ->
                target.writeText("cancelled new")
                job.cancel(CancellationException("screen disposed"))
                Uri.fromFile(target)
            }
        }
        worker.join()
        assertEquals("old", target.readText())
        assertTrue(worker.isCancelled)
    }

    @Test
    fun `failed first save removes uncommitted thumbnail`() = runBlocking {
        val target = File(context.filesDir, "playlist-thumbnails/default/playlist_17")
        target.delete()
        assertNull(savePlaylistThumbnail(context, editedUri, "playlist_17") { _, _, _, _ ->
            target.parentFile?.mkdirs()
            target.writeText("partial")
            null
        })
        assertFalse(target.exists())
    }

    @Test
    fun `missing playlist identity cannot write a null cover`() = runBlocking {
        assertNull(savePlaylistThumbnail(context, editedUri, "playlist_null") { _, _, _, _ -> error("must not save") })
    }

    @Test
    fun `profiles sharing a playlist id can override and suppress a legacy cover independently`() = runBlocking {
        context.filesDir.resolve(PROFILE_NAMES_FILE_NAME).writeText("work\n")
        val legacy = context.filesDir.resolve("thumbnail/playlist_42").apply {
            parentFile?.mkdirs()
            writeText("legacy image")
        }
        assertEquals(legacy, findPlaylistThumbnail(context, 42, "default"))
        assertEquals(legacy, findPlaylistThumbnail(context, 42, "work"))

        setActiveProfile("work", context)
        val workOwner = checkNotNull(ProfileWorkOwner.capture(context))
        val work = ownedPlaylistThumbnail(context, "work", "playlist_42")
        assertEquals(Uri.fromFile(work), savePlaylistThumbnail(context, editedUri, work.name, workOwner) { _, _, directory, name ->
            context.filesDir.resolve(directory).apply { mkdirs() }.resolve(name).writeText("work image")
            Uri.fromFile(work)
        })
        assertEquals(work, findPlaylistThumbnail(context, 42, "work"))
        assertEquals(legacy, findPlaylistThumbnail(context, 42, "default"))
        assertTrue(resetPlaylistThumbnail(context, workOwner, 42))
        assertNull(findPlaylistThumbnail(context, 42, "work"))
        assertEquals("legacy image", legacy.readText())
        assertEquals(legacy, findPlaylistThumbnail(context, 42, "default"))

        setActiveProfile("default", context)
        assertNull(savePlaylistThumbnail(context, editedUri, work.name, workOwner) { _, _, _, _ -> error("stale owner") })
    }
}
