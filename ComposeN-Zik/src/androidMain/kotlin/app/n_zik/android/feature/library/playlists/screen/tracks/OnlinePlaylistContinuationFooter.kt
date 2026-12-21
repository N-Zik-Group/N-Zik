package app.n_zik.android.feature.library.playlists.screen.tracks

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.collection.CollectionRetryStatus
import app.n_zik.android.data.youtube.playlist.PlaylistContinuationStop
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.helpers.ui.secondary

@Composable
internal fun OnlinePlaylistContinuationFooter(
    isMix: Boolean,
    stop: PlaylistContinuationStop?,
    loaded: Int,
    declared: Int?,
    visible: Int,
    onRetry: (() -> Unit)?,
    modifier: Modifier,
) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!isMix && (declared != null || visible != loaded)) {
            val count = if (declared == null) {
                stringResource(R.string.playlist_observed_count, loaded, visible)
            } else {
                stringResource(R.string.playlist_declared_and_observed_count, declared, loaded, visible)
            }
            BasicText(
                text = count,
                modifier = Modifier.padding(horizontal = 16.dp),
                style = typography().s.secondary.copy(textAlign = TextAlign.Center),
            )
        }
        when (stop) {
            PlaylistContinuationStop.RequestFailed -> CollectionRetryStatus(
                message = stringResource(R.string.playlist_source_incomplete),
                onRetry = onRetry,
            )
            PlaylistContinuationStop.RepeatedToken -> CollectionRetryStatus(
                message = stringResource(R.string.playlist_source_incomplete),
            )
            PlaylistContinuationStop.DeclaredShortfall -> CollectionRetryStatus(
                message = stringResource(R.string.playlist_source_shortfall),
            )
            PlaylistContinuationStop.PageLimit -> CollectionRetryStatus(
                onRetry = onRetry,
                actionLabel = R.string.common_action_show_more,
            )
            null -> Unit
        }
    }
}
