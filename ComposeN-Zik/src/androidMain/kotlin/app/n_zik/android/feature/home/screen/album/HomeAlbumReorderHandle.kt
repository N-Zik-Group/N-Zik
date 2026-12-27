package app.n_zik.android.feature.home.screen.album

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.BoxScope

import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette

@Composable
internal fun BoxScope.HomeAlbumReorderHandle(isDraggingItem: Boolean, title: String, modifier: Modifier) {
    Box(
        modifier = Modifier.size(48.dp).align(Alignment.TopEnd).zIndex(2f).then(modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.reorder),
            contentDescription = stringResource(R.string.common_reorder_item_button, title),
            modifier = Modifier.size(24.dp),
            tint = if (isDraggingItem) colorPalette().accent else colorPalette().textDisabled,
        )
    }
}
