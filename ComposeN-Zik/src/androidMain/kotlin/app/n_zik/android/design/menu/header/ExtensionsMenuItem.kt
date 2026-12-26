package app.n_zik.android.design.menu.header

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R

/** Opens Extensions on tap and its settings on long press. */
@Composable
fun ExtensionsMenuItem(
    onOpen: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    onConsume: () -> Unit = {}
) {
    BurgerMenuItem(
        iconRes = R.drawable.extension,
        label = stringResource(R.string.modules_title),
        onShortTap = onOpen,
        onLongTap = onLongClick,
        modifier = modifier,
        onConsume = onConsume,
    )
}
