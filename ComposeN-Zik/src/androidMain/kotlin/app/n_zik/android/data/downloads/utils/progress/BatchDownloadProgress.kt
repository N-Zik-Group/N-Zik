package app.n_zik.android.data.downloads.utils.progress

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import timber.log.Timber
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.metadata.downloadAddToken

internal class BatchSubmissionStopped : CancellationException()

internal class BatchSubmission(
    val job: Job,
    private val requestAllowed: () -> Boolean,
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<BatchSubmission>

    fun ensureAllowed() {
        if (!requestAllowed()) throw BatchSubmissionStopped()
    }
}

internal suspend fun currentBatchJob(): Job =
    currentCoroutineContext()[BatchSubmission]?.job ?: currentCoroutineContext().job

internal suspend fun <T> MyDownloadHelper.withDownloadBatch(
    owner: ProfileDownloadCommands,
    total: Int,
    accepted: () -> Int,
    requestAllowed: () -> Boolean = { true },
    submit: suspend (BatchSubmission) -> T,
): T = coroutineScope {
    val batch = BatchSubmission(coroutineContext.job, requestAllowed)
    synchronized(this@withDownloadBatch) {
        startBatchDownload(total)
        batchProgress.register(batch.job, owner, online = true)
    }
    try {
        submit(batch)
    } finally {
        synchronized(this@withDownloadBatch) { batchProgress.finish(batch.job, accepted()) }
    }
}

internal class BatchDownloadProgress {
    private var generation = 0L
    private class Submission(val owner: ProfileDownloadCommands, val generation: Long?)
    private val submissions = mutableMapOf<Job, Submission>()

    private val attempts = mutableSetOf<String>()
    private var idle = false

    fun track(job: Job, token: String) {
        if (!isBatchActive) return
        val submission = submissions[job]
        if (submission?.generation != generation) return
        attempts.add(token)
        idle = false
    }

    fun discard(token: String) {
        attempts.remove(token)
    }

    fun cancelQueuedAttempt(token: String) {
        if (attempts.remove(token) && attempts.isEmpty()) resetIfIdle()
    }

    fun complete(request: DownloadRequest) {
        val token = downloadAddToken(request.data) ?: return
        if (attempts.remove(token)) incrementBatchCompleted()
    }

    fun resetIfIdle() {
        idle = true
        if (submissions.values.none { it.generation == generation } && attempts.isEmpty()) resetBatch()
    }

    fun register(job: Job, owner: ProfileDownloadCommands, online: Boolean) {
        submissions[job] = Submission(owner, generation.takeIf { online })
    }

    fun cancel(owner: ProfileDownloadCommands?) {
        submissions.filterValues { owner == null || it.owner == owner }.keys.toList().forEach { it.cancel() }
    }

    fun finish(job: Job, accepted: Int) {
        val batch = submissions.remove(job) ?: return
        if (batch.generation != generation) return
        if (accepted == 0 || idle && attempts.isEmpty()) resetBatch()
        else if (accepted < batchTotal) skipBatchCompleted(batchTotal - accepted)
    }

    var batchTotal = 0
        private set
    var batchCompleted = 0
        private set
    var isBatchActive = false
        private set

    fun startBatchDownload(total: Int) {
        generation++
        attempts.clear()
        idle = false
        batchTotal = total
        batchCompleted = 0
        isBatchActive = true
        Timber.tag("MyDownloadHelper").d("startBatchDownload: total=$total")
    }

    fun incrementBatchCompleted() {
        if (!isBatchActive) return
        batchCompleted += 1
    }

    private fun skipBatchCompleted(count: Int) {
        if (!isBatchActive) return
        batchCompleted += count
        Timber.tag("MyDownloadHelper").d("skipBatchCompleted: skipped=$count, completed=$batchCompleted")
    }

    fun resetBatch() {
        generation++
        attempts.clear()
        idle = false
        batchTotal = 0
        batchCompleted = 0
        isBatchActive = false
    }
}
