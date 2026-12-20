package app.n_zik.android.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.ui.FullPageLoader
import app.n_zik.android.utils.center
import app.n_zik.android.utils.secondary
import app.n_zik.android.R
import app.n_zik.android.ui.styling.typography

/**
 * Centered "no connection" message shown instead of an endless spinner when a
 * screen cannot load its online content while the device is offline.
 */
@Composable
fun OfflineContent(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = stringResource(R.string.common_load_failed_no_connection),
            style = typography().m.secondary.center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
    }
}

/**
 * Shows [OfflineContent] offline and [FullPageLoader] while fetching online.
 * @param onReconnect Called once per offline-to-online transition.
 */
@Composable
fun OfflineAwareLoader(
    isOnline: Boolean,
    modifier: Modifier = Modifier,
    onReconnect: (() -> Unit)? = null
) {
    var wasOnline by remember { mutableStateOf(true) }
    LaunchedEffect(isOnline) {
        if (isOnline && !wasOnline) onReconnect?.invoke()
        wasOnline = isOnline
    }

    if (isOnline) {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center
        ) {
            FullPageLoader()
        }
    } else {
        OfflineContent(modifier = modifier)
    }
}
