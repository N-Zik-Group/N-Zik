package app.n_zik.android.feature.library.media.dialog

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.core.uri.ExternalUris

/** "Listen on" dialog: opens the current media on an external app (YouTube / YouTube Music) via the shared [ValueSelectorDialog]. */
@Composable
fun ListenOnDialog(
    mediaId: String,
    onDismiss: () -> Unit,
    onPlayOnUrl: (String) -> Unit
) {
    ValueSelectorDialog(
        title = stringResource(R.string.player_listen_on_title),
        onDismiss = onDismiss,
        selectedValue = Info("none", null),
        values = listOf(
            Info(
                ExternalUris.youtube(mediaId),
                stringResource(R.string.player_action_listen_on_youtube)
            ),
            Info(
                ExternalUris.youtubeMusic(mediaId),
                stringResource(R.string.player_action_listen_on_youtube_music)
            ),
        ),
        onValueSelected = {
            onPlayOnUrl(it.id)
        },
        dismissOnSelection = false,
        valueText = { it.name ?: "" }
    )
}
