package app.n_zik.android.feature.home.screen

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

import app.n_zik.android.R
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.styling.center
import app.n_zik.android.design.styling.color
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.onOverlay
import app.n_zik.android.design.styling.overlay
import app.n_zik.android.design.styling.semiBold

@Composable
internal fun BoxScope.CollectionSelection(checked: Boolean) {
    Icon(
        painter = painterResource(if (checked) R.drawable.checked_filled else R.drawable.unchecked_outline),
        contentDescription = null,
        tint = if (checked) colorPalette().accent else colorPalette().text,
        modifier = Modifier
            .padding(4.dp)
            .size(24.dp)
            .align(Alignment.TopStart)
            .zIndex(2f)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CollectionStatistic(text: String, typography: Typography, shape: Shape) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(colorPalette().overlay)
    ) {
        BasicText(
            text = text,
            style = typography.s.semiBold.center.color(colorPalette().onOverlay),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).basicMarquee(iterations = Int.MAX_VALUE)
        )
    }
}
