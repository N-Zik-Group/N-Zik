package app.n_zik.android.ui.screens.player.overlay

import androidx.compose.runtime.Composable
import app.n_zik.android.components.dialog.common.presence.DialogPresence
import app.n_zik.android.components.dialog.player.ThumbnailLayoutControls
import app.n_zik.android.components.dialog.player.ThumbnailOffsetDialog

@Composable
internal fun PlayerThumbnailOffsetDialog(
    visible: Boolean,
    controls: ThumbnailLayoutControls,
    onDismiss: () -> Unit,
    spacingValue: (Float) -> Unit,
    spacingValueL: (Float) -> Unit,
    fadeValue: (Float) -> Unit,
    fadeValueEx: (Float) -> Unit,
    imageCoverSizeValue: (Float) -> Unit,
) {
    DialogPresence(visible = visible) {
        ThumbnailOffsetDialog(
            controls = controls,
            onDismiss = onDismiss,
            spacingValue = spacingValue,
            spacingValueL = spacingValueL,
            fadeValue = fadeValue,
            fadeValueEx = fadeValueEx,
            imageCoverSizeValue = imageCoverSizeValue,
        )
    }
}
