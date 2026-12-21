package app.n_zik.android.data.downloads.utils.startup

import android.content.Context
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.validation.recordDownloadRevalidation

/** Publishes immediate retirements together, then reports only new losses as readers leave. */
internal class StartupDownloadAccounting(
    private val context: Context,
    private val helper: MyDownloadHelper,
    private var remaining: Int,
    private val isCurrent: () -> Boolean,
) {
    private val stale = mutableListOf<Download>()
    private var reported = 0
    private var scanning = true

    fun track(
        scope: CoroutineScope,
        damaged: Map<Download, String?>,
        retire: suspend (Download, String?) -> Boolean,
    ) {
        for ((attempt, identity) in damaged) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                val retired = retire(attempt, identity)
                synchronized(stale) {
                    if (retired) stale.add(attempt)
                    remaining--
                    if (!scanning) publish()
                }
            }
        }
        synchronized(stale) {
            scanning = false
            publish()
        }
    }

    private fun publish() {
        if (!isCurrent() || stale.size == reported && (remaining > 0 || reported > 0)) return
        val count = recordDownloadRevalidation(context, stale)
        val added = count - reported
        if (added > 0) helper.pendingStaleStartupCount.update { it + added }
        reported = count
    }
}
