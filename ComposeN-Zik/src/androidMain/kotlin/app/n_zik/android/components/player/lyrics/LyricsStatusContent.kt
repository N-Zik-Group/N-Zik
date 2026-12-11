package app.n_zik.android.components.player.lyrics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.glass.GlassOverlayIconButton as IconButton
import app.n_zik.android.enums.lyrics.LyricsAlignment
import app.n_zik.android.enums.lyrics.LyricsFontSize
import app.n_zik.android.enums.lyrics.LyricsType
import app.n_zik.android.typography
import app.n_zik.android.ui.styling.PureBlackColorPalette
import app.n_zik.android.utils.center
import app.n_zik.android.utils.color
import app.n_zik.android.utils.medium

@Composable
internal fun BoxScope.LyricsStatusContent(
    showMissing: Boolean,
    showLoading: Boolean,
    type: LyricsType,
    fontSize: LyricsFontSize,
    customSize: Float,
    alignment: LyricsAlignment,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
) {
    if (showMissing) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp)
        ) {
            BasicText(
                text = stringResource(R.string.lyrics_not_available),
                style = typography().s.center.medium.color(PureBlackColorPalette.text),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    icon = R.drawable.refresh,
                    color = colorPalette().accent,
                    enabled = true,
                    onClick = onRetry,
                    modifier = Modifier
                        .padding(all = 8.dp)
                        .size(24.dp)
                )
                IconButton(
                    icon = R.drawable.pencil,
                    color = colorPalette().accent,
                    enabled = true,
                    onClick = onEdit,
                    modifier = Modifier
                        .padding(all = 8.dp)
                        .size(24.dp)
                )
            }
        }
    }

    if (showLoading) {
        LyricsLoadingShimmer(type, fontSize, customSize, alignment)
    }
}
