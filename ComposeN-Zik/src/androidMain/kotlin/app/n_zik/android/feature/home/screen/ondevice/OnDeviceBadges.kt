package app.n_zik.android.feature.home.screen.ondevice

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.onOverlay
import app.n_zik.android.design.styling.overlay

@Composable
internal fun OnDeviceFolderBadge(modifier: Modifier = Modifier, size: Dp = 24.dp) {
    val palette = colorPalette()
    Icon(
        painterResource(R.drawable.folder),
        stringResource(R.string.library_on_device_title),
        modifier.padding(4.dp).size(size),
        tint = palette.text,
    )
}

@Composable
internal fun OnDeviceCoverBadge(modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val palette = colorPalette()
    Box(
        modifier.size(size).padding(5.dp).background(palette.overlay, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.folder),
            stringResource(R.string.library_on_device_title),
            Modifier.size(16.dp),
            tint = palette.onOverlay,
        )
    }
}
