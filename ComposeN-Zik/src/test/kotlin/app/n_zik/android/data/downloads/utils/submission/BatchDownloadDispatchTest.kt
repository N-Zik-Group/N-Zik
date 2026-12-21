package app.n_zik.android.data.downloads.utils.submission

import app.n_zik.android.data.downloads.utils.progress.currentBatchJob
import app.n_zik.android.data.downloads.utils.progress.withDownloadBatch

import java.util.UUID

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.data.downloads.services.DOWNLOAD_REPLACEMENT_QUALITY_EXTRA
import app.n_zik.android.data.downloads.services.MyDownloadService
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.services.releaseRejectedCommand
import app.n_zik.android.integration.audiobar.utils.WaveformExtractor
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.manager.withDownloadBinding
import app.n_zik.android.data.downloads.utils.metadata.downloadAddToken
import app.n_zik.android.data.downloads.utils.metadata.encodeDownloadDisplayName

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BatchDownloadDispatchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val owner = mockk<ProfileDownloadCommands>()
    private val manager = mockk<DownloadManager> {
        every { currentDownloads } returns emptyList()
        every { downloadsPaused } returns false
    }

    private fun request(id: String) = DownloadRequest.Builder(id, Uri.parse("https://example.com/$id"))
        .setData(encodeDownloadDisplayName(id, UUID.randomUUID().toString())).build()

    private suspend fun DownloadCommandLedger.prepareBound(target: ProfileDownloadCommands, request: DownloadRequest) =
        withDownloadBinding(target, mockk()) { prepareManualDownload(target, request, manager) }

    @Test
    fun `cancel before dispatch invalidates only the matching batch adds`() = runTest {
        val ledger = DownloadCommandLedger(MyDownloadHelper, this)
        val other = mockk<ProfileDownloadCommands>()
        val batch = request("batch")
        val manual = request("manual")
        val another = request("another")
        fun reserve(target: ProfileDownloadCommands, row: DownloadRequest, onlineBatch: Boolean) {
            val token = checkNotNull(downloadAddToken(row.data))
            assertTrue(ledger.reserveDownloadAdd(target, row.id, token, false, row.takeIf { onlineBatch }))
        }
        reserve(owner, batch, true)
        reserve(owner, manual, false)
        reserve(other, another, true)
        ledger.cancelBatchAdds(owner)
        assertNull(ledger.prepareBound(owner, batch))
        assertNotNull(ledger.prepareBound(owner, manual))
        assertNotNull(ledger.prepareBound(other, another))
        val retry = request(batch.id)
        reserve(owner, retry, false)
        ledger.cancelBatchAdds(owner)
        assertNotNull(ledger.prepareBound(owner, retry))
    }

    @Test
    fun `superseded queued token completes once and releases only its own metadata`() = runTest {
        val helper = MyDownloadHelper
        val ledger = DownloadCommandLedger(helper, this)
        val old = request("superseded")
        val next = request(old.id)
        try {
            helper.withDownloadBatch(owner, 2, { 2 }) { batch ->
                for (row in listOf(old, next)) {
                    val token = requireNotNull(downloadAddToken(row.data))
                    assertTrue(ledger.reserveDownloadAdd(owner, row.id, token, false, row))
                    helper.batchProgress.track(batch.job, token)
                }
            }
            assertTrue(prepareDownloadMetadataResume(owner, old, restored = true))
            assertNull(ledger.prepareBound(owner, old))
            assertTrue(ledger.releaseDownloadAdd(old))
            helper.completeBatchAttempt(old)
            assertFalse(prepareDownloadMetadataResume(owner, old, restored = false))
            assertTrue(prepareDownloadMetadataResume(owner, next, restored = true))
            assertFalse(ledger.releaseDownloadAdd(old))
            assertTrue(prepareDownloadMetadataResume(owner, next, restored = false))
            assertEquals(1, helper.batchCompleted)
            assertNotNull(ledger.prepareBound(owner, next))
            helper.completeBatchAttempt(next)
            assertEquals(2, helper.batchCompleted)
        } finally {
            forgetDownloadMetadata(owner, old)
            forgetDownloadMetadata(owner, next)
            helper.resetBatch()
        }
    }

    @Test
    fun `redelivered ordinary add cannot complete an acknowledged attempt`() = runTest {
        val helper = MyDownloadHelper
        val ledger = DownloadCommandLedger(helper, this)
        val row = request("acknowledged")
        val token = checkNotNull(downloadAddToken(row.data))
        try {
            helper.withDownloadBatch(owner, 1, { 1 }) { batch ->
                assertTrue(ledger.reserveDownloadAdd(owner, row.id, token, false, row))
                helper.batchProgress.track(batch.job, token)
            }
            val prepared = checkNotNull(ledger.prepareBound(owner, row))
            val downloading = Download(prepared, Download.STATE_DOWNLOADING, 0, 0, 100,
                Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
            ledger.acknowledgeDownload(owner, downloading, removed = false)
            assertFalse(ledger.releaseDownloadAdd(row))
            releaseRejectedCommand(Intent(DownloadService.ACTION_ADD_DOWNLOAD)
                .putExtra(DownloadService.KEY_DOWNLOAD_REQUEST, row))
            assertEquals(0, helper.batchCompleted)
            helper.completeBatchAttempt(prepared)
            assertEquals(1, helper.batchCompleted)
            assertTrue(ledger.reserveDownloadAdd(owner, row.id, token, false, row))
            assertTrue(ledger.releaseDownloadAdd(row))
        } finally {
            helper.resetBatch()
        }
    }

    @Test
    fun `last queued cancellation resets without another idle signal before or after finish`() = runTest {
        val helper = MyDownloadHelper
        val ledger = DownloadCommandLedger(helper, this)
        try {
            for (cancelBeforeFinish in listOf(false, true)) {
                helper.withDownloadBatch(owner, 1, { 1 }) { batch ->
                    val row = request("queued")
                    val token = checkNotNull(downloadAddToken(row.data))
                    assertTrue(ledger.reserveDownloadAdd(owner, row.id, token, false, row))
                    helper.batchProgress.track(batch.job, token)
                    if (cancelBeforeFinish) ledger.cancelBatchAdds(owner)
                    assertTrue(helper.isBatchActive)
                }
                if (!cancelBeforeFinish) ledger.cancelBatchAdds(owner)
                assertFalse(helper.isBatchActive)
                assertEquals(0, helper.batchTotal)
            }
        } finally {
            helper.resetBatch()
        }
    }

    @Test
    fun `cancelling old queued tokens leaves the new generation active`() = runTest {
        val helper = MyDownloadHelper
        val ledger = DownloadCommandLedger(helper, this)
        try {
            helper.withDownloadBatch(owner, 1, { 1 }) { batch ->
                val row = request("previous")
                val token = checkNotNull(downloadAddToken(row.data))
                assertTrue(ledger.reserveDownloadAdd(owner, row.id, token, false, row))
                helper.batchProgress.track(batch.job, token)
            }
            helper.startBatchDownload(4)
            ledger.cancelBatchAdds(owner)
            assertEquals(4, helper.batchTotal)
        } finally {
            helper.resetBatch()
        }
    }

    @Test
    fun `idle waits for reader and listener counts the current attempt once`() {
        val helper = MyDownloadHelper
        val listener = MyDownloadService.TerminalStateNotificationHelper(context, 8990)
        val job = Job()
        val previous = request("same")
        val current = request("same")
        val progress = helper.batchProgress
        fun complete(row: DownloadRequest) {
            val completed = Download(row, Download.STATE_COMPLETED, 0, 0, 100,
                Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
            listener.onDownloadChanged(manager, completed, null)
        }
        mockkObject(WaveformExtractor)
        try {
            justRun { WaveformExtractor.deleteWaveform(any(), any()) }
            helper.startBatchDownload(1)
            progress.register(job, owner, online = true)
            progress.track(job, checkNotNull(downloadAddToken(previous.data)))
            progress.finish(job, 1)
            helper.startBatchDownload(2)
            progress.register(job, owner, online = true)
            listener.onIdle(manager)
            assertEquals(2, helper.batchTotal)
            progress.track(job, checkNotNull(downloadAddToken(current.data)))
            progress.finish(job, 1)
            listener.onIdle(manager)
            assertEquals(1, helper.batchCompleted)
            complete(previous)
            complete(request("manual"))
            assertEquals(1, helper.batchCompleted)
            complete(current)
            complete(current)
            assertEquals(2, helper.batchCompleted)
        } finally {
            progress.finish(job, 0)
            job.complete()
            helper.resetBatch()
            unmockkObject(WaveformExtractor)
        }
    }

    @Test
    fun `cancel withdraws queued replacements but redelivery cannot complete an admitted attempt`() = runTest {
        val helper = MyDownloadHelper
        val admitted = request("admitted")
        val queued = request("queued")
        val rejected = request("rejected")
        val requests = listOf(admitted, queued, rejected)
        val original = helper.downloads.value
        fun reject(row: DownloadRequest) {
            releaseRejectedCommand(Intent(DownloadService.ACTION_ADD_DOWNLOAD)
                .putExtra(DownloadService.KEY_DOWNLOAD_REQUEST, row)
                .putExtra(DOWNLOAD_REPLACEMENT_QUALITY_EXTRA, "High"))
        }
        try {
            helper.downloads.value = requests.associate { row ->
                row.id to Download(request(row.id), Download.STATE_COMPLETED, 0, 0, 100,
                    Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
            }
            helper.withDownloadBatch(owner, 3, { 3 }) { batch ->
                withContext(batch) {
                    coroutineScope {
                        requests.forEach {
                            assertTrue(helper.reserveQualityReplacement(owner, it))
                            helper.batchProgress.track(currentBatchJob(), checkNotNull(downloadAddToken(it.data)))
                        }
                    }
                }
            }
            assertTrue(helper.admitQualityReplacement(owner, admitted))
            reject(admitted)
            assertEquals(0, helper.batchCompleted)
            reject(rejected)
            reject(rejected)
            assertEquals(1, helper.batchCompleted)
            helper.cancelBatchSubmissions(owner)
            assertTrue(!helper.admitQualityReplacement(owner, queued))
            assertTrue(helper.reserveQualityReplacement(owner, request(queued.id)))
            helper.completeBatchAttempt(admitted)
            assertEquals(2, helper.batchCompleted)
        } finally {
            helper.cancelBatchSubmissions(owner)
            requests.forEach { helper.releaseDownloadAdd(it) }
            helper.downloads.value = original
            helper.resetBatch()
        }
    }

    @Test
    fun `nested writer cancellation cannot reset a later batch`() = runTest {
        val helper = MyDownloadHelper
        val waiting = CompletableDeferred<Unit>()
        val old = launch {
            helper.withDownloadBatch(owner, 2, { 0 }) { batch ->
                withContext(batch.job + batch) {
                    coroutineScope {
                        assertEquals(batch.job, currentBatchJob())
                        waiting.complete(Unit)
                        awaitCancellation()
                    }
                }
            }
        }
        try {
            waiting.await()
            helper.startBatchDownload(5)
            helper.cancelBatchSubmissions(owner)
            old.join()
            assertTrue(old.isCancelled)
            assertEquals(5, helper.batchTotal)
            assertEquals(0, helper.batchCompleted)
        } finally {
            old.cancel()
            helper.resetBatch()
        }
    }
}
