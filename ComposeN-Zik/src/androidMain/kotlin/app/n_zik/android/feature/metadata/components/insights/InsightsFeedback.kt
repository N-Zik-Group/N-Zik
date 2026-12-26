// Adapted from RiPlay (GPL-3.0, license checked at upstream revision f69d6760bd09b29e18591cdc1339d3dd8b6bdf55).
package app.n_zik.android.feature.metadata.components.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.design.styling.center
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.secondary
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography

@Composable
internal fun InsightsMissingEntity() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colorPalette().background0),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = stringResource(R.string.common_load_failed),
            style = typography().m.secondary.center
        )
    }
}

@Composable
internal fun BoxScope.InsightsRating(rating: Float) {
    Row(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.star_brilliant),
            contentDescription = null,
            tint = Color(0xFFFFC107),
            modifier = Modifier.size(10.dp)
        )
        BasicText(
            text = String.format("%.1f", rating),
            style = typography().xxs.semiBold
        )
    }
}
