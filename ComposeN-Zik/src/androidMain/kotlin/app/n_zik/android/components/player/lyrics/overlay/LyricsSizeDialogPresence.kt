package app.n_zik.android.components.player.lyrics.overlay

import androidx.compose.runtime.Composable

import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.dialog.common.LyricsSizeDialog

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
