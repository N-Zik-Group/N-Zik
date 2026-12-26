package app.n_zik.android.design.collection

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.design.styling.colorPalette

@Composable
internal fun DisabledCollectionAction(icon: Int) {
    HeaderIconButton(
        icon = icon,
        color = colorPalette().textDisabled,
        enabled = false,
        iconSize = if (icon == R.drawable.search_circle) 24.dp else 20.dp,
        modifier = Modifier.padding(horizontal = 5.dp),
        onClick = {},
    )
}
