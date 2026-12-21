package app.n_zik.android.feature.player.components.lyrics.overlay

import androidx.compose.runtime.Composable

import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.player.dialog.LyricsSizeDialog

@Composable
internal fun LyricsSizeDialogPresence(
    visible: Boolean,
    onDismiss: () -> Unit,
    onSizeChanged: (Float) -> Unit,
    onLandscapeSizeChanged: (Float) -> Unit,
) {
    DialogPresence(visible = visible) {
        LyricsSizeDialog(onDismiss = onDismiss, sizeValue = onSizeChanged, sizeValueL = onLandscapeSizeChanged)
    }
}
