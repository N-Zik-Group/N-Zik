package app.n_zik.android.feature.rewind.data

import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import app.n_zik.android.models.Event
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.core.coroutines.NzikDispatchers
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowInstrumentation
import java.time.LocalDate

internal object RewindWorkerScenarios {

    fun finishedMonth(): LocalDate = LocalDate.now().minusMonths(1)

    fun finishedMonthlyName(): String = RewindPlaylists.monthlyName(finishedMonth().year, finishedMonth().monthValue)

    fun finishedYear(): Int = LocalDate.now().year - 1

    fun finishedYearlyName(): String = RewindPlaylists.yearlyName(finishedYear())

    fun setMonthlyToggles(creation: Boolean, notif: Boolean) {
        val app = RuntimeEnvironment.getApplication()
        DataStoreUtils.saveBoolean(app, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, creation)
        DataStoreUtils.saveBoolean(app, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_NOTIF_ENABLED, notif)
    }

    fun setYearlyToggles(creation: Boolean, notif: Boolean) {
        val app = RuntimeEnvironment.getApplication()
        DataStoreUtils.saveBoolean(app, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, creation)
        DataStoreUtils.saveBoolean(app, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_NOTIF_ENABLED, notif)
    }

    /** Robolectric 4.17 keeps the runtime permission state inside [ShadowInstrumentation], but its `grantPermissions`/`denyPermissions` methods are package-private there — the test reaches them through reflection (same approach as RewindReminderWorkerTest). */
    fun setPostNotificationsPermission(granted: Boolean) {
        val instrumentation = shadowOf(ShadowInstrumentation.getInstrumentation())
        val method = ShadowInstrumentation::class.java.declaredMethods
            .first { it.name == (if (granted) "grantPermissions" else "denyPermissions") && it.parameterCount == 1 }
        method.isAccessible = true
        method.invoke(instrumentation, arrayOf(Manifest.permission.POST_NOTIFICATIONS))
    }

    fun postedNotifications(): List<Notification> =
        shadowOf(RuntimeEnvironment.getApplication().getSystemService(NotificationManager::class.java))
            .allNotifications

    /** Deletes the finished-period playlist if a previous test left it behind (the DB persists across methods). */
    fun cleanUp(name: String) = runBlocking<Unit> {
        runBlocking {
            Database.playlistTable.findByName(name).first()?.let { playlist ->
                withContext(NzikDispatchers.DATA) {
                    Database.songPlaylistMapTable.clear(playlist.id)
                    Database.playlistTable.delete(playlist)
                }
            }
        }
    }

    /** Seeds three songs (distinct playtimes) with events inside the finished month window. */
    fun seedFinishedPeriod(prefix: String) = runBlocking<Unit> {
        val name = finishedMonthlyName()
        val (from, _) = RewindPlaylists.windowFor(name)!! // name built from a real date: non-null
        insertSong("${prefix}_seed_a")
        insertSong("${prefix}_seed_b")
        insertSong("${prefix}_seed_c")
        runBlocking {
            withContext(NzikDispatchers.DATA) {
                Database.eventTable.insertIgnore(Event(songId = "${prefix}_seed_a", timestamp = from + 60_000, playTime = 100_000))
                Database.eventTable.insertIgnore(Event(songId = "${prefix}_seed_b", timestamp = from + 120_000, playTime = 60_000))
                Database.eventTable.insertIgnore(Event(songId = "${prefix}_seed_c", timestamp = from + 180_000, playTime = 30_000))
            }
        }
    }

    /** Seeds two songs (distinct playtimes) with events inside the finished year window. */
    fun seedFinishedYear() = runBlocking<Unit> {
        val name = finishedYearlyName()
        val (from, _) = RewindPlaylists.windowFor(name)!! // name built from a real date: non-null
        insertSong("yr_seed_a")
        insertSong("yr_seed_b")
        runBlocking {
            withContext(NzikDispatchers.DATA) {
                Database.eventTable.insertIgnore(Event(songId = "yr_seed_a", timestamp = from + 60_000, playTime = 100_000))
                Database.eventTable.insertIgnore(Event(songId = "yr_seed_b", timestamp = from + 120_000, playTime = 60_000))
            }
        }
    }

    fun insertSong(id: String) = runBlocking<Unit> {
        runBlocking {
            withContext(NzikDispatchers.DATA) {
                Database.songTable.upsert(Song.makePlaceholder(id))
            }
        }
    }

    fun insertPlaylist(name: String, generated: Boolean = false): Long =
        runBlocking {
            withContext(NzikDispatchers.DATA) {
                Database.playlistTable.insert(Playlist(name = name, browseId = RewindPlaylists.generatedSourceId(name).takeIf { generated }))
            }
        }

    /** Runs [ListenableWorker.doWork] off the test thread: on the Robolectric JVM the test thread is the main thread, and Room's main-thread guard would reject the worker's blocking DAO calls — a real WorkManager run happens on a worker thread anyway. */
    fun runWorker(worker: CoroutineWorker): ListenableWorker.Result =
        runBlocking { withContext(NzikDispatchers.DATA) { worker.doWork() } }

    /**
     * Polls until the rewind playlist is visible. The generation path writes through
     * asyncTransaction (fire-and-forget): doWork returning does not mean the write is done.
     */
    suspend fun awaitPlaylistVisible(name: String): Long {
        val deadline = System.currentTimeMillis() + 10_000
        while (true) {
            val id = Database.playlistTable.findByName(name).first()?.id
            if (id != null) return id
            assertTrue("timed out waiting for the rewind playlist write", System.currentTimeMillis() < deadline)
            delay(50)
        }
    }

    /** Polls until the rewind playlist exists AND contains all of [expectedSongs]: the playlist row appears before its mappings inside the fire-and-forget transaction, so existence alone is not a completion signal. */
    suspend fun awaitPlaylistContaining(name: String, expectedSongs: List<String>): Long {
        val deadline = System.currentTimeMillis() + 10_000
        while (true) {
            val id = Database.playlistTable.findByName(name).first()?.id
            val songs = id?.let { Database.songPlaylistMapTable.allSongsOf(it).first() }?.map { it.id }
                ?: emptyList()
            if (id != null && expectedSongs.all { songs.contains(it) }) return id
            assertTrue(
                "timed out waiting for the rewind playlist content of \"$name\"",
                System.currentTimeMillis() < deadline
            )
            delay(50)
        }
    }

    suspend fun playlistIdNow(name: String): Long? =
        Database.playlistTable.findByName(name).first()?.id

    suspend fun songsIn(playlistId: Long): List<String> =
        Database.songPlaylistMapTable.allSongsOf(playlistId).first().map { it.id }

    fun monthlyWorker(reschedules: MutableList<Context>): RewindMonthlyPlaylistWorker {
        val worker = RewindMonthlyPlaylistWorker(
            RuntimeEnvironment.getApplication(),
            mockk<WorkerParameters>(relaxed = true).also { parameters ->
                every { parameters.inputData } returns ProfileWorkOwner.input(ProfileStorageIdentity("default", "legacy"))
            }
        )
        // the real self-reschedule needs a live WorkManager (unreachable from JVM tests)
        worker.rescheduleHook = { reschedules.add(it) }
        return worker
    }

    fun yearlyWorker(reschedules: MutableList<Context>): RewindYearlyPlaylistWorker {
        val worker = RewindYearlyPlaylistWorker(
            RuntimeEnvironment.getApplication(),
            mockk<WorkerParameters>(relaxed = true).also { parameters ->
                every { parameters.inputData } returns ProfileWorkOwner.input(ProfileStorageIdentity("default", "legacy"))
            }
        )
        worker.rescheduleHook = { reschedules.add(it) }
        return worker
    }

    fun postImportWorker(): RewindPostImportRegenerationWorker =
        RewindPostImportRegenerationWorker(
            RuntimeEnvironment.getApplication(),
            mockk<WorkerParameters>(relaxed = true).also { parameters ->
                every { parameters.inputData } returns ProfileWorkOwner.input(ProfileStorageIdentity("default", "legacy"))
            }
        )
}
