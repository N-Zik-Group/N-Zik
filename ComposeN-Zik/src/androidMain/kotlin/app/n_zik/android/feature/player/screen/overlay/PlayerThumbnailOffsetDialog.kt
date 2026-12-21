package app.n_zik.android.feature.player.screen.overlay

import androidx.compose.runtime.Composable
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.player.dialog.ThumbnailLayoutControls
import app.n_zik.android.feature.player.dialog.ThumbnailOffsetDialog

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
