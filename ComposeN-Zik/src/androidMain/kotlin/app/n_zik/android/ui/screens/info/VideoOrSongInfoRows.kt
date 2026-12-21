package app.n_zik.android.ui.screens.info

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.ui.loading.ShimmerSlot
import app.n_zik.android.core.metadata.cleanPrefix
import app.n_zik.android.components.ui.loading.ItemTextPlaceholder
import app.n_zik.android.components.ui.loading.MeasuredMetadataPlaceholder
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.ui.styling.uiRoundnessShape

@Composable
internal fun InfoRow(
    shimmer: Boolean,
    label: String,
    value: String,
    showArrow: Boolean,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val displayValue = cleanPrefix(value).takeIf(String::isNotBlank)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(uiRoundnessShape())
            .then(if (!shimmer && onClick != null && (showArrow || !enabled)) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(vertical = 4.dp, horizontal = 4.dp)
    ) {
        ShimmerSlot(shimmer, placeholder = {
            Column {
                MeasuredMetadataPlaceholder(label, typography().xs)
                ItemTextPlaceholder(
                    text = displayValue,
                    style = typography().xs,
                    modifier = Modifier.padding(end = if (showArrow) 16.dp else 0.dp),
                    maxLines = 2,
                )
            }
        }) {
            if (displayValue != null) {
                Text(
                    text = label,
                    style = typography().xs,
                    color = colorPalette().accent
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = displayValue ?: label,
                    style = typography().xs,
                    color = if (displayValue == null) colorPalette().accent else colorPalette().text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (showArrow) {
                    Icon(
                        painter = painterResource(R.drawable.chevron_forward),
                        contentDescription = null,
                        tint = colorPalette().accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun StatItem(
    label: String,
    value: String?,
    shimmer: Boolean
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 4.dp)
    ) {
        ShimmerSlot(shimmer, placeholder = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (value != null) MeasuredMetadataPlaceholder(value, typography().xxs, maxLines = 1)
                else ItemTextPlaceholder(null, typography().xxs, Modifier.width(28.dp), width = 1f)
                MeasuredMetadataPlaceholder(label, typography().xxs)
            }
        }) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = value ?: "-",
                    style = typography().xxs,
                    color = colorPalette().text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = label,
                    style = typography().xxs,
                    color = colorPalette().text,
                )
            }
        }
    }
}
