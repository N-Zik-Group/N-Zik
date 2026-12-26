package app.n_zik.android.feature.player.components.lyrics.rendering

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

import app.n_zik.android.core.coroutines.NzikDispatchers

/** Scans a position sampled on the UI thread so [dispatcher] never accesses the player. */
class SynchronizedLyrics(
    val sentences: List<Pair<Long, String>>,
    private val dispatcher: CoroutineDispatcher = NzikDispatchers.MEDIA
) {
    var index by mutableStateOf(scan(0L))
        private set

    private fun scan(positionMs: Long): Int {
        var index = -1
        for (item in sentences) {
            if (item.first >= positionMs) break
            index++
        }
        return if (index == -1) 0 else index
    }

    suspend fun update(positionMs: Long): Boolean {
        return withContext(dispatcher) {
            val newIndex = scan(positionMs)
            if (newIndex != index) {
                index = newIndex
                true
            } else {
                false
            }
        }
    }
}
