package app.n_zik.android.ui.screens.statistics

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.glass.controls.glassChipBackground
import app.n_zik.android.components.settings.common.controls.SettingsEntry
import app.n_zik.android.components.ui.loading.ShimmerSlot
import app.n_zik.android.components.ui.loading.ItemTextPlaceholder
import app.n_zik.android.components.ui.loading.MeasuredMetadataPlaceholder
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.thumbnailShape
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.utils.ui.color
import app.n_zik.android.utils.ui.semiBold

@Composable
internal fun StatisticsListeningSummary(title: String?, summary: String?, forceShimmer: Boolean) {
    val palette = colorPalette()
    val panel = Modifier.glassChipBackground(color = palette.accent, shape = thumbnailShape())
    val icon: @Composable () -> Unit = {
        Image(
            painter = painterResource(R.drawable.musical_notes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(palette.onAccent),
            modifier = Modifier.size(34.dp),
        )
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp)) {
        if (!forceShimmer && title != null && summary != null) {
            SettingsEntry(title = title, text = summary, onClick = {}, trailingContent = icon, modifier = panel)
        } else {
            val style = typography().xs.semiBold
            Row(
                modifier = panel.clip(uiRoundnessShape()).padding(12.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    val titleModifier = Modifier.padding(bottom = 4.dp)
                    ShimmerSlot(title == null || forceShimmer, placeholder = {
                        if (title == null) ItemTextPlaceholder(null, style, titleModifier, width = 0.55f)
                        else MeasuredMetadataPlaceholder(title, style, titleModifier)
                    }) {
                        if (title != null) BasicText(title, titleModifier, style = style.copy(color = palette.text))
                    }

                    ShimmerSlot(summary == null || forceShimmer, placeholder = {
                        if (summary == null) ItemTextPlaceholder(null, style, width = 0.7f)
                        else MeasuredMetadataPlaceholder(summary, style)
                    }) {
                        if (summary != null) BasicText(summary, style = style.copy(color = palette.textSecondary))
                    }
                }
                icon()
            }
        }
    }
}
