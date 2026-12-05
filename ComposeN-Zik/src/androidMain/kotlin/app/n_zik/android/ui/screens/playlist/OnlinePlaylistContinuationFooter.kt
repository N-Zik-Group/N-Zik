package app.n_zik.android.ui.screens.playlist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.components.ui.UiButton
import app.n_zik.android.typography
import app.n_zik.android.ui.items.SongItemPlaceholders
import app.n_zik.android.utils.secondary
@Composable
internal fun OnlinePlaylistContinuationFooter(
    isLoading: () -> Boolean,
    canLoadMore: () -> Boolean,
    onRetry: () -> Unit,
) {
    if (isLoading()) {
        SongItemPlaceholders(count = 1)
    } else {
        val canLoadMore = canLoadMore()
        Column(
            Modifier.fillMaxWidth().padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!canLoadMore) {
                BasicText(stringResource(R.string.common_load_failed), style = typography().s.secondary)
            }
            UiButton(onClick = onRetry) {
                Text(stringResource(if (canLoadMore) R.string.common_action_show_more else R.string.common_action_retry))
            }
        }
    }
}
