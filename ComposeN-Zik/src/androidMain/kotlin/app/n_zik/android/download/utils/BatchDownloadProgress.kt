package app.n_zik.android.download.utils

import timber.log.Timber

internal class BatchDownloadProgress {
    var batchTotal = 0
        private set
    var batchCompleted = 0
        private set
    var isBatchActive = false
        private set

    fun startBatchDownload(total: Int) {
        batchTotal = total
        batchCompleted = 0
        isBatchActive = true
        Timber.tag("MyDownloadHelper").d("startBatchDownload: total=$total")
    }

    fun incrementBatchCompleted() {
        if (!isBatchActive) return
        batchCompleted += 1
    }

    fun skipBatchCompleted(count: Int) {
        if (!isBatchActive) return
        batchCompleted += count
        Timber.tag("MyDownloadHelper").d("skipBatchCompleted: skipped=$count, completed=$batchCompleted")
    }

    fun resetBatch() {
        batchTotal = 0
        batchCompleted = 0
        isBatchActive = false
    }
}
