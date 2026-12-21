package app.n_zik.android.feature.player.components.background

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.Dialog
import app.n_zik.android.feature.settings.components.common.controls.SwitchSettingEntry
import app.n_zik.android.design.sliders.SliderControl
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.data.settings.blurStrengthKey
import app.n_zik.android.data.settings.playerBackdropKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.rotatingAlbumCoverKey

internal val PLAYER_BLUR_STRENGTH_RANGE = 0f..100f

class BlurAdjuster private constructor(
    activeState: MutableState<Boolean>,
    strengthState: MutableState<Float>,
    backdropState: MutableState<Float>,
    rotatingCoverState: MutableState<Boolean>
): Dialog {

    companion object {
        private const val DEFAULT_STRENGTH = 25f
        private const val DEFAULT_BACKDROP = 0f

        @Composable
        operator fun invoke() = BlurAdjuster(
            remember { mutableStateOf( false ) },
            rememberPreference( blurStrengthKey, DEFAULT_STRENGTH ),
            rememberPreference( playerBackdropKey, DEFAULT_BACKDROP ),
            rememberPreference( rotatingAlbumCoverKey, false )
        )
    }

    override val dialogTitle: String
        @Composable
        get() = stringResource( R.string.player_controls_blur_effect_title )

    var strength: Float by strengthState
    var backdrop: Float by backdropState
    var isCoverRotating: Boolean by rotatingCoverState
    override var isActive: Boolean by activeState

    fun onDismiss()  { isActive = false }

    @Composable
    override fun DialogBody() {
        Column(
            modifier = Modifier.wrapContentSize()
                               .padding( horizontal = 8.dp ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            //<editor-fold defaultstate="collapsed" desc="Blur slider">
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = { strength = DEFAULT_STRENGTH },
                    icon = R.drawable.drop_blur,
                    color = colorPalette().favoritesIcon,
                    modifier = Modifier.size(24.dp)
                )

                SliderControl(
                    state = strength,
                    onSlide = { strength = it },
                    onSlideComplete = {},
                    toDisplay = { "${it.toInt()}" },
                    range = PLAYER_BLUR_STRENGTH_RANGE,
                    stepSize = 1f,
                    defaultValue = DEFAULT_STRENGTH,
                    snapToDefault = false,
                )
            }
            //</editor-fold>
            //<editor-fold defaultstate="collapsed" desc="Backdrop slider">
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = { backdrop = DEFAULT_BACKDROP },
                    icon = R.drawable.drop_half_fill,
                    color = colorPalette().favoritesIcon,
                    modifier = Modifier.size( 24.dp )
                )

                SliderControl(
                    state = backdrop,
                    onSlide = { backdrop = it },
                    onSlideComplete = {},
                    toDisplay = { "${it.toInt()}" },
                    range = 0f..100f,
                    stepSize = 1f,
                    defaultValue = DEFAULT_BACKDROP,
                    snapToDefault = false,
                )
            }
            //</editor-fold>
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = { isCoverRotating = false },
                    icon = R.drawable.image,
                    color = colorPalette().favoritesIcon,
                    modifier = Modifier.size( 24.dp ).testTag("player.blur.reset-rotation")
                )

                SwitchSettingEntry(
                    title = stringResource( R.string.settings_player_rotating_artwork_title ),
                    text = "",
                    isChecked = isCoverRotating,
                    onCheckedChange = { isCoverRotating = it }
                )
            }
        }
    }
}
