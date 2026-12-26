package app.n_zik.android.design.menu.header

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R

/** Opens Maintenance on tap and its settings on long press. */
@Composable
fun MaintenanceMenuItem(
    onOpen: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    onConsume: () -> Unit = {}
) {
    BurgerMenuItem(
        iconRes = R.drawable.shield_checkmark,
        label = stringResource(R.string.maintenance_title),
        onShortTap = onOpen,
        onLongTap = onLongClick,
        modifier = modifier,
        onConsume = onConsume,
    )
}
