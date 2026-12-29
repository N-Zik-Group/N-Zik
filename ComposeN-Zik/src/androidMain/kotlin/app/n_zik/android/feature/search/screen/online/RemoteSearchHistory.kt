package app.n_zik.android.feature.search.screen.online

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.search.components.history.SearchHistorySection
import app.n_zik.android.feature.settings.components.accounts.youtube.useLoginForSearchKey
import app.n_zik.android.design.collection.CollectionRetryStatus
import app.n_zik.android.design.loading.InlineLoader
import app.n_zik.android.data.youtube.actions.rememberYouTubeAction
import app.n_zik.android.feature.search.components.paging.ItemsPageScope
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.innertube.requests.search.YouTubeSearchHistory
import app.n_zik.innertube.commands.YouTubeAction
import app.n_zik.innertube.requests.search.searchHistory

private sealed interface Removal {
    class One(val query: String) : Removal
    data object All : Removal
}

private suspend fun YouTubeAction.updateSearchHistory(
    command: Removal?,
    previous: YouTubeSearchHistory?,
    allowed: () -> Boolean,
): YouTubeSearchHistory = withContext(NzikDispatchers.DATA) {
    when (command) {
        is Removal.One -> checkNotNull(previous).removeQuery(command.query)
        Removal.All -> checkNotNull(previous).clear()
        null -> searchHistory(allowed)
    }
}

// Keep pending work at screen scope when the history scrolls out of the lazy viewport.
@Composable
internal fun rememberRemoteSearchHistory(scope: ItemsPageScope, onSearch: (String) -> Unit): (@Composable () -> Unit)? {
    val context = LocalContext.current.applicationContext
    val account = rememberYouTubeAction() ?: return null
    return key(account, scope) {
        var snapshot by remember { mutableStateOf<YouTubeSearchHistory?>(null) }
        var pending by remember { mutableStateOf<Removal?>(null) }
        var confirming by remember { mutableStateOf(false) }
        var confirmed by remember { mutableStateOf<Removal?>(null) }
        var revision by remember { mutableIntStateOf(0) }
        var failure by remember { mutableStateOf<Int?>(null) }
        val allowed = remember(scope, context) {
            {
                scope.permitsHistory(context)
            }
        }
        LaunchedEffect(revision) {
            val command = confirmed
            val previous = snapshot
            snapshot = null
            failure = null
            try {
                snapshot = account.updateSearchHistory(command, previous, allowed)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("RemoteSearchHistory").w("Search history unavailable (%s)", error.javaClass.simpleName)
                failure = if (command == null) R.string.common_load_failed else R.string.search_youtube_history_uncertain
            } finally {
                confirmed = null
            }
        }
        val title = stringResource(R.string.search_youtube_history_title, account.channel)
        val clear = stringResource(R.string.search_youtube_history_clear)
        fun confirm(command: Removal) {
            if (confirmed != null || snapshot == null || confirming) return
            pending = command
            confirming = true
        }
        DialogPresence(visible = confirming, onHidden = { pending = null }) {
            val choice = pending
            ConfirmationDialog(
                title = title,
                text = if (choice is Removal.One) {
                    stringResource(R.string.search_youtube_history_remove_confirm, choice.query, account.channel)
                } else stringResource(R.string.search_youtube_history_clear_confirm, account.channel),
                confirmText = if (choice is Removal.One) stringResource(R.string.common_action_delete) else clear,
                onDismiss = { confirming = false },
                onConfirm = {
                    if (confirming && choice != null && pending === choice && confirmed == null && snapshot != null) {
                        confirmed = choice
                        revision++
                    }
                },
            )
        }
        val content: @Composable () -> Unit = {
            RemoteHistoryContent(
                history = snapshot,
                error = failure,
                busy = confirmed != null,
                title = title,
                clear = clear,
                onRetry = { revision++ },
                onSearch = onSearch,
                confirm = ::confirm,
            )
        }
        content
    }
}

private fun ItemsPageScope.permitsHistory(context: Context): Boolean =
searchWithAccount == true && isCurrent(context) &&
    context.preferences.getBoolean(useLoginForSearchKey, true) &&
    !context.preferences.getBoolean(pauseSearchHistoryKey, false)

@Composable
private fun RemoteHistoryContent(
    history: YouTubeSearchHistory?,
    error: Int?,
    busy: Boolean,
    title: String,
    clear: String,
    onRetry: () -> Unit,
    onSearch: (String) -> Unit,
    confirm: (Removal) -> Unit,
) {
    when {
        error != null -> CollectionRetryStatus(stringResource(error), onRetry = onRetry)
        history == null || busy -> InlineLoader(size = 48.dp)
        else -> SearchHistorySection(
            visible = history.queries.isNotEmpty(),
            queries = history.queries,
            title = title,
            clearLabel = clear,
            canDelete = history::canRemove,
            clearAvailable = history.queries.any(history::canRemove),
            onQueryClick = onSearch,
            onQueryDelete = { confirm(Removal.One(it)) },
            onQueryDeleteAll = { confirm(Removal.All) },
        )
    }
}
