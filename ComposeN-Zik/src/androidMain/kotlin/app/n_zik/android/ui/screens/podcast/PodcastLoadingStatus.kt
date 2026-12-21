package app.n_zik.android.ui.screens.podcast

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.components.ui.buttons.UiTextButton
import app.n_zik.android.components.ui.collection.CollectionPageStatus
import app.n_zik.android.components.ui.collection.CollectionRetryStatus
import app.n_zik.android.components.ui.loading.OfflineAwareLoader
import app.n_zik.android.ui.styling.colorPalette

@Composable
internal fun podcastEpisodeLoadingLabel(loadedEpisodeCount: Int): String {
    val loading = stringResource(R.string.common_loading_message)
    return if (loadedEpisodeCount > 0) {
        pluralStringResource(
            R.plurals.podcast_episode_count_with_duration,
            loadedEpisodeCount, loadedEpisodeCount, loading,
        )
    } else {
        loading
    }
}

/** Displays terminal failures and empty feeds separately from an active request. */
@Composable
internal fun PodcastLoadingStatus(
    status: PodcastPageStatus,
    isOnline: Boolean,
    onPlaylistActions: (() -> Unit)? = null,
    onRetry: () -> Unit,
) {
    CollectionPageStatus {
        when (status) {
            PodcastPageStatus.Loading -> OfflineAwareLoader(
                isOnline = isOnline,
                modifier = Modifier.fillMaxSize().testTag("podcast-loading"),
            )
            PodcastPageStatus.Empty -> PodcastEmptyEpisodes()
            PodcastPageStatus.Error -> PodcastLoadError(isOnline, onPlaylistActions, onRetry)
            PodcastPageStatus.Content -> Unit
        }
    }
}

@Composable
internal fun PodcastLoadError(
    isOnline: Boolean,
    onPlaylistActions: (() -> Unit)? = null,
    onRetry: () -> Unit,
    partial: Boolean = false,
) {
    val message = when {
        !isOnline -> R.string.common_error_no_internet
        partial -> R.string.podcast_episodes_incomplete
        else -> R.string.common_error_title
    }
    CollectionRetryStatus(
        message = stringResource(message),
        onRetry = onRetry,
        secondaryAction = {
            if (onPlaylistActions != null) {
                UiTextButton(onClick = onPlaylistActions) { Text(stringResource(R.string.playlist_actions_title)) }
            }
        },
    )
}

/** Keeps an empty episode shelf visible below the valid podcast metadata and actions. */
@Composable
internal fun PodcastEmptyEpisodes() {
    Text(
        text = stringResource(R.string.common_empty_items),
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        color = colorPalette().text,
        textAlign = TextAlign.Center,
    )
}
