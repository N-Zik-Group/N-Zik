package app.n_zik.android.design.menu

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.runtime.Composable
import app.n_zik.android.design.styling.colorPalette

@Composable
internal fun MenuSelectionIndicator(isSelected: Boolean) {
    AnimatedVisibility(
        visible = isSelected,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut()
    ) {
        RadioButton(
            selected = true,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = colorPalette().accent,
                unselectedColor = colorPalette().textSecondary
            )
        )
    }
}
