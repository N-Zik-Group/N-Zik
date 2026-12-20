package app.n_zik.android.components.ui.screens.home.album

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.ui.styling.colorPalette
import androidx.compose.foundation.layout.BoxScope

@Composable
internal fun BoxScope.HomeAlbumReorderHandle(isDraggingItem: Boolean, modifier: Modifier) {
    Box(
        modifier = Modifier.padding(4.dp).size(32.dp).align(Alignment.TopEnd).zIndex(2f).then(modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.reorder),
            contentDescription = null,
            tint = if (isDraggingItem) colorPalette().accent else colorPalette().textDisabled,
        )
    }
}
