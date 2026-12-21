package app.n_zik.android.feature.player.components.lyrics.overlay

import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.styling.PureBlackColorPalette
import app.n_zik.android.design.helpers.ui.center
import app.n_zik.android.design.helpers.ui.color
import app.n_zik.android.design.helpers.ui.medium
import app.n_zik.android.R
import app.n_zik.android.design.styling.typography
import androidx.compose.foundation.text.BasicText
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.BoxScope

@Composable
internal fun BoxScope.LyricsFetchErrorBanner(
    visible: Boolean,
    showlyricsthumbnail: Boolean,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { -it },
        exit = slideOutVertically { -it },
        modifier = Modifier.align(Alignment.TopCenter)
    ) {
        BasicText(
            text = stringResource(R.string.lyrics_fetch_error_message),
            style = typography().xs.center.medium.color(PureBlackColorPalette.text),
            modifier = Modifier
                .background(if (!showlyricsthumbnail) Color.Transparent else Color.Black.copy(0.4f))
                .padding(all = 8.dp)
                .fillMaxWidth()
        )
    }
}
