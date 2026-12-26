package app.n_zik.android.feature.search.dialog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState

import app.n_zik.android.data.matching.SongMatch
import app.n_zik.android.data.matching.SongMatchState
import app.n_zik.android.data.matching.SongMatchStatus
import app.n_zik.android.data.matching.loadSongMatchFailures
import app.n_zik.android.models.Song

@Composable
internal fun SongMatchResultContent(
    result: SongMatchState,
    matchScopeKey: String,
    canRetry: () -> Boolean,
    startMatch: (List<Song>) -> Unit,
) {
    key(result.requestId) {
        val failedSongs by produceState(emptyList<Song>(), result.requestId) {
            value = loadSongMatchFailures(result)
        }
        MatchResultsDialog(
            matched = result.matched,
            failed = result.failed,
            merged = result.merged,
            failedSongs = failedSongs,
            cancelled = result.status == SongMatchStatus.Cancelled,
            unprocessed = result.unprocessed,
            onRetry = if (canRetry() && failedSongs.isNotEmpty()) {
                {
                    if (canRetry() && SongMatch.results.value[matchScopeKey]?.requestId == result.requestId) {
                        startMatch(failedSongs)
                    }
                }
            } else null,
            onDismiss = { SongMatch.dismiss(result.requestId) },
        )
    }
}
