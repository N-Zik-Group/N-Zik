package app.n_zik.android.feature.settings.components.data.space

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

private const val STORAGE_SAMPLE_INTERVAL_MS = 2_000L
private const val STORAGE_IDLE_SAMPLE_INTERVAL_MS = 8_000L

internal fun storageSamples(measure: suspend () -> StorageBreakdown?): Flow<StorageBreakdown?> = flow {
    var previous: StorageBreakdown? = null
    var interval = STORAGE_SAMPLE_INTERVAL_MS
    var first = true
    while (true) {
        val sample = measure()
        val unchanged = !first && sample == previous
        if (!unchanged) emit(sample)
        interval = if (unchanged && sample != null) {
            (interval * 2).coerceAtMost(STORAGE_IDLE_SAMPLE_INTERVAL_MS)
        } else STORAGE_SAMPLE_INTERVAL_MS
        previous = sample
        first = false
        delay(interval)
    }
}
