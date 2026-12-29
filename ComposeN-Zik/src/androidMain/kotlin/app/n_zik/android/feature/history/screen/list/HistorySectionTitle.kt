package app.n_zik.android.feature.history.screen.list

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.glass.controls.glassChipBackground
import app.n_zik.android.design.header.Title
import app.n_zik.android.design.layout.modifiers.shimmerEffect
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape

@Composable
internal fun HistorySectionTitle(title: String, modifier: Modifier = Modifier, shimmer: Boolean = false) {
    val shape = uiRoundnessShape()
    Title(
        title = title,
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .then(
                if (shimmer) Modifier.clip(shape).shimmerEffect().drawWithContent {}.clearAndSetSemantics {}
                else Modifier.glassChipBackground(color = colorPalette().accent, shape = shape)
            ),
    )
}
