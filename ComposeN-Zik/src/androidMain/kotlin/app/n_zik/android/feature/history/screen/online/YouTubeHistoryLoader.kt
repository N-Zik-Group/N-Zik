package app.n_zik.android.feature.history.screen.online

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.youtube.actions.rememberYouTubeAction
import app.n_zik.android.feature.library.options.HistoryType
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.pauseListenHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.syncImportHistoryKey
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.innertube.commands.YouTubeAction
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.library.HistoryPage

internal data class YouTubeHistoryState(
    val isAvailable: Boolean,
    val page: HistoryPage?,
    val isLoading: Boolean,
    val didRefreshFail: Boolean,
    val removalFailed: Boolean,
    val retry: () -> Unit,
    val requestRemoval: (HistoryPage.Event, String) -> Unit,
)

@Composable
internal fun rememberYouTubeHistory(selectedHistoryType: HistoryType): YouTubeHistoryState {
    val syncImportHistory by rememberPreference(syncImportHistoryKey, false)
    val browse by rememberPreference(useLoginForBrowseKey, true)
    val paused by rememberPreference(pauseListenHistoryKey, false)
    val action = if (syncImportHistory && browse && !paused) rememberYouTubeAction() else null
    val owner = action?.takeIf { isYouTubeSyncEnabled() }
    return key(owner, selectedHistoryType) {
        if (owner == null || selectedHistoryType != HistoryType.YTMHistory) {
            YouTubeHistoryState(owner != null, null, false, false, false, {}, { _, _ -> })
        } else activeYouTubeHistory(owner)
    }
}

private class PendingRemoval(val event: HistoryPage.Event, val period: String)

@Composable
private fun activeYouTubeHistory(owner: YouTubeAction): YouTubeHistoryState {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<HistoryPage?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshFailed by remember { mutableStateOf(false) }
    var removalFailed by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<PendingRemoval?>(null) }
    fun allowed() = context.preferences.getBoolean(syncImportHistoryKey, false) &&
        !context.preferences.getBoolean(pauseListenHistoryKey, false) && isYouTubeSyncEnabled()

    LaunchedEffect(revision) {
        loading = true
        try {
            val result = withContext(NzikDispatchers.DATA) { YtMusic.getHistory(owner, ::allowed) }
            if (!owner.isCurrent() || !allowed()) return@LaunchedEffect
            page = result
            refreshFailed = !result.complete
            removalFailed = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Timber.tag("YouTubeHistory").w("History read failed (%s)", failure.javaClass.simpleName)
            refreshFailed = true
        } finally {
            loading = false
        }
    }

    DialogPresence(target = pending) { selection ->
        ConfirmationDialog(
            title = stringResource(R.string.history_youtube_remove),
            text = stringResource(
                R.string.history_youtube_confirm,
                selection.event.song.title.orEmpty(), selection.period, owner.channel,
            ),
            onDismiss = { pending = null },
            confirmText = stringResource(R.string.common_action_remove),
            confirmEnabled = !loading && pending === selection,
            onConfirm = {
                val snapshot = page
                if (snapshot != null && pending === selection && !loading && snapshot.canRemove(selection.event)) {
                    loading = true
                    pending = null
                    scope.launch {
                        try {
                            withContext(NzikDispatchers.DATA) { snapshot.removeConfirmed(selection.event) }
                            if (owner.isCurrent() && allowed()) {
                                page = null
                                Toaster.done()
                                revision++
                            } else loading = false
                        } catch (cancelled: CancellationException) {
                            loading = false
                            throw cancelled
                        } catch (failure: Exception) {
                            Timber.tag("YouTubeHistory").w("Removal not confirmed (%s)", failure.javaClass.simpleName)
                            removalFailed = true
                            loading = false
                        }
                    }
                }
            },
        )
    }

    return YouTubeHistoryState(
        isAvailable = true,
        page = page,
        isLoading = loading,
        didRefreshFail = refreshFailed || removalFailed,
        removalFailed = removalFailed,
        retry = {
            if (!loading && pending == null) {
                loading = true
                revision++
            }
        },
        requestRemoval = { event, period ->
            if (!loading && !refreshFailed && !removalFailed && page?.canRemove(event) == true) {
                pending = PendingRemoval(event, period)
            }
        },
    )
}
