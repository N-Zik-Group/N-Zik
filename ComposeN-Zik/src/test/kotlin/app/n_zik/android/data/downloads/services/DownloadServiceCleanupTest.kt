package app.n_zik.android.data.downloads.services

import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.offline.Downloader
import androidx.media3.exoplayer.scheduler.Requirements
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.allowMobileDownloadsKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.downloads.network.downloadNetworkBlocked
import app.n_zik.android.data.backup.startup.isLibraryReady
import app.n_zik.android.data.downloads.startup.DOWNLOAD_STARTUP_HOLD
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.offline.OfflineDownloadPause

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DownloadServiceCleanupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val provider = StandaloneDatabaseProvider(context)
    private val disk = DefaultDownloadIndex(provider)
    private val starts = LinkedBlockingQueue<String>()
    private val main = shadowOf(Looper.getMainLooper())
    private val policy = OfflineDownloadPause(false)
    private val binding = MyDownloadHelper::class.java.getDeclaredField("managerBinding")
        .apply { isAccessible = true }.get(MyDownloadHelper)
    private val pauseField = binding.javaClass.getDeclaredField("offlinePause").apply { isAccessible = true }
    private val previous = pauseField.get(binding)
    private lateinit var owner: ProfileDownloadCommands
    private lateinit var manager: DownloadManager

    @Before
    fun setup() {
        context.preferences.edit().putBoolean(allowMobileDownloadsKey, true).commit()
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        mockkStatic("app.n_zik.android.data.backup.startup.LibraryStartupWorkerGateKt")
        every { appContext() } returns context
        every { any<Context>().isLibraryReady() } returns true
        owner = checkNotNull(ProfileDownloadCommands.capture(context))
        owner.setPaused(context, false)
        for ((id, reason) in listOf("held" to DOWNLOAD_STARTUP_HOLD, "other" to 17)) {
            val request = DownloadRequest.Builder(id, Uri.parse("https://example.com/$id")).build()
            disk.putDownload(Download(request, Download.STATE_STOPPED, 1L, 2L, 100L, reason, Download.FAILURE_REASON_NONE))
        }
        manager = DownloadManager(context, disk) { request ->
            starts.add(request.id)
            mockk<Downloader>(relaxed = true)
        }
        manager.requirements = Requirements(0)
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!manager.isInitialized && System.nanoTime() < deadline) {
            main.idle()
            Thread.sleep(5)
        }
        assertTrue(manager.isInitialized)
        // Install the policy in the binding so both production getters run unchanged.
        pauseField.set(binding, policy)
        mockkObject(MyDownloadHelper)
        every { MyDownloadHelper.getDownloadManager(any()) } returns manager
        justRun { MyDownloadHelper.cancelQualityReplacements(manager, "other") }
        every { MyDownloadHelper.isBoundDownloadOwner(owner) } returns true
    }

    @After
    fun release() {
        context.preferences.edit().remove(allowMobileDownloadsKey).commit()
        DownloadService.clearDownloadManagerHelpers()
        unmockkAll()
        pauseField.set(binding, previous)
        if (::manager.isInitialized) manager.release()
        provider.close()
    }

    @Test
    fun `pause during startup survives release of the final cleanup`() = checkPause()

    @Test
    fun `stop reason is applied without briefly resuming a mixed queue`() = checkPause(mixed = true)

    @Test
    fun `removal during pause does not wake the download queue`() = checkPause(remove = true)

    @Test
    fun `resume after pause in the same cleanup is honored`() = checkPause(resumeBeforeRelease = true)

    @Test
    fun `a newer start delivered to the same service after conditional stop is processed`() =
        checkPause(lateResume = true)

    @Test
    fun `last pause supersedes an earlier resume during cleanup`() = checkPause(pauseAgain = true)

    @Test
    fun `rejected removal still counts as the latest service start`() = checkPause(unowned = true)

    private fun checkPause(
        pauseAgain: Boolean = false,
        unowned: Boolean = false,
        mixed: Boolean = false,
        resumeBeforeRelease: Boolean = false,
        lateResume: Boolean = false,
        remove: Boolean = false,
    ) {
        manager.resumeDownloads()
        val first = MyDownloadHelper.offlinePause.holdForCleanup(manager) { !owner.isPaused(context) }
        val last = MyDownloadHelper.offlinePause.holdForCleanup(manager) { !owner.isPaused(context) }
        assertSame(policy, MyDownloadHelper.activeCleanup)
        val transitions = mutableListOf<Boolean>()
        manager.addListener(object : DownloadManager.Listener {
            override fun onDownloadsPausedChanged(downloadManager: DownloadManager, downloadsPaused: Boolean) {
                transitions.add(downloadsPaused)
            }
        })
        val controller = Robolectric.buildService(MyDownloadService::class.java).create()
        try {
            val service = controller.get()
            val restore = owner.intent(context, MyDownloadService.ACTION_RESTORE_QUEUE)
                .putExtra(DownloadService.KEY_FOREGROUND, true)
            service.onStartCommand(restore, 0, 1)
            assertEquals(FOREGROUND_NOTIFICATION_ID, shadowOf(service).lastForegroundNotificationId)
            main.idle()
            first.close()
            assertSame(policy, MyDownloadHelper.activeCleanup)
            service.onStartCommand(owner.intent(context, DownloadService.ACTION_PAUSE_DOWNLOADS), 0, 2)
            assertTrue(owner.isPaused(context))
            val resume = owner.intent(context, DownloadService.ACTION_RESUME_DOWNLOADS)
            sendInterleavedCommands(service, mixed, remove, unowned)
            if (resumeBeforeRelease || pauseAgain) service.onStartCommand(resume, 0, 3)
            if (pauseAgain) service.onStartCommand(owner.intent(context, DownloadService.ACTION_PAUSE_DOWNLOADS), 0, 4)
            last.close()
            assertTrue(manager.downloadsPaused)
            main.idle()
            assertNull(MyDownloadHelper.activeCleanup)
            if (!resumeBeforeRelease) {
                assertHeldWhilePaused(service, transitions, remove, pauseAgain, mixed, unowned)
            }
            assertInterleavedEffects(mixed, remove, transitions)
            if (lateResume) {
                service.onStartCommand(resume, 0, 3)
                main.idle()
            }
            if (lateResume || resumeBeforeRelease) {
                assertFalse(owner.isPaused(context))
                assertFalse(manager.downloadsPaused)
                assertEquals("held", starts.poll(5, TimeUnit.SECONDS))
                assertEquals(17, disk.getDownload("other")?.stopReason)
            }
        } finally {
            controller.destroy()
            first.close()
            last.close()
            MyDownloadHelper.resumeDownloadCommands(context, owner)
        }
    }

    private fun sendInterleavedCommands(service: MyDownloadService, mixed: Boolean, remove: Boolean, unowned: Boolean) {
        if (mixed) {
            val change = owner.intent(context, DownloadService.ACTION_SET_STOP_REASON)
                .putExtra(DownloadService.KEY_CONTENT_ID, "other")
                .putExtra(DownloadService.KEY_STOP_REASON, 23)
            service.onStartCommand(change, 0, 3)
        }
        if (remove) {
            val removal = owner.intent(context, DownloadService.ACTION_REMOVE_DOWNLOAD)
                .putExtra(DownloadService.KEY_CONTENT_ID, "other")
                .putExtra(DOWNLOAD_REMOVE_TOKEN_EXTRA, "test-removal")
            service.onStartCommand(removal, 0, 3)
        }
        if (unowned) service.onStartCommand(Intent(DownloadService.ACTION_REMOVE_DOWNLOAD), 0, 3)
    }

    private fun assertHeldWhilePaused(
        service: MyDownloadService,
        transitions: List<Boolean>,
        remove: Boolean,
        pauseAgain: Boolean,
        mixed: Boolean,
        unowned: Boolean,
    ) {
        assertTrue(manager.downloadsPaused)
        assertFalse(transitions.contains(false))
        if (!remove) assertNull(starts.poll())
        val expectedId = if (pauseAgain) 4 else if (mixed || remove || unowned) 3 else 2
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (shadowOf(service).stopSelfResultId == 0 && System.nanoTime() < deadline) {
            main.idle()
            Thread.sleep(5)
        }
        assertEquals(expectedId, shadowOf(service).stopSelfResultId)
        assertFalse(transitions.contains(false))
        assertTrue(owner.isPaused(context))
        assertEquals(DOWNLOAD_STARTUP_HOLD, disk.getDownload("held")?.stopReason)
    }

    private fun assertInterleavedEffects(mixed: Boolean, remove: Boolean, transitions: List<Boolean>) {
        if (mixed) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (disk.getDownload("other")?.stopReason != 23 && System.nanoTime() < deadline) Thread.sleep(5)
            assertEquals(23, disk.getDownload("other")?.stopReason)
            main.idle()
            assertFalse(transitions.contains(false))
        }
        if (remove) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (disk.getDownload("other") != null && System.nanoTime() < deadline) Thread.sleep(5)
            assertNull(disk.getDownload("other"))
            main.idle()
            assertFalse(transitions.contains(false))
            assertEquals(DOWNLOAD_STARTUP_HOLD, disk.getDownload("held")?.stopReason)
        }
    }

    @Test
    fun `detached manager accepts prepared additions and updated requirements without resume`() {
        manager.pauseDownloads()
        val request = DownloadRequest.Builder("added", Uri.parse("https://example.com/added")).build()
        manager.applyPausedCommand(owner.intent(context, DownloadService.ACTION_ADD_DOWNLOAD)
            .putExtra(DownloadService.KEY_DOWNLOAD_REQUEST, request)
            .putExtra(DownloadService.KEY_STOP_REASON, 31))
        val requirements = Requirements(Requirements.NETWORK)
        manager.applyPausedCommand(owner.intent(context, DownloadService.ACTION_SET_REQUIREMENTS)
            .putExtra(DownloadService.KEY_REQUIREMENTS, requirements))
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (disk.getDownload("added") == null && System.nanoTime() < deadline) Thread.sleep(5)
        assertEquals(31, disk.getDownload("added")?.stopReason)
        assertEquals(requirements, manager.requirements)
        assertTrue(manager.downloadsPaused)
        assertNull(starts.poll())
    }

    @Test
    fun `startup and explicit resume wait for metered wifi without clearing unrelated stops`() = runTest {
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = checkNotNull(connectivity.activeNetwork)
        val shadow = shadowOf(connectivity)
        val existingCallbacks = shadow.getNetworkCallbacks().toSet()
        fun transport(wifi: Boolean) {
            val caps = ShadowNetworkCapabilities.newInstance()
            shadowOf(caps).apply {
                addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                if (!wifi) addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                addTransportType(if (wifi) NetworkCapabilities.TRANSPORT_WIFI else NetworkCapabilities.TRANSPORT_CELLULAR)
            }
            shadow.setNetworkCapabilities(network, caps)
            (shadow.getNetworkCallbacks() - existingCallbacks).forEach { it.onCapabilitiesChanged(network, caps) }
            testScheduler.runCurrent()
            main.idle()
        }
        fun allowMobile(allow: Boolean) {
            context.preferences.edit().putBoolean(allowMobileDownloadsKey, allow).commit()
            main.idle()
            testScheduler.runCurrent()
            main.idle()
        }
        context.preferences.edit().remove(allowMobileDownloadsKey).commit()
        transport(wifi = false)
        assertTrue(downloadNetworkBlocked(context))
        policy.observe(context, manager, owner, { true }, backgroundScope)
        testScheduler.runCurrent()
        main.idle()
        owner.setPaused(context, true)
        val controller = Robolectric.buildService(MyDownloadService::class.java).create()
        try {
            controller.get().onStartCommand(owner.intent(context, DownloadService.ACTION_RESUME_DOWNLOADS), 0, 1)
            main.idle()
            assertFalse(owner.isPaused(context))
            assertTrue(manager.downloadsPaused)
            assertNull(starts.poll(200, TimeUnit.MILLISECONDS))
            transport(wifi = true)
            assertFalse(downloadNetworkBlocked(context))
            assertFalse(manager.downloadsPaused)
            assertEquals("held", starts.poll(5, TimeUnit.SECONDS))
            assertEquals(17, disk.getDownload("other")?.stopReason)
            transport(wifi = false)
            assertTrue(manager.downloadsPaused)
            allowMobile(true)
            assertFalse(manager.downloadsPaused)
            allowMobile(false)
            assertTrue(manager.downloadsPaused)
            owner.setPaused(context, true)
            transport(wifi = true)
            assertTrue(manager.downloadsPaused)
        } finally {
            controller.destroy()
            owner.setPaused(context, false)
        }
    }

    @Test
    fun `failed add owner captures release both commands before the next resume`() {
        owner.setPaused(context, true)
        val controller = Robolectric.buildService(MyDownloadService::class.java).create()
        try {
            val service = controller.get()
            val request = DownloadRequest.Builder("failed", Uri.parse("https://example.com/failed")).build()
            mockkObject(ProfileDownloadCommands.Companion)
            var captures = 0
            every { ProfileDownloadCommands.capture(service) } answers {
                when (++captures) {
                    1 -> throw IllegalStateException("generation")
                    2 -> throw IOException("storage")
                    else -> owner
                }
            }
            every { MyDownloadHelper.releaseDownloadAdd(request) } returns false
            repeat(2) { index ->
                val intent = owner.intent(context, DownloadService.ACTION_ADD_DOWNLOAD)
                    .putExtra(DownloadService.KEY_DOWNLOAD_REQUEST, request)
                service.onStartCommand(intent, 0, index + 1)
            }
            service.onStartCommand(owner.intent(context, DownloadService.ACTION_RESUME_DOWNLOADS), 0, 3)
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (manager.downloadsPaused && System.nanoTime() < deadline) {
                main.idle()
                Thread.sleep(5)
            }
            verify(exactly = 2) { MyDownloadHelper.releaseDownloadAdd(request) }
            assertFalse(manager.downloadsPaused)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `online resume through service starts only startup held transfer`() {
        owner.setPaused(context, true)
        val controller = Robolectric.buildService(MyDownloadService::class.java).create()
        try {
            assertTrue(manager.downloadsPaused)
            controller.get().onStartCommand(owner.intent(context, DownloadService.ACTION_RESUME_DOWNLOADS), 0, 1)
            main.idle()
            assertFalse(manager.downloadsPaused)
            assertFalse(owner.isPaused(context))
            assertEquals("held", starts.poll(5, TimeUnit.SECONDS))
            assertEquals(17, disk.getDownload("other")?.stopReason)
        } finally {
            controller.destroy()
        }
    }
}
