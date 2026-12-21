package app.n_zik.android.components.ui.screens.home.songs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.components.dialog.common.presence.AboveMenuDialogPresence
import app.n_zik.android.components.dialog.common.progress.InProgressDialog
import app.n_zik.android.components.dialog.search.MatchResultsDialog
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.core.matching.SongMatch
import app.n_zik.android.core.matching.SongMatchState
import app.n_zik.android.core.matching.SongMatchStatus
import app.n_zik.android.core.matching.loadSongMatchFailures
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.models.Song

@Composable
internal fun HomeSongMatchingDialogs(
    menuState: MenuState,
    matchCandidates: List<Song>?,
    songMatch: SongMatchState?,
    runningMatch: SongMatchState?,
    hiddenMatchRequestId: String?,
    matchScopeKey: String,
    offlineModeState: State<Boolean>,
    onDismissCandidates: () -> Unit,
    onHideProgress: (String?) -> Unit,
    onResult: () -> Unit,
    startMatch: (List<Song>) -> Unit,
) {
    val offlineMode by offlineModeState
    AboveMenuDialogPresence(menuState, target = matchCandidates) { candidates ->
        ConfirmationDialog(
            title = stringResource(R.string.song_matching_dialog_title),
            confirmText = stringResource(R.string.song_matching_dialog_title),
            text = stringResource(R.string.song_matching_all_confirmation, candidates.size),
            onDismiss = onDismissCandidates,
            onConfirm = { startMatch(candidates) },
        )
    }

    val showMatchProgress = runningMatch != null && runningMatch.requestId != hiddenMatchRequestId
    AboveMenuDialogPresence(menuState, visible = showMatchProgress) {
        InProgressDialog(
            total = songMatch?.total ?: 0,
            done = songMatch?.processed ?: 0,
            text = stringResource(R.string.song_matching_progress_title),
            message = stringResource(R.string.song_matching_background_message),
            onDismiss = { onHideProgress(songMatch?.requestId) },
            onCancel = { songMatch?.let { SongMatch.cancel(it.requestId) } },
        )
    }

    val matchResult = songMatch?.takeIf {
        it.status == SongMatchStatus.Finished || it.status == SongMatchStatus.Cancelled ||
            (it.status == SongMatchStatus.Failed && it.failedIds.isNotEmpty())
    }
    LaunchedEffect(matchResult?.requestId) {
        if (matchResult != null) onResult()
    }
    AboveMenuDialogPresence(menuState, target = matchResult) { result ->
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
                onRetry = if (!offlineMode && failedSongs.isNotEmpty()) {
                    {
                        if (!offlineMode && SongMatch.results.value[matchScopeKey]?.requestId == result.requestId) {
                            startMatch(failedSongs)
                        }
                    }
                } else null,
                onDismiss = { SongMatch.dismiss(result.requestId) },
            )
        }
    }

    val failedMatch = songMatch?.takeIf { it.status == SongMatchStatus.Failed && it.failedIds.isEmpty() }
    LaunchedEffect(failedMatch?.requestId) {
        if (failedMatch != null) {
            Toaster.e(R.string.song_matching_failed_message)
            SongMatch.dismiss(failedMatch.requestId)
        }
    }
}
