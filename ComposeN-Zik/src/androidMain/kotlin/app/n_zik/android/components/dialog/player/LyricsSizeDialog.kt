package app.n_zik.android.components.dialog.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.frame.ButtonRow
import app.n_zik.android.components.dialog.common.frame.DefaultDialog
import app.n_zik.android.components.dialog.common.frame.DialogButton
import app.n_zik.android.components.dialog.common.frame.dialogResetAction
import app.n_zik.android.components.glass.dialog.GlassDialogIconButton as IconButton
import app.n_zik.android.components.glass.dialog.glassDialogButtonBackground
import app.n_zik.android.components.ui.sliders.SliderControl
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.favoritesIcon
import app.n_zik.android.ui.styling.surfaceColor
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.utils.configuration.isLandscape
import app.n_zik.android.core.settings.lyricsSizeKey
import app.n_zik.android.core.settings.lyricsSizeLKey
import app.n_zik.android.core.settings.rememberPreference

/** Lyrics size tuning dialog on the shared [DefaultDialog]: one slider in portrait, one in landscape. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun LyricsSizeDialog(
    onDismiss: () -> Unit,
    sizeValue: (Float) -> Unit,
    sizeValueL: (Float) -> Unit,
) {
    val defaultSize = 20f
    var lyricsSize by rememberPreference(lyricsSizeKey, defaultSize)
    var lyricsSizeL by rememberPreference(lyricsSizeLKey, defaultSize)
    DefaultDialog(
        title = stringResource(R.string.lyrics_size),
        onDismiss = {
            sizeValue(lyricsSize)
            sizeValueL(lyricsSizeL)
            onDismiss()
        },
        footer = {
            ButtonRow(listOf(DialogButton(stringResource(R.string.common_action_close), onClick = {
                sizeValue(lyricsSize)
                sizeValueL(lyricsSizeL)
                onDismiss()
            }, danger = true)))
        }
    ) {

        if (!isLandscape) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
            ) {
                IconButton(
                    foregroundFilm = surfaceColor(colorPalette().background2),
                    onClick = {
                        lyricsSize = defaultSize
                    },
                    icon = R.drawable.text,
                    color = colorPalette().favoritesIcon,
                    modifier = Modifier
                        .dialogResetAction(R.string.lyrics_size)
                        .size(24.dp)
                        .glassDialogButtonBackground(
                            backgroundColor = Color.Transparent,
                            shape = uiRoundnessShape(),
                            filmColor = surfaceColor(colorPalette().background2)
                        )
                )

                SliderControl(
                    state = lyricsSize,
                    onSlide = { lyricsSize = it },
                    onSlideComplete = {},
                    toDisplay = { "%.0f".format(it) },
                    stepSize = 1f,
                    range = 18f..100f,
                    defaultValue = defaultSize,
                    snapToDefault = false,
                )
            }
        }
        if (isLandscape) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
            ) {
                IconButton(
                    foregroundFilm = surfaceColor(colorPalette().background2),
                    onClick = {
                        lyricsSizeL = defaultSize
                    },
                    icon = R.drawable.text,
                    color = colorPalette().favoritesIcon,
                    modifier = Modifier
                        .dialogResetAction(R.string.lyrics_size)
                        .size(24.dp)
                        .glassDialogButtonBackground(
                            backgroundColor = Color.Transparent,
                            shape = uiRoundnessShape(),
                            filmColor = surfaceColor(colorPalette().background2)
                        )
                )

                SliderControl(
                    state = lyricsSizeL,
                    onSlide = { lyricsSizeL = it },
                    onSlideComplete = {},
                    toDisplay = { "%.0f".format(it) },
                    range = 18f..100f,
                    stepSize = 1f,
                    defaultValue = defaultSize,
                    snapToDefault = false,
                )
            }
        }
    }
}
