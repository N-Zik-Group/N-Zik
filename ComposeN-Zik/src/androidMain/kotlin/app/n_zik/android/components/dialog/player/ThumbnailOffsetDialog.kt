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
import androidx.compose.ui.draw.rotate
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
import app.n_zik.android.enums.appearance.ThumbnailCoverType
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.favoritesIcon
import app.n_zik.android.ui.styling.surfaceColor
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.core.settings.VinylSizeKey
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.core.settings.thumbnailFadeExKey
import app.n_zik.android.core.settings.thumbnailFadeKey
import app.n_zik.android.core.settings.thumbnailSpacingKey
import app.n_zik.android.core.settings.thumbnailSpacingLKey

internal data class ThumbnailLayoutControls(
    val expanded: Boolean,
    val fadingEdge: Boolean,
    val landscape: Boolean,
    val animatedCover: Boolean,
    val coverType: ThumbnailCoverType,
) {
    val vinylSize: Boolean get() = animatedCover && coverType == ThumbnailCoverType.Vinyl
    val available: Boolean get() = vinylSize || expanded || fadingEdge
}

/** Thumbnail layout tuning dialog on the shared [DefaultDialog]: image cover size, edge fade and spacing sliders. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun ThumbnailOffsetDialog(
    controls: ThumbnailLayoutControls,
    onDismiss: () -> Unit,
    spacingValue: (Float) -> Unit,
    spacingValueL: (Float) -> Unit,
    fadeValue: (Float) -> Unit,
    fadeValueEx: (Float) -> Unit,
    imageCoverSizeValue: (Float) -> Unit
) {
    val defaultFade = 5f
    val defaultSpacing = 0f
    val defaultImageCoverSize = 50f
    var thumbnailSpacing by rememberPreference(thumbnailSpacingKey, defaultSpacing)
    var thumbnailSpacingL by rememberPreference(thumbnailSpacingLKey, defaultSpacing)
    var thumbnailFade by rememberPreference(thumbnailFadeKey, defaultFade)
    var thumbnailFadeEx by rememberPreference(thumbnailFadeExKey, defaultFade)
    var imageCoverSize by rememberPreference(VinylSizeKey, defaultImageCoverSize)
    DefaultDialog(
        title = stringResource(R.string.thumbnail_layout_dialog_title),
        onDismiss = {
            spacingValue(thumbnailSpacing)
            spacingValueL(thumbnailSpacingL)
            fadeValue(thumbnailFade)
            fadeValueEx(thumbnailFadeEx)
            imageCoverSizeValue(imageCoverSize)
            onDismiss()
        },
        footer = {
            ButtonRow(listOf(DialogButton(stringResource(R.string.common_action_close), onClick = {
                spacingValue(thumbnailSpacing)
                spacingValueL(thumbnailSpacingL)
                fadeValue(thumbnailFade)
                fadeValueEx(thumbnailFadeEx)
                imageCoverSizeValue(imageCoverSize)
                onDismiss()
            }, danger = true)))
        }
    ) {
        if (controls.vinylSize) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
            ) {
                IconButton(
                    foregroundFilm = surfaceColor(colorPalette().background2),
                    onClick = {
                        imageCoverSize = defaultImageCoverSize
                    },
                    icon = R.drawable.album,
                    color = colorPalette().favoritesIcon,
                    modifier = Modifier
                        .dialogResetAction(R.string.player_thumbnail_size)
                        .size(24.dp)
                        .glassDialogButtonBackground(
                            backgroundColor = Color.Transparent,
                            shape = uiRoundnessShape(),
                            filmColor = surfaceColor(colorPalette().background2)
                        )
                )

                SliderControl(
                    state = imageCoverSize,
                    onSlide = { imageCoverSize = it },
                    onSlideComplete = {
                        imageCoverSizeValue(imageCoverSize)
                    },
                    stepSize = 5f,
                    range = 50f..100f,
                    defaultValue = defaultImageCoverSize,
                    snapToDefault = false,
                )
            }
        }

        if (controls.fadingEdge) {
            if (controls.expanded) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                ) {
                    IconButton(
                        foregroundFilm = surfaceColor(colorPalette().background2),
                        onClick = {
                            thumbnailFadeEx = defaultFade
                        },
                        icon = R.drawable.droplet,
                        color = colorPalette().favoritesIcon,
                        modifier = Modifier
                            .dialogResetAction(R.string.settings_player_artwork_fading_edge_label)
                            .size(24.dp)
                            .glassDialogButtonBackground(
                                backgroundColor = Color.Transparent,
                                shape = uiRoundnessShape(),
                                filmColor = surfaceColor(colorPalette().background2)
                            )
                    )

                    SliderControl(
                        state = thumbnailFadeEx,
                        onSlide = { thumbnailFadeEx = it },
                        onSlideComplete = {},
                        toDisplay = { "%.0f".format(it) },
                        stepSize = 1f,
                        range = 0f..10f,
                        defaultValue = defaultFade,
                        snapToDefault = false,
                    )

                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                ) {
                    IconButton(
                        foregroundFilm = surfaceColor(colorPalette().background2),
                        onClick = {
                            thumbnailFade = defaultFade
                        },
                        icon = R.drawable.droplet,
                        color = colorPalette().favoritesIcon,
                        modifier = Modifier
                            .dialogResetAction(R.string.settings_player_artwork_fading_edge_label)
                            .size(24.dp)
                            .glassDialogButtonBackground(
                                backgroundColor = Color.Transparent,
                                shape = uiRoundnessShape(),
                                filmColor = surfaceColor(colorPalette().background2)
                            )
                    )

                    SliderControl(
                        state = thumbnailFade,
                        onSlide = { thumbnailFade = it },
                        onSlideComplete = {},
                        toDisplay = { "%.0f".format(it) },
                        stepSize = 1f,
                        range = 0f..10f,
                        defaultValue = defaultFade,
                        snapToDefault = false,
                    )
                }
            }
        }
        if (controls.expanded && !controls.landscape) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
            ) {
                IconButton(
                    foregroundFilm = surfaceColor(colorPalette().background2),
                    onClick = {
                        thumbnailSpacing = defaultSpacing
                    },
                    icon = R.drawable.burger,
                    color = colorPalette().favoritesIcon,
                    modifier = Modifier
                        .dialogResetAction(R.string.thumbnail_layout_spacing)
                        .size(24.dp)
                        .glassDialogButtonBackground(
                            backgroundColor = Color.Transparent,
                            shape = uiRoundnessShape(),
                            filmColor = surfaceColor(colorPalette().background2)
                        )
                )

                SliderControl(
                    state = thumbnailSpacing,
                    onSlide = { thumbnailSpacing = it },
                    onSlideComplete = {},
                    toDisplay = { "%.0f".format(it) },
                    range = -50f..50f,
                    defaultValue = defaultSpacing,
                    snapToDefault = false,
                    stepSize = 1f
                )
            }
        }
        if (controls.expanded && controls.landscape) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
            ) {
                IconButton(
                    foregroundFilm = surfaceColor(colorPalette().background2),
                    onClick = {
                        thumbnailSpacingL = defaultSpacing
                    },
                    icon = R.drawable.burger,
                    color = colorPalette().favoritesIcon,
                    modifier = Modifier
                        .dialogResetAction(R.string.thumbnail_layout_spacing)
                        .size(24.dp)
                        .glassDialogButtonBackground(
                            backgroundColor = Color.Transparent,
                            shape = uiRoundnessShape(),
                            filmColor = surfaceColor(colorPalette().background2)
                        )
                        .rotate(90f)
                )

                SliderControl(
                    state = thumbnailSpacingL,
                    onSlide = { thumbnailSpacingL = it },
                    onSlideComplete = {},
                    toDisplay = { "%.0f".format(it) },
                    range = -50f..50f,
                    defaultValue = defaultSpacing,
                    snapToDefault = false,
                    stepSize = 1f
                )
            }
        }
    }
}
