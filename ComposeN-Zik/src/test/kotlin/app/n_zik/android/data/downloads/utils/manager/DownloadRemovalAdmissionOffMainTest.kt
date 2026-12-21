package app.n_zik.android.data.downloads.utils.manager

import app.n_zik.android.data.downloads.utils.progress.DownloadProgressTracker
import app.n_zik.android.data.downloads.utils.submission.DownloadCommandLedger
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.data.downloads.utils.submission.downloadAttemptCacheKey

import java.util.UUID

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.metadata.encodeDownloadDisplayName
import app.n_zik.android.data.downloads.utils.validation.DownloadRevalidationFixture

@UnstableApi
internal suspend fun <T> withDownloadBinding(owner: ProfileDownloadCommands, cache: Cache, block: suspend () -> T): T {
    val helper = MyDownloadHelper
    val binding = MyDownloadHelper::class.java.getDeclaredField("managerBinding")
        .apply { isAccessible = true }.get(helper)
    val field = DownloadManagerBinding::class.java.getDeclaredField("downloadManagerOwner").apply { isAccessible = true }
    val cacheField = MyDownloadHelper::class.java.getDeclaredField("downloadCache").apply { isAccessible = true }
    val original = field.get(binding)
    val previousCache = cacheField.get(helper)
    try {
        field.set(binding, owner)
        helper.downloadCache = cache
        return block()
    } finally {
        field.set(binding, original)
        cacheField.set(helper, previousCache)
    }
}

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DownloadRemovalAdmissionOffMainTest : DownloadRevalidationFixture() {
    private val id = "test-track"
    private val helper = MyDownloadHelper
    private val token = UUID.randomUUID().toString()

    private fun request() = download(id, Download.STATE_QUEUED, encodeDownloadDisplayName("Track", token).decodeToString()).request

    @Test
    fun `rejection releases a first removal but keeps a real legacy owner until removed`() = runTest {
        val owner = requireNotNull(ProfileDownloadCommands.capture(context))
        val ledger = DownloadCommandLedger(helper, this)
        val previous = download(id, Download.STATE_COMPLETED)
        for (indexed in listOf(false, true)) {
            helper.downloads.value = if (indexed) mapOf(id to previous) else emptyMap()
            assertTrue(ledger.reserveDownloadAdd(owner, id, token, false))
            ledger.removeDownloadInternal(context, id, owner)
            val request = request()
            assertNull(ledger.prepareManualDownload(owner, request, mockk()))
            assertTrue(ledger.releaseDownloadAdd(request))
            assertEquals(indexed, ledger.hasActiveCommand(id))
            if (indexed) ledger.acknowledgeDownload(owner, previous, removed = true)
            assertFalse(ledger.hasActiveCommand(id))
        }
    }

    @Test
    fun `rejected manual add releases only its own removal even after a second manual add`() = runTest {
        val owner = requireNotNull(ProfileDownloadCommands.capture(context))
        val other = mockk<ProfileDownloadCommands>()
        val next = UUID.randomUUID().toString()
        val second = download(id, Download.STATE_QUEUED, encodeDownloadDisplayName("Track", next).decodeToString()).request
        val previous = download(id, Download.STATE_COMPLETED)
        for (indexed in listOf(false, true)) {
            val ledger = DownloadCommandLedger(helper, this)
            helper.downloads.value = if (indexed) mapOf(id to previous) else emptyMap()
            assertTrue(ledger.reserveDownloadAdd(other, id, "unrelated", false))
            assertTrue(ledger.reserveDownloadAdd(owner, id, token, false))
            ledger.removeDownloadInternal(context, id, owner)
            assertTrue(ledger.reserveDownloadAdd(owner, id, next, false))
            assertTrue(ledger.releaseDownloadAdd(request()))
            assertFalse(ledger.releaseDownloadAdd(request()))
            assertEquals(indexed, ledger.isDownloadRemovalPending(owner, id))
            assertTrue(ledger.releaseDownloadAdd(second))
            if (indexed) ledger.acknowledgeDownload(owner, previous, removed = true)
            assertFalse(ledger.hasPendingAddOrRemoval(owner, id))
            assertTrue(ledger.hasPendingAddOrRemoval(other, id))
        }
    }

    @Test
    fun `empty row rechecks storage binding reservations and command eligibility after suspension`() = runTest {
        setupCacheWithSpan(id)
        val owner = requireNotNull(ProfileDownloadCommands.capture(context))
        val manager = mockk<DownloadManager>()
        val ledger = DownloadCommandLedger(helper, this)
        helper.downloads.value = emptyMap()
        assertTrue(ledger.reserveDownloadAdd(owner, id, token, false))
        var allowed = true
        suspend fun prepare(change: () -> Boolean) = ledger.prepareManualDownload(owner, request(), manager, ownsStorage = {
            assertTrue(Thread.currentThread().name.startsWith("DefaultDispatcher-worker"))
            assertFalse(Thread.holdsLock(helper))
            change()
        }) { allowed }
        withDownloadBinding(owner, cache) {
            assertNull(prepare { false })
            assertNull(prepare { allowed = false; true })
            allowed = true
            assertNull(prepare { helper.downloads.value = mapOf(id to download(id, Download.STATE_QUEUED)); true })
            helper.downloads.value = emptyMap()
            requireNotNull(StreamingCacheReaders.reserveIdle(cache, setOf(id))).use {
                assertNull(prepare { true })
            }
            assertEquals(downloadAttemptCacheKey(id, token), prepare { true }?.cacheKey)
            assertNull(prepare { ledger.reserveDownloadAdd(owner, id, "replacement", false) })
        }
        withDownloadBinding(mockk(), cache) {
            assertTrue(ledger.reserveDownloadAdd(owner, id, token, false))
            assertNull(prepare { true })
        }
    }

    @Test
    fun `only the matching removal may progress during off main retirement`() = runTest {
        setupCacheWithSpan(id)
        helper.downloadCache = cache
        val owner = requireNotNull(ProfileDownloadCommands.capture(context))
        val manager = mockk<DownloadManager>()
        val caller = Thread.currentThread()
        val previous = download(id, Download.STATE_COMPLETED)
        val removing = download(id, Download.STATE_REMOVING)
        val managerBinding = MyDownloadHelper::class.java.getDeclaredField("managerBinding")
            .apply { isAccessible = true }.get(helper)
        val boundOwner = DownloadManagerBinding::class.java.getDeclaredField("downloadManagerOwner")
            .apply { isAccessible = true }
        val original = boundOwner.get(managerBinding)
        try {
            boundOwner.set(managerBinding, owner)
            suspend fun prepare(change: (DownloadCommandLedger, DownloadManagerBinding) -> Unit): String? {
                val ledger = DownloadCommandLedger(helper, this)
                val binding = DownloadManagerBinding(helper, this, ledger, DownloadProgressTracker())
                helper.downloads.value = mapOf(id to previous)
                ledger.removeDownloadInternal(context, id, owner)
                assertTrue(ledger.reserveDownloadAdd(owner, id, token, false))
                return ledger.prepareManualDownload(owner, request(), manager, ownsStorage = {
                    assertFalse(Thread.currentThread() === caller)
                    assertTrue(Thread.currentThread().name.startsWith("DefaultDispatcher-worker"))
                    assertFalse(Thread.holdsLock(helper))
                    change(ledger, binding)
                    true
                })?.cacheKey
            }
            val fresh = downloadAttemptCacheKey(id, token)
            assertEquals(fresh, prepare { _, binding -> binding.syncDownloads(removing, owner, false) })
            assertEquals(fresh, prepare { _, binding -> binding.syncDownloads(previous, owner, true) })
            assertNull(prepare { ledger, _ -> ledger.removeDownloadInternal(context, id, owner) })
            assertNull(prepare { _, binding ->
                binding.syncDownloads(download(id, Download.STATE_REMOVING, "other"), owner, false)
            })
            assertNull(prepare { _, binding ->
                binding.syncDownloads(download(id, Download.STATE_QUEUED, "other"), owner, false)
            })
            assertNull(prepare { _, _ -> boundOwner.set(managerBinding, null) })
        } finally {
            boundOwner.set(managerBinding, original)
        }
    }
}
