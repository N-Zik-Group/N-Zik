package app.n_zik.android.feature.player.components.lyrics.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.glass.overlay.GlassOverlayControls
import app.n_zik.android.design.glass.overlay.GlassOverlayIconButton as IconButton
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.DefaultDarkColorPalette

@Composable
internal fun BoxScope.LyricsOverlayControls(
    showLyricsThumbnail: Boolean,
    autoScrollEnabled: Boolean,
    onRecenter: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().align(Alignment.BottomEnd)) {
        GlassOverlayControls(
            showThumbnail = showLyricsThumbnail,
            circularThumbnail = thumbnailShape() == CircleShape,
        ) {
            AnimatedVisibility(
                visible = !autoScrollEnabled,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut()
            ) {
                IconButton(
                    icon = R.drawable.locate,
                    color = DefaultDarkColorPalette.text,
                    contentDescription = stringResource(R.string.accessibility_recenter),
                    modifier = Modifier.padding(all = 4.dp),
                    iconSize = 24.dp,
                    contentPadding = 6.dp,
                    onClick = onRecenter,
                )
            }

            IconButton(
                icon = R.drawable.settings,
                color = DefaultDarkColorPalette.text,
                contentDescription = stringResource(R.string.settings_title),
                modifier = Modifier.padding(all = 4.dp),
                iconSize = 24.dp,
                contentPadding = 6.dp,
                onClick = onSettingsClick
            )
        }
    }
}
