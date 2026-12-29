package app.n_zik.android.feature.library.playlists.local.screen.actions

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.matching.SongMatch
import app.n_zik.android.data.matching.SongMatchRequest
import app.n_zik.android.data.matching.SongMatchState
import app.n_zik.android.data.matching.SongMatchStatus
import app.n_zik.android.data.matching.openSongMatching
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.progress.InProgressDialog
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.search.dialog.SongMatchResultContent
import app.n_zik.android.models.Song

internal data class LocalPlaylistMatchAction(
    val button: MenuIcon,
    val isRunning: Boolean,
)

@Composable
internal fun localPlaylistSongMatching(
    playlistId: Long,
    inPreview: Boolean,
    onDeviceOnly: Boolean,
    offlineModeState: State<Boolean>,
    membershipEditableState: State<Boolean>,
    items: List<Song>,
    getSongs: () -> List<Song>,
): LocalPlaylistMatchAction {
    val context = LocalContext.current
    val offlineMode by offlineModeState
    val membershipEditable by membershipEditableState
    var hiddenMatchRequestId by remember(playlistId) { mutableStateOf<String?>(null) }

    val matchScopeKey = "local-playlist:$playlistId"
    var matchCandidates by remember(matchScopeKey) { mutableStateOf<List<Song>?>(null) }
    val currentSongMatch by SongMatch.state.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val matchResults by SongMatch.results.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val songMatch = if (inPreview || onDeviceOnly) null else {
        currentSongMatch?.takeIf { it.scopeKey == matchScopeKey } ?: matchResults[matchScopeKey]
    }

    val openMatch by rememberUpdatedState<() -> Unit> {
        openSongMatching(
            scopeKey = matchScopeKey,
            current = SongMatch.state.value,
            songs = getSongs,
            showProgress = { hiddenMatchRequestId = null },
            showCandidates = { matchCandidates = it },
        )
    }

    fun startMatch(songs: List<Song>) {
        val request = SongMatchRequest(matchScopeKey, songs, playlistId)
        if (!SongMatch.start(context, request)) Toaster.e(R.string.song_matching_failed_message)
    }

    DialogPresence(target = matchCandidates) { candidates ->
        ConfirmationDialog(
            title = stringResource(R.string.song_matching_dialog_title),
            confirmText = stringResource(R.string.song_matching_dialog_title),
            text = stringResource(R.string.song_matching_all_confirmation, candidates.size),
            onDismiss = { matchCandidates = null },
            onConfirm = { startMatch(candidates) },
        )
    }

    val runningMatch = songMatch?.takeIf { it.status == SongMatchStatus.Running }
    val showMatchProgress = runningMatch != null && runningMatch.requestId != hiddenMatchRequestId
    PlaylistMatchProgress(songMatch, showMatchProgress) { hiddenMatchRequestId = songMatch?.requestId }
    PlaylistMatchResults(songMatch, matchScopeKey, { !offlineMode && membershipEditable }, ::startMatch)

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val matchRunning = currentSongMatch?.status == SongMatchStatus.Running ||
        currentSongMatch?.status == SongMatchStatus.Cancelling
    val canStartAutomaticMatch = !inPreview && !onDeviceOnly && !offlineMode && membershipEditable &&
        matchCandidates == null && !matchRunning && songMatch == null
    MatchImportedSongs(lifecycle, canStartAutomaticMatch, items, matchScopeKey, context, playlistId)

    val matchAlbumButton = remember {
        object : MenuIcon, Descriptive {
            override val iconId: Int = R.drawable.alert
            override val messageId: Int = R.string.song_matching_action_open
            @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
            override fun onShortClick() { openMatch() }
        }
    }

    return LocalPlaylistMatchAction(button = matchAlbumButton, isRunning = runningMatch != null)
}

@Composable
private fun PlaylistMatchProgress(songMatch: SongMatchState?, showMatchProgress: Boolean, onDismiss: () -> Unit) {
    DialogPresence(visible = showMatchProgress) {
        InProgressDialog(
            total = songMatch?.total ?: 0,
            done = songMatch?.processed ?: 0,
            text = stringResource(R.string.song_matching_progress_title),
            message = stringResource(R.string.song_matching_background_message),
            onDismiss = onDismiss,
            onCancel = { songMatch?.let { SongMatch.cancel(it.requestId) } },
        )
    }
}

@Composable
private fun PlaylistMatchResults(
    songMatch: SongMatchState?,
    matchScopeKey: String,
    canRetry: () -> Boolean,
    startMatch: (List<Song>) -> Unit,
) {
    val matchResult = songMatch?.takeIf { it.hasVisibleResult() }
    DialogPresence(target = matchResult) { result ->
        SongMatchResultContent(result, matchScopeKey, canRetry, startMatch)
    }

    val unshownMatch = songMatch?.takeIf { it.shouldDismissResult() }
    LaunchedEffect(unshownMatch?.requestId) {
        if (unshownMatch != null) {
            if (unshownMatch.status == SongMatchStatus.Failed) {
                Toaster.e(R.string.song_matching_failed_message)
            }
            SongMatch.dismiss(unshownMatch.requestId)
        }
    }
}

private fun SongMatchState.hasVisibleResult(): Boolean =
    total > 0 && (
        status == SongMatchStatus.Finished ||
            status == SongMatchStatus.Cancelled ||
            (status == SongMatchStatus.Failed && failedIds.isNotEmpty())
        )

private fun SongMatchState.shouldDismissResult(): Boolean =
    (status == SongMatchStatus.Failed && failedIds.isEmpty()) ||
        (total == 0 && (status == SongMatchStatus.Finished || status == SongMatchStatus.Cancelled))

@Composable
private fun MatchImportedSongs(
    lifecycle: Lifecycle,
    canStartAutomaticMatch: Boolean,
    items: List<Song>,
    matchScopeKey: String,
    context: Context,
    playlistId: Long,
) {
    val automaticMatchSongs = remember(canStartAutomaticMatch, items) {
        if (!canStartAutomaticMatch) emptyList()
        else items.filter { song ->
            val importedId = (cleanPrefix(song.title) + song.artistsText.orEmpty()).filter { it.isLetterOrDigit() }
            song.id == importedId
        }
    }
    LaunchedEffect(lifecycle, automaticMatchSongs, matchScopeKey) {
        if (automaticMatchSongs.isEmpty()) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            SongMatch.start(
                context,
                SongMatchRequest(matchScopeKey, automaticMatchSongs, playlistId, automatic = true),
            )
        }
    }
}
