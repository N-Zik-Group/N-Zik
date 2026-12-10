package app.n_zik.android.components.dialog.song

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.glass.GlassDialogOutlinedButton as OutlinedButton
import app.n_zik.android.components.glass.glassDialogButtonBackground
import app.n_zik.android.components.glass.glassDialogButtonBorder
import app.n_zik.android.components.glass.glassImageRim
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.surfaceColor
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.shimmerEffect

@Composable
internal fun EditMetadataCoverArt(
    coverBytes: ByteArray?,
    enabled: Boolean,
    loading: Boolean,
    onChangeCover: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(uiRoundnessShape())
            .background(surfaceColor(colorPalette().background1))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        if (coverBytes != null) {
            ImageCacheFactory.LocalAsyncImage(
                model = coverBytes,
                contentDescription = stringResource(R.string.metadata_cover_art),
                contentScale = ContentScale.Crop,
                fallback = null,
                shape = null,
                modifier = Modifier.size(56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .glassImageRim(RoundedCornerShape(8.dp)),
            )
        } else if (loading) {
            Spacer(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).shimmerEffect())
        } else {
            Canvas(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(surfaceColor(colorPalette().background2))
            ) {}
        }

        OutlinedButton(
            foregroundFilm = surfaceColor(colorPalette().background2),
            onClick = onChangeCover,
            enabled = enabled,
            modifier = Modifier
                .weight(1f)
                .glassDialogButtonBackground(
                    backgroundColor = Color.Transparent,
                    shape = uiRoundnessShape(),
                    filmColor = surfaceColor(colorPalette().background2)
                ),
            shape = uiRoundnessShape(),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = colorPalette().accent
            ),
            border = glassDialogButtonBorder(BorderStroke(1.dp, colorPalette().accent)),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(stringResource(R.string.metadata_action_change_cover))
        }
    }
}
