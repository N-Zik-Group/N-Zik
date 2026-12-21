package app.n_zik.android.data.downloads.services

import java.text.NumberFormat
import java.util.Locale

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import android.os.Looper
import androidx.core.app.AppLocalesStorageHelper
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadProgress
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.test.core.app.ApplicationProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.justRun
import io.mockk.verify
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.allowMobileDownloadsKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.R
import app.n_zik.android.awaitLibraryReady
import app.n_zik.android.data.backup.startup.isLibraryReady
import app.n_zik.android.integration.audiobar.utils.WaveformExtractor
import app.n_zik.android.core.notifications.channelId
import app.n_zik.android.data.downloads.utils.startup.DOWNLOAD_STARTUP_HOLD
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.offline.OfflineDownloadPause

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DownloadNotificationLifecycleTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val download = Download(
        DownloadRequest.Builder("track", Uri.parse("https://example.com/track"))
            .setData("Track title".encodeToByteArray()).build(),
        Download.STATE_QUEUED, 0L, 0L, 100L,
        Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE
    )

    @After
    fun tearDown() {
        // Media3 caches the first service manager across Robolectric tests.
        DownloadService.clearDownloadManagerHelpers()
        MyDownloadHelper.resetBatch()
        context.preferences.edit().remove(allowMobileDownloadsKey).commit()
        unmockkAll()
    }

    @Test
    fun `listener retains only application and posts resume after service destruction`() {
        val controller = Robolectric.buildService(TestService::class.java).create()
        val listener = MyDownloadService.TerminalStateNotificationHelper(controller.get(), 8990)
        val contextField = listener.javaClass.getDeclaredField("context").apply { isAccessible = true }
        assertSame(context.applicationContext, contextField.get(listener))
        controller.destroy()
        MyDownloadHelper.startBatchDownload(4)
        val manager = mockk<DownloadManager> {
            every { currentDownloads } returns listOf(download)
            every { downloadsPaused } returns true
        }

        listener.onIdle(manager)

        val notification = shadowOf(notifications).getNotification(8991)
        assertNotNull(notification)
        assertEquals(100, notification.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertTrue(notification.extras.getString(Notification.EXTRA_SUB_TEXT).orEmpty()
            .startsWith(context.getString(R.string.downloads_progress, 0, 4)))
        assertFalse(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(listOf(DownloadService.ACTION_RESUME_DOWNLOADS, MyDownloadService.ACTION_CANCEL_ONGOING),
            notification.actions.map { shadowOf(it.actionIntent).savedIntent.action })
        assertNull(shadowOf(notifications).getNotification(8990))
    }

    @Test
    fun `active progress keeps action identities and removes paused notification`() {
        val builder = DownloadProgressNotification(context)
        notifications.notify(8991, builder.build(listOf(download), true, 4, 2))
        val notification = builder.build(listOf(download), false, 4, 2)

        assertNull(shadowOf(notifications).getNotification(8991))
        assertEquals(channelId(MyDownloadHelper.DOWNLOAD_NOTIFICATION_CHANNEL_ID, getActiveProfile(context)), notification.channelId)
        assertEquals("Track title", notification.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(0, notification.extras.getInt(Notification.EXTRA_PROGRESS))
        assertTrue(notification.extras.getString(Notification.EXTRA_SUB_TEXT).orEmpty()
            .startsWith(context.getString(R.string.downloads_progress, 2, 4)))
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(listOf(DownloadService.ACTION_PAUSE_DOWNLOADS,
            MyDownloadService.ACTION_CANCEL_ONGOING),
            notification.actions.map { shadowOf(it.actionIntent).savedIntent.action })
        assertEquals(listOf(3, 1), notification.actions.map { shadowOf(it.actionIntent).requestCode })
        assertTrue(notification.actions.all {
            shadowOf(it.actionIntent).savedIntent.component?.className == MyDownloadService::class.java.name
        })
    }

    @Test
    @Config(sdk = [32], qualifiers = "en")
    fun `foreground download text and percent follow the saved app language`() {
        val previous = AppLocalesStorageHelper.readLocales(context)
        try {
            AppLocalesStorageHelper.persistLocales(context, "fr")
            val notification = DownloadProgressNotification(context).build(listOf(download), false, 0, 0)
            val percent = NumberFormat.getPercentInstance(Locale.FRENCH).format(0)
            assertEquals("1 en cours ($percent)", notification.extras.getString(Notification.EXTRA_SUB_TEXT))
            assertEquals("Annuler", notification.actions[1].title.toString())
            assertEquals(1, shadowOf(notification.actions[1].actionIntent).requestCode)
        } finally {
            AppLocalesStorageHelper.persistLocales(context, previous)
        }
    }

    @Test
    fun `empty idle clears progress and batch but preserves the profile pause flag`() {
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns context
        MyDownloadHelper.startBatchDownload(3)
        val target = checkNotNull(ProfileDownloadCommands.capture(context))
        target.setPaused(context, true)
        val builder = DownloadProgressNotification(context)
        notifications.notify(8989, builder.build(emptyList(), true, 3, 0))
        notifications.notify(8991, builder.build(emptyList(), true, 3, 0))
        val manager = mockk<DownloadManager> {
            every { currentDownloads } returns emptyList()
            every { downloadsPaused } returns true
        }

        MyDownloadService.TerminalStateNotificationHelper(context, 8990).onIdle(manager)

        assertNull(shadowOf(notifications).getNotification(8989))
        assertNull(shadowOf(notifications).getNotification(8991))
        assertEquals(0, MyDownloadHelper.batchTotal)
        assertTrue(target.isPaused(context))
    }

    @Test
    fun `startup rebuilds paused controls from the retained queue and withdraws obsolete controls`() {
        val target = checkNotNull(ProfileDownloadCommands.capture(context))
        val progress = DownloadProgressNotification(context)
        val held = Download(download.request, Download.STATE_STOPPED, 0L, 0L, 100L,
            DOWNLOAD_STARTUP_HOLD, Download.FAILURE_REASON_NONE)
        val removing = Download(download.request, Download.STATE_REMOVING, 0L, 0L, 100L,
            Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)

        progress.reconcilePaused(listOf(held), isPaused = true, total = 0, completed = 0)

        val notification = shadowOf(notifications).getNotification(PAUSED_DOWNLOAD_NOTIFICATION_ID)
        val action = shadowOf(notification.actions.first().actionIntent)
        assertEquals(0, action.requestCode)
        assertEquals(DownloadService.ACTION_RESUME_DOWNLOADS, action.savedIntent.action)
        assertTrue(target.matches(action.savedIntent))

        val independentlyStopped = Download(download.request.copyWithId("stopped"), Download.STATE_STOPPED,
            0L, 0L, 100L, 11, Download.FAILURE_REASON_NONE)
        progress.reconcilePaused(listOf(removing, independentlyStopped), isPaused = true, total = 0, completed = 0)

        assertNull(shadowOf(notifications).getNotification(PAUSED_DOWNLOAD_NOTIFICATION_ID))
    }

    @Test
    fun `service startup waits for both cleanups before attaching Media3 and draining starts`() {
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        mockkStatic("app.n_zik.android.data.backup.startup.LibraryStartupWorkerGateKt")
        every { appContext() } returns context
        every { any<Context>().isLibraryReady() } returns true
        mockkObject(MyDownloadHelper)
        val policy = OfflineDownloadPause(false)
        val target = checkNotNull(ProfileDownloadCommands.capture(context))
        target.setPaused(context, false)
        val manager = mockk<DownloadManager>(relaxed = true)
        every { manager.downloadsPaused } returns true
        every { manager.isInitialized } returns true
        every { manager.currentDownloads } returns emptyList()
        every { MyDownloadHelper.getDownloadManager(any()) } returns manager
        every { MyDownloadHelper.activeCleanup } answers { policy.takeIf { it.cleaning } }
        every { MyDownloadHelper.isBoundDownloadOwner(target) } returns true
        val main = shadowOf(Looper.getMainLooper())
        val first = policy.holdForCleanup(manager) { true }
        val last = policy.holdForCleanup(manager) { true }
        val controller = Robolectric.buildService(MyDownloadService::class.java).create()
        try {
            val service = controller.get()
            val command = target.intent(context, MyDownloadService.ACTION_RESTORE_QUEUE)
            assertEquals(Service.START_REDELIVER_INTENT, service.onStartCommand(command, 0, 1))
            main.idle()
            first.close()
            main.idle()
            verify(exactly = 0) { manager.resumeDownloads() }
            last.close()
            main.idle()
            verify(exactly = 1) { manager.resumeDownloads() }
            val startId = DownloadService::class.java.getDeclaredField("lastStartId").apply { isAccessible = true }
            assertEquals(1, startId.getInt(service))
        } finally {
            controller.destroy()
            first.close()
            last.close()
        }
    }

    @Test
    fun `ordinary online resume reaches Media3 without a cleanup`() = verifyServiceResume(cleaning = false)

    @Test
    fun `automatic restore respects pause and explicit resume releases only the startup hold`() =
        verifyServiceResume(cleaning = true)

    private fun verifyServiceResume(cleaning: Boolean) {
        context.preferences.edit().putBoolean(allowMobileDownloadsKey, true).commit()
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        mockkStatic("app.n_zik.android.data.backup.startup.LibraryStartupWorkerGateKt")
        every { appContext() } returns context
        every { any<Context>().isLibraryReady() } returns true
        mockkObject(MyDownloadHelper)
        val target = checkNotNull(ProfileDownloadCommands.capture(context))
        target.setPaused(context, true)
        val held = Download(download.request, Download.STATE_STOPPED, 0L, 0L, 100L,
            DOWNLOAD_STARTUP_HOLD, Download.FAILURE_REASON_NONE)
        val stopped = Download(download.request.copyWithId("stopped"), Download.STATE_STOPPED, 0L, 0L, 100L,
            11, Download.FAILURE_REASON_NONE)
        val manager = mockk<DownloadManager>(relaxed = true) {
            every { isInitialized } returns true
            every { currentDownloads } returns listOf(held, stopped)
        }
        every { MyDownloadHelper.getDownloadManager(any()) } returns manager
        every { MyDownloadHelper.isBoundDownloadOwner(target) } returns true
        val policy = OfflineDownloadPause(false)
        every { MyDownloadHelper.offlinePause } returns policy
        every { manager.downloadsPaused } returns true
        val controller = Robolectric.buildService(MyDownloadService::class.java).create()
        try {
            val service = controller.get()
            service.onStartCommand(target.intent(context, MyDownloadService.ACTION_RESTORE_QUEUE), 0, 1)
            verify(exactly = 1) { manager.pauseDownloads() }
            verify(exactly = 0) { manager.setStopReason(any(), any()) }
            assertTrue(target.isPaused(context))

            // Ignore the resume issued by Media3 during service creation.
            clearMocks(manager, answers = false)
            val resume = target.intent(context, DownloadService.ACTION_RESUME_DOWNLOADS)
            if (cleaning) {
                val outer = policy.holdForCleanup(manager) { !target.isPaused(context) }
                val inner = policy.holdForCleanup(manager) { !target.isPaused(context) }
                service.onStartCommand(resume, 0, 2)
                inner.close()
                inner.close()
                verify(exactly = 0) { manager.resumeDownloads() }
                outer.close()
            } else {
                service.onStartCommand(resume, 0, 2)
            }
            verify(exactly = 1) { manager.resumeDownloads() }

            verify(exactly = 1) { manager.setStopReason("track", Download.STOP_REASON_NONE) }
            verify(exactly = 0) { manager.setStopReason("stopped", any()) }
            assertFalse(target.isPaused(context))
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `service-only restart releases eligible work for its bound unpaused owner`() {
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        mockkStatic("app.n_zik.android.data.backup.startup.LibraryStartupWorkerGateKt")
        every { appContext() } returns context
        every { any<Context>().isLibraryReady() } returns true
        mockkObject(MyDownloadHelper)
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val held = Download(download.request, Download.STATE_STOPPED, 0L, 0L, 100L,
            DOWNLOAD_STARTUP_HOLD, Download.FAILURE_REASON_NONE)
        val stopped = Download(download.request.copyWithId("stopped"), Download.STATE_STOPPED, 0L, 0L, 100L,
            11, Download.FAILURE_REASON_NONE)
        val manager = mockk<DownloadManager>(relaxed = true) {
            every { isInitialized } returns true
            every { currentDownloads } returns listOf(held, stopped)
        }
        every { MyDownloadHelper.getDownloadManager(any()) } returns manager
        every { MyDownloadHelper.isBoundDownloadOwner(owner) } returns false
        val controller = Robolectric.buildService(MyDownloadService::class.java).create()
        try {
            val service = controller.get()
            val restart = Intent("androidx.media3.exoplayer.downloadService.action.RESTART")
            service.onStartCommand(restart, 0, 1)
            verify(exactly = 0) { manager.setStopReason(any(), any()) }

            every { MyDownloadHelper.isBoundDownloadOwner(owner) } returns true
            owner.setPaused(context, true)
            service.onStartCommand(null, 0, 2)
            verify(exactly = 0) { manager.setStopReason(any(), any()) }

            owner.setPaused(context, false)
            service.onStartCommand(owner.intent(context, DownloadService.ACTION_REMOVE_ALL_DOWNLOADS), 0, 3)
            verify(exactly = 0) { manager.setStopReason(any(), any()) }

            service.onStartCommand(restart, 0, 4)
            verify(exactly = 1) { manager.setStopReason("track", Download.STOP_REASON_NONE) }
            verify(exactly = 0) { manager.setStopReason("stopped", any()) }
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `completion still posts once at terminal id and clears its counters`() {
        mockkObject(WaveformExtractor)
        justRun { WaveformExtractor.deleteWaveform(any(), any()) }
        val manager = mockk<DownloadManager> {
            every { currentDownloads } returns listOf(download)
            every { downloadsPaused } returns true
        }
        val completed = Download(download.request, Download.STATE_COMPLETED, 0L, 0L,
            100L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
        val listener = MyDownloadService.TerminalStateNotificationHelper(context, 8990)

        listener.onDownloadChanged(manager, completed, null)
        listener.onIdle(manager)

        val terminal = shadowOf(notifications).getNotification(8990)
        assertNotNull(terminal)
        assertEquals(context.getString(R.string.downloads_completed, 1),
            terminal.extras.getString(Notification.EXTRA_TEXT))
        verify(exactly = 1) { WaveformExtractor.deleteWaveform(context.applicationContext, "track") }
        notifications.cancel(8990)
        listener.onIdle(manager)
        assertNull(shadowOf(notifications).getNotification(8990))
        assertNotNull(shadowOf(notifications).getNotification(8991))
    }

    @Test
    fun `cancel is routed through the bound profile and legacy remove all cannot dispatch it`() {
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        mockkStatic("app.n_zik.android.data.backup.startup.LibraryStartupWorkerGateKt")
        every { appContext() } returns context
        every { any<Context>().isLibraryReady() } returns true
        mockkObject(MyDownloadHelper)
        val owner = checkNotNull(ProfileDownloadCommands.capture(context))
        val manager = mockk<DownloadManager>(relaxed = true)
        every { MyDownloadHelper.getDownloadManager(any()) } returns manager
        justRun { MyDownloadHelper.cancelNotificationDownloads(context, owner) }

        val controller = Robolectric.buildService(MyDownloadService::class.java).create()
        try {
            val service = controller.get()
            val valid = owner.intent(context, MyDownloadService.ACTION_CANCEL_ONGOING)
            service.onStartCommand(valid, 0, 1)
            service.onStartCommand(Intent(valid).setData(Uri.parse("nzik-download://profile/stale")), 0, 2)
            service.onStartCommand(owner.intent(context, DownloadService.ACTION_REMOVE_ALL_DOWNLOADS), 0, 3)

            verify(exactly = 1) { MyDownloadHelper.cancelNotificationDownloads(context, owner) }
            verify(exactly = 0) { manager.removeDownload(any()) }
            verify(exactly = 0) { manager.removeAllDownloads() }
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `unknown length leaves byte progress indeterminate with or without a batch count`() {
        val builder = DownloadProgressNotification(context)
        val outstanding = listOf(download, withBytes(-1L, 4_000_000L))
        val unknown = builder.build(outstanding, false, 0, 0).extras
        val batch = builder.build(outstanding, true, 5, 2).extras
        val zero = builder.build(listOf(withBytes(0L, 4L)), false, 0, 0).extras

        assertEquals(context.getString(R.string.downloads_in_progress, 2), unknown.getString(Notification.EXTRA_SUB_TEXT))
        assertEquals(context.getString(R.string.downloads_progress, 2, 5), batch.getString(Notification.EXTRA_SUB_TEXT))
        for (extras in listOf(unknown, batch, zero)) {
            assertTrue(extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
            assertEquals(0, extras.getInt(Notification.EXTRA_PROGRESS))
        }
    }

    @Test
    fun `known byte progress bounds invalid per-track totals and handles Long sums`() {
        val builder = DownloadProgressNotification(context)
        val outstanding = listOf(withBytes(Long.MAX_VALUE, Long.MIN_VALUE), withBytes(Long.MAX_VALUE, Long.MAX_VALUE))
        val progress = builder.build(outstanding, false, 0, 0).extras
        val clamped = builder.build(listOf(withBytes(40L, 90L)), false, 0, 0).extras

        assertFalse(progress.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
        assertEquals(100, progress.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertEquals(50, progress.getInt(Notification.EXTRA_PROGRESS))
        assertEquals(100, clamped.getInt(Notification.EXTRA_PROGRESS))
    }

    private fun withBytes(length: Long, bytes: Long): Download =
        Download(download.request, Download.STATE_QUEUED, 0L, 0L, length, Download.STOP_REASON_NONE,
            Download.FAILURE_REASON_NONE, DownloadProgress().apply { bytesDownloaded = bytes })

    @Test
    fun `stale remove all preserves startup commands and updates Media3 start bookkeeping`() {
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        mockkStatic("app.n_zik.android.MainApplicationKt")
        mockkStatic("app.n_zik.android.data.backup.startup.LibraryStartupWorkerGateKt")
        every { appContext() } returns context
        val readiness = CompletableDeferred<Unit>()
        every { any<Context>().isLibraryReady() } answers { readiness.isCompleted }
        coEvery { any<Context>().awaitLibraryReady() } coAnswers { readiness.await() }

        mockkObject(MyDownloadHelper)
        val manager = mockk<DownloadManager>(relaxed = true)
        justRun { MyDownloadHelper.cancelNotificationDownloads(context, any()) }
        every { MyDownloadHelper.getDownloadManager(any()) } returns manager

        val controller = Robolectric.buildService(MyDownloadService::class.java).create()
        val service = controller.get()
        val mainLooper = shadowOf(Looper.getMainLooper())
        val target = checkNotNull(ProfileDownloadCommands.capture(context))
        val command = target.intent(context, MyDownloadService.ACTION_CANCEL_ONGOING)
        val stale = target.intent(context, DownloadService.ACTION_REMOVE_ALL_DOWNLOADS)
        val media3StartId = DownloadService::class.java.getDeclaredField("lastStartId").apply { isAccessible = true }

        try {
            mainLooper.idle()
            assertEquals(Service.START_REDELIVER_INTENT, service.onStartCommand(command, 0, 1))
            assertEquals(Service.START_REDELIVER_INTENT, service.onStartCommand(stale, 0, 2))
            verify(exactly = 0) { MyDownloadHelper.getDownloadManager(any()) }
            verify(exactly = 0) { MyDownloadHelper.cancelNotificationDownloads(context, target) }

            readiness.complete(Unit)
            mainLooper.idle()
            verify(exactly = 1) { manager.resumeDownloads() }
            verify(exactly = 1) { MyDownloadHelper.cancelNotificationDownloads(context, target) }
            assertEquals(2, media3StartId.getInt(service))

            service.onStartCommand(stale, 0, 3)

            assertEquals(3, media3StartId.getInt(service))
            verify(exactly = 0) { manager.removeAllDownloads() }
        } finally {
            controller.destroy()
        }
    }

    class TestService : Service() {
        override fun onBind(intent: Intent?): IBinder? = null
    }
}
