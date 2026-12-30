package app.n_zik.android.feature.rewind.data

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import app.n_zik.android.models.Event
import app.n_zik.android.Dependencies
import app.n_zik.android.MainActivity
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.feature.rewind.screen.RewindReminderWorker
import app.n_zik.android.data.database.Database
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.database.DatabaseInitializer
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * Test-only application: the workers post on the application-created "rewind" channel
 * (shared with the deck reminder workers - no new channel). [MainApplication] is not used
 * because its onCreate runs the AndroidKeyStore credential migration, which is unavailable
 * on the Robolectric JVM; this app just creates that one channel, exactly like
 * MainApplication.createNotificationChannels does.
 */
class RewindWorkerTestApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(
            RewindReminderWorker.CHANNEL_ID,
            getString(R.string.rewind_channel),
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}

/** Tests the rewind playlist workers (spec 2) without a live WorkManager: - the creation / notification gate predicates and the pure delay math of [RewindMonthlyPlaylistWorker] and [RewindYearlyPlaylistWorker]; - [doWork] behavior against a real Room database: finished-period creation, the "already exists" total skip, the toggle-off skip, the notification gating (toggle off and POST_NOTIFICATIONS denied -> created without notification), and the self-reschedule seam; - [RewindPostImportRegenerationWorker]: every existing rewind type is regenerated from the imported history, deleted playlists stay deleted, and a closed database makes the run retry so it survives the post-import restart. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = RewindWorkerTestApplication::class)
class RewindPlaylistWorkersTest {

    @Before
    fun initDependencies() {
        val app = ApplicationProvider.getApplicationContext<RewindWorkerTestApplication>()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns app
        Dependencies.init(mainApplication)
    }

    // Monthly worker - gates and delay math

    @Test
    fun monthlyGateDefaultsOnAndFollowsTheCreationToggle() {
        val app = RuntimeEnvironment.getApplication()
        assertTrue(RewindMonthlyPlaylistWorker.isMonthlyPlaylistEnabled(app))
        DataStoreUtils.saveBoolean(app, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, false)
        assertFalse(RewindMonthlyPlaylistWorker.isMonthlyPlaylistEnabled(app))
        DataStoreUtils.saveBoolean(app, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, true)
        assertTrue(RewindMonthlyPlaylistWorker.isMonthlyPlaylistEnabled(app))
    }

    @Test
    fun monthlyGateIsOffWhileTheMasterIsOff() {
        val app = RuntimeEnvironment.getApplication()
        DataStoreUtils.saveBoolean(app, DataStoreUtils.KEY_REWIND_ENABLED, false)
        assertFalse(
            "the master off stops every rewind feature, the playlist workers included",
            RewindMonthlyPlaylistWorker.isMonthlyPlaylistEnabled(app)
        )
        DataStoreUtils.saveBoolean(app, DataStoreUtils.KEY_REWIND_ENABLED, true)
        assertTrue(RewindMonthlyPlaylistWorker.isMonthlyPlaylistEnabled(app))
    }

    @Test
    fun monthlyNotifGateIsOffWhenTheCreationToggleIsOff() {
        val app = RuntimeEnvironment.getApplication()
        RewindWorkerScenarios.setMonthlyToggles(creation = false, notif = true)
        assertFalse(
            "a type off implies its notification off, even with the notif toggle on",
            RewindMonthlyPlaylistWorker.isMonthlyPlaylistNotificationEnabled(app)
        )
        RewindWorkerScenarios.setMonthlyToggles(creation = true, notif = true)
        assertTrue(RewindMonthlyPlaylistWorker.isMonthlyPlaylistNotificationEnabled(app))
    }

    @Test
    fun monthlyDelayIsTheNextMonthStartAndJitterOnlyPushesLater() {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.of(2026, 9, 24, 12, 0, 0, 0, zone)
        val expected = Duration.between(now, ZonedDateTime.of(2026, 10, 1, 0, 0, 0, 0, zone)).toMillis()
        assertEquals(expected, RewindMonthlyPlaylistWorker.msUntilNextMonthStart(now))
        // strictly in the future even on the 1st itself (the fire must compute the
        // finished month, never the current one)
        val firstOfMonth = ZonedDateTime.of(2026, 9, 1, 0, 0, 0, 0, zone)
        assertTrue(RewindMonthlyPlaylistWorker.msUntilNextMonthStart(firstOfMonth) > 0)
        // positive-only jitter: it can push later, and the clamp keeps the delay >= 0
        assertEquals(10_000L, RewindMonthlyPlaylistWorker.applyJitter(5_000L, 5_000L))
        assertEquals(0L, RewindMonthlyPlaylistWorker.applyJitter(-50_000L, 10_000L))
    }

    // Monthly worker - doWork

    @Test
    fun monthlyDoWorkCreatesTheFinishedMonthPlaylistAndPostsTheNotification() {
        RewindWorkerScenarios.cleanUp(RewindWorkerScenarios.finishedMonthlyName())
        RewindWorkerScenarios.seedFinishedPeriod("mth")
        RewindWorkerScenarios.setMonthlyToggles(creation = true, notif = true)
        RewindWorkerScenarios.setPostNotificationsPermission(granted = true)
        val reschedules = mutableListOf<Context>()
        val worker = RewindWorkerScenarios.monthlyWorker(reschedules)

        val result = RewindWorkerScenarios.runWorker(worker)

        assertTrue(result is ListenableWorker.Result.Success)
        runBlocking {
            RewindWorkerScenarios.awaitPlaylistContaining(RewindWorkerScenarios.finishedMonthlyName(), listOf("mth_seed_a", "mth_seed_b", "mth_seed_c"))
        }
        val notifications = RewindWorkerScenarios.postedNotifications()
        assertEquals(1, notifications.size)
        val title = notifications.first().extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        val finishedMonthName = RewindWorkerScenarios.finishedMonth().month.getDisplayName(TextStyle.FULL, Locale.getDefault())
        assertTrue("the notification should offer the $finishedMonthName playlist, got: \"$title\"", title.contains(finishedMonthName))
        val pending = notifications.first().contentIntent
        assertNotNull("the playlist notification must carry a content intent", pending)
        val contentIntent = shadowOf(pending).savedIntent
        // opens the app without extras: the user navigates to the Playlists tab
        assertEquals(MainActivity::class.java.name, contentIntent.component?.className)
        assertEquals("the worker must self-reschedule after the run", 1, reschedules.size)
    }

    @Test
    fun monthlyDoWorkSkipsWhenThePlaylistAlreadyExists() = runBlocking<Unit> {
        val name = RewindWorkerScenarios.finishedMonthlyName()
        RewindWorkerScenarios.cleanUp(name)
        RewindWorkerScenarios.seedFinishedPeriod("mth")
        // a pre-existing playlist (e.g. created by the deck pill) with its own content
        RewindWorkerScenarios.insertSong("mth_existing")
        val existingId = RewindWorkerScenarios.insertPlaylist(name)
        runBlocking {
            withContext(NzikDispatchers.DATA) {
                Database.songPlaylistMapTable.map("mth_existing", existingId)
            }
        }
        RewindWorkerScenarios.setMonthlyToggles(creation = true, notif = true)
        RewindWorkerScenarios.setPostNotificationsPermission(granted = true)
        val reschedules = mutableListOf<Context>()
        val worker = RewindWorkerScenarios.monthlyWorker(reschedules)

        val result = RewindWorkerScenarios.runWorker(worker)

        assertTrue(result is ListenableWorker.Result.Success)
        // total skip: same playlist row, original content, no notification
        assertEquals(existingId, runBlocking { Database.playlistTable.findByName(name).first()?.id })
        assertEquals(listOf("mth_existing"), runBlocking { RewindWorkerScenarios.songsIn(existingId) })
        assertEquals(0, RewindWorkerScenarios.postedNotifications().size)
        assertEquals(1, reschedules.size)
    }

    @Test
    fun monthlyDoWorkSkipsCreationWhenTheCreationToggleIsOff() {
        RewindWorkerScenarios.cleanUp(RewindWorkerScenarios.finishedMonthlyName())
        RewindWorkerScenarios.seedFinishedPeriod("mth")
        RewindWorkerScenarios.setMonthlyToggles(creation = false, notif = true)
        val reschedules = mutableListOf<Context>()
        val worker = RewindWorkerScenarios.monthlyWorker(reschedules)

        val result = RewindWorkerScenarios.runWorker(worker)

        assertTrue(result is ListenableWorker.Result.Success)
        assertEquals(null, runBlocking { Database.playlistTable.findByName(RewindWorkerScenarios.finishedMonthlyName()).first() })
        assertEquals(0, RewindWorkerScenarios.postedNotifications().size)
        // the cadence step still runs (with the gate off it cancels the pending work)
        assertEquals(1, reschedules.size)
    }

    @Test
    fun monthlyDoWorkCreatesWithoutNotificationWhenTheNotifToggleIsOff() {
        RewindWorkerScenarios.cleanUp(RewindWorkerScenarios.finishedMonthlyName())
        RewindWorkerScenarios.seedFinishedPeriod("mth")
        RewindWorkerScenarios.setMonthlyToggles(creation = true, notif = false)
        val reschedules = mutableListOf<Context>()
        val worker = RewindWorkerScenarios.monthlyWorker(reschedules)

        RewindWorkerScenarios.runWorker(worker)

        // the write goes through asyncTransaction (fire-and-forget): poll until visible
        runBlocking { RewindWorkerScenarios.awaitPlaylistVisible(RewindWorkerScenarios.finishedMonthlyName()) }
        assertEquals("the playlist is the purpose, the notification is optional", 0, RewindWorkerScenarios.postedNotifications().size)
        assertEquals(1, reschedules.size)
    }

    @Test
    fun monthlyDoWorkCreatesWithoutNotificationWhenPostNotificationsIsDenied() {
        RewindWorkerScenarios.cleanUp(RewindWorkerScenarios.finishedMonthlyName())
        RewindWorkerScenarios.seedFinishedPeriod("mth")
        RewindWorkerScenarios.setMonthlyToggles(creation = true, notif = true)
        RewindWorkerScenarios.setPostNotificationsPermission(granted = false)
        val reschedules = mutableListOf<Context>()
        val worker = RewindWorkerScenarios.monthlyWorker(reschedules)

        val result = RewindWorkerScenarios.runWorker(worker)

        assertTrue(result is ListenableWorker.Result.Success)
        // a denied POST_NOTIFICATIONS must not skip the creation (poll: fire-and-forget write)
        runBlocking { RewindWorkerScenarios.awaitPlaylistVisible(RewindWorkerScenarios.finishedMonthlyName()) }
        assertEquals(0, RewindWorkerScenarios.postedNotifications().size)
        assertEquals(1, reschedules.size)
    }

    // Yearly worker - gates and delay math

    @Test
    fun yearlyGateDefaultsOnAndFollowsTheCreationToggle() {
        val app = RuntimeEnvironment.getApplication()
        assertTrue(RewindYearlyPlaylistWorker.isYearlyPlaylistEnabled(app))
        DataStoreUtils.saveBoolean(app, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, false)
        assertFalse(RewindYearlyPlaylistWorker.isYearlyPlaylistEnabled(app))
        DataStoreUtils.saveBoolean(app, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, true)
        assertTrue(RewindYearlyPlaylistWorker.isYearlyPlaylistEnabled(app))
    }

    @Test
    fun yearlyGateIsOffWhileTheMasterIsOff() {
        val app = RuntimeEnvironment.getApplication()
        DataStoreUtils.saveBoolean(app, DataStoreUtils.KEY_REWIND_ENABLED, false)
        assertFalse(
            "the master off stops every rewind feature, the playlist workers included",
            RewindYearlyPlaylistWorker.isYearlyPlaylistEnabled(app)
        )
        DataStoreUtils.saveBoolean(app, DataStoreUtils.KEY_REWIND_ENABLED, true)
        assertTrue(RewindYearlyPlaylistWorker.isYearlyPlaylistEnabled(app))
    }

    @Test
    fun yearlyNotifGateIsOffWhenTheCreationToggleIsOff() {
        val app = RuntimeEnvironment.getApplication()
        RewindWorkerScenarios.setYearlyToggles(creation = false, notif = true)
        assertFalse(RewindYearlyPlaylistWorker.isYearlyPlaylistNotificationEnabled(app))
        RewindWorkerScenarios.setYearlyToggles(creation = true, notif = true)
        assertTrue(RewindYearlyPlaylistWorker.isYearlyPlaylistNotificationEnabled(app))
    }

    @Test
    fun yearlyDelayIsTheNextJanuaryStartAndJitterOnlyPushesLater() {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.of(2026, 9, 24, 12, 0, 0, 0, zone)
        val expected = Duration.between(now, ZonedDateTime.of(2027, 1, 1, 0, 0, 0, 0, zone)).toMillis()
        assertEquals(expected, RewindYearlyPlaylistWorker.msUntilNextYearStart(now))
        // strictly in the future even on the 1st of January itself
        val januaryFirst = ZonedDateTime.of(2026, 1, 1, 0, 0, 0, 0, zone)
        assertTrue(RewindYearlyPlaylistWorker.msUntilNextYearStart(januaryFirst) > 0)
        assertEquals(10_000L, RewindYearlyPlaylistWorker.applyJitter(5_000L, 5_000L))
        assertEquals(0L, RewindYearlyPlaylistWorker.applyJitter(-50_000L, 10_000L))
    }

    // Yearly worker - doWork

    @Test
    fun yearlyDoWorkCreatesTheFinishedYearPlaylistAndPostsTheNotification() {
        RewindWorkerScenarios.cleanUp(RewindWorkerScenarios.finishedYearlyName())
        RewindWorkerScenarios.seedFinishedYear()
        RewindWorkerScenarios.setYearlyToggles(creation = true, notif = true)
        RewindWorkerScenarios.setPostNotificationsPermission(granted = true)
        val reschedules = mutableListOf<Context>()
        val worker = RewindWorkerScenarios.yearlyWorker(reschedules)

        val result = RewindWorkerScenarios.runWorker(worker)

        assertTrue(result is ListenableWorker.Result.Success)
        runBlocking {
            RewindWorkerScenarios.awaitPlaylistContaining(RewindWorkerScenarios.finishedYearlyName(), listOf("yr_seed_a", "yr_seed_b"))
        }
        val notifications = RewindWorkerScenarios.postedNotifications()
        assertEquals(1, notifications.size)
        val title = notifications.first().extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        assertTrue(
            "the notification should mention the finished year, got: \"$title\"",
            title.contains(RewindWorkerScenarios.finishedYear().toString())
        )
        assertEquals(1, reschedules.size)
    }

    @Test
    fun yearlyDoWorkSkipsCreationWhenTheCreationToggleIsOff() {
        RewindWorkerScenarios.cleanUp(RewindWorkerScenarios.finishedYearlyName())
        RewindWorkerScenarios.seedFinishedYear()
        RewindWorkerScenarios.setYearlyToggles(creation = false, notif = true)
        val reschedules = mutableListOf<Context>()
        val worker = RewindWorkerScenarios.yearlyWorker(reschedules)

        val result = RewindWorkerScenarios.runWorker(worker)

        assertTrue(result is ListenableWorker.Result.Success)
        assertEquals(null, runBlocking { Database.playlistTable.findByName(RewindWorkerScenarios.finishedYearlyName()).first() })
        assertEquals(0, RewindWorkerScenarios.postedNotifications().size)
        assertEquals(1, reschedules.size)
    }

    @Test
    fun yearlyDoWorkCreatesWithoutNotificationWhenPostNotificationsIsDenied() {
        RewindWorkerScenarios.cleanUp(RewindWorkerScenarios.finishedYearlyName())
        RewindWorkerScenarios.seedFinishedYear()
        RewindWorkerScenarios.setYearlyToggles(creation = true, notif = true)
        RewindWorkerScenarios.setPostNotificationsPermission(granted = false)
        val reschedules = mutableListOf<Context>()
        val worker = RewindWorkerScenarios.yearlyWorker(reschedules)

        RewindWorkerScenarios.runWorker(worker)

        // a denied POST_NOTIFICATIONS must not skip the creation (poll: fire-and-forget write)
        runBlocking { RewindWorkerScenarios.awaitPlaylistVisible(RewindWorkerScenarios.finishedYearlyName()) }
        assertEquals(0, RewindWorkerScenarios.postedNotifications().size)
        assertEquals(1, reschedules.size)
    }

    // Post-import regeneration

    @Test
    fun generatedNameQueryIgnoresUserCopiesAndRejectsMismatchedSourceIds() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            DatabaseInitializer::class.java,
        ).build()
        try {
            val table = db.playlistTable
            val prefix = RewindPlaylists.GENERATED_SOURCE_PREFIX
            val first = RewindPlaylists.yearlyName(2025)
            val second = RewindPlaylists.yearlyName(2023)
            val custom = RewindPlaylists.yearlyName(2022)
            table.insert(Playlist(name = first))
            table.insert(Playlist(name = first, browseId = prefix + first))
            table.insert(Playlist(name = custom, browseId = prefix + second))
            table.insert(Playlist(name = custom, browseId = prefix.lowercase() + custom))
            table.insert(Playlist(name = custom, browseId = prefix + custom + "-copy"))
            table.insert(Playlist(name = second, browseId = prefix + second))
            table.insert(Playlist(name = first, browseId = prefix + first))
            assertEquals(listOf(first, second), table.generatedNames(prefix))
        } finally {
            db.close()
        }
    }

    @Test
    fun postImportRegeneratesEveryExistingRewindType() = runBlocking {
        // three existing rewind playlists with stale content (windows picked in the
        // distant past, in different years, so they cannot collide with the other

        // tests' seeded events - and the monthly window cannot fall inside the yearly one)
        val monthlyName = RewindPlaylists.monthlyName(2023, 3)
        val yearlyName = RewindPlaylists.yearlyName(2024)
        val alltimeName = RewindPlaylists.ALLTIME_NAME
        RewindWorkerScenarios.insertSong("imp_old_m")
        RewindWorkerScenarios.insertSong("imp_old_y")
        RewindWorkerScenarios.insertSong("imp_old_a")
        val oldMonthlyId = RewindWorkerScenarios.insertPlaylist(monthlyName, generated = true)
        val oldYearlyId = RewindWorkerScenarios.insertPlaylist(yearlyName, generated = true)
        val oldAlltimeId = RewindWorkerScenarios.insertPlaylist(alltimeName, generated = true)
        // a regular (non-rewind) playlist: the job must leave it alone
        RewindWorkerScenarios.insertSong("imp_custom")
        val customId = RewindWorkerScenarios.insertPlaylist("my custom playlist")
        // Room blocking DAOs must stay off the test thread (Room main-thread guard)
        withContext(NzikDispatchers.DATA) {
            Database.songPlaylistMapTable.map("imp_old_m", oldMonthlyId)
            Database.songPlaylistMapTable.map("imp_old_y", oldYearlyId)
            Database.songPlaylistMapTable.map("imp_old_a", oldAlltimeId)
            Database.songPlaylistMapTable.map("imp_custom", customId)
        }

        // the "imported history": new events in each window
        RewindWorkerScenarios.insertSong("imp_new_m")
        RewindWorkerScenarios.insertSong("imp_new_y")
        RewindWorkerScenarios.insertSong("imp_new_a")
        val (mFrom, _) = RewindPlaylists.windowFor(monthlyName)!! // name built from a real date: non-null
        val (yFrom, _) = RewindPlaylists.windowFor(yearlyName)!! // name built from a real date: non-null
        withContext(NzikDispatchers.DATA) {
            Database.eventTable.insertIgnore(Event(songId = "imp_new_m", timestamp = mFrom + 60_000, playTime = 800_000))
            Database.eventTable.insertIgnore(Event(songId = "imp_new_y", timestamp = yFrom + 60_000, playTime = 700_000))
            Database.eventTable.insertIgnore(Event(songId = "imp_new_a", timestamp = 1_577_836_800_000, playTime = 900_000))
        }

        val result = RewindWorkerScenarios.runWorker(RewindWorkerScenarios.postImportWorker())

        assertTrue(result is ListenableWorker.Result.Success)
        // the writes go through asyncTransaction (fire-and-forget): poll the settled content
        val newMonthlyId = RewindWorkerScenarios.awaitPlaylistContaining(monthlyName, listOf("imp_new_m"))
        val newYearlyId = RewindWorkerScenarios.awaitPlaylistContaining(yearlyName, listOf("imp_new_y"))
        val newAlltimeId = RewindWorkerScenarios.awaitPlaylistContaining(alltimeName, listOf("imp_new_a", "imp_new_m", "imp_new_y"))
        assertTrue("the monthly playlist was recreated, not updated in place", oldMonthlyId != newMonthlyId)
        assertTrue("the yearly playlist was recreated, not updated in place", oldYearlyId != newYearlyId)
        assertTrue("the alltime playlist was recreated, not updated in place", oldAlltimeId != newAlltimeId)
        assertEquals("only the imported history of that month", listOf("imp_new_m"), RewindWorkerScenarios.songsIn(newMonthlyId))
        assertEquals("only the imported history of that year", listOf("imp_new_y"), RewindWorkerScenarios.songsIn(newYearlyId))
        // alltime = the whole imported history (other tests may have seeded more events
        // in the shared [0, now] window, so containment + relative top order are asserted)
        val alltimeSongs = RewindWorkerScenarios.songsIn(newAlltimeId)
        assertTrue(alltimeSongs.contains("imp_new_a"))
        assertTrue(alltimeSongs.contains("imp_new_m"))
        assertTrue(alltimeSongs.contains("imp_new_y"))
        assertTrue("alltime keeps the top order (900s > 800s > 700s)", alltimeSongs.indexOf("imp_new_a") < alltimeSongs.indexOf("imp_new_m"))
        assertTrue("alltime keeps the top order (800s > 700s)", alltimeSongs.indexOf("imp_new_m") < alltimeSongs.indexOf("imp_new_y"))
        assertEquals("a non-rewind playlist is untouched", listOf("imp_custom"), RewindWorkerScenarios.songsIn(customId))
    }

    // JUnit is synchronous, while the worker and Room queries require a coroutine.
    @Test
    fun postImportRefreshesHiddenOwnedSnapshots() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        DataStoreUtils.saveBoolean(app, DataStoreUtils.KEY_REWIND_ENABLED, false)
        val name = RewindPlaylists.monthlyName(2023, 4)
        val (from, _) = requireNotNull(RewindPlaylists.windowFor(name))
        RewindWorkerScenarios.insertSong("hidden_old")
        RewindWorkerScenarios.insertSong("hidden_new")
        val oldId = RewindWorkerScenarios.insertPlaylist(name, generated = true)
        val userId = RewindWorkerScenarios.insertPlaylist(name)

        withContext(NzikDispatchers.DATA) {
            Database.songPlaylistMapTable.map("hidden_old", oldId)
            Database.songPlaylistMapTable.map("hidden_old", userId)
            Database.eventTable.insertIgnore(Event(songId = "hidden_new", timestamp = from + 1, playTime = 8000))
        }

        assertTrue(RewindWorkerScenarios.runWorker(RewindWorkerScenarios.postImportWorker()) is ListenableWorker.Result.Success)

        val updated = Database.playlistTable.findByBrowseId(RewindPlaylists.generatedSourceId(name)).first()
        assertEquals(listOf("hidden_new"), RewindWorkerScenarios.songsIn(requireNotNull(updated).id))
        assertEquals(listOf("hidden_old"), RewindWorkerScenarios.songsIn(userId))
        assertFalse(RewindPlaylists.visibility(app).visibleInLibrary(name))
    }

    @Test
    fun postImportLeavesDeletedPlaylistsDeleted() = runBlocking {
        val name = RewindPlaylists.monthlyName(2022, 5)
        RewindWorkerScenarios.cleanUp(name)
        RewindWorkerScenarios.insertSong("imp_keep_new")
        val (from, _) = RewindPlaylists.windowFor(name)!! // name built from a real date: non-null
        withContext(NzikDispatchers.DATA) {
            Database.eventTable.insertIgnore(Event(songId = "imp_keep_new", timestamp = from + 60_000, playTime = 60_000))
        }

        // first run: the playlist exists, so it is regenerated
        RewindWorkerScenarios.insertPlaylist(name, generated = true)
        RewindWorkerScenarios.runWorker(RewindWorkerScenarios.postImportWorker())
        RewindWorkerScenarios.awaitPlaylistContaining(name, listOf("imp_keep_new")) // regenerated: the new content is visible

        // the user deletes it: a second run must not resurrect it
        withContext(NzikDispatchers.DATA) {
            val playlist = Database.playlistTable.findByName(name).first()!! // just verified above
            Database.songPlaylistMapTable.clear(playlist.id)
            Database.playlistTable.delete(playlist)
        }
        RewindWorkerScenarios.runWorker(RewindWorkerScenarios.postImportWorker())

        assertEquals("the auto never recreates deleted rewind playlists", null, RewindWorkerScenarios.playlistIdNow(name))
    }

    @Test
    fun postImportRetriesWhenTheDatabaseIsClosed() {
        // the import closes the database before the app restarts: a live run would hit the
        // dead Room singleton, so the run must retry and survive the restart (noted

        // deviation from the frozen spec - guarded, not crashable)
        val field = Database::class.java.getDeclaredField("isClosed")
        field.isAccessible = true
        try {
            field.setBoolean(Database, true)
            val result = RewindWorkerScenarios.runWorker(RewindWorkerScenarios.postImportWorker())
            assertTrue("a closed database must make the run retry, not fail", result is ListenableWorker.Result.Retry)
        } finally {
            field.setBoolean(Database, false)
        }
    }

    // Helpers

}
