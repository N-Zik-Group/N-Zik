package app.n_zik.android.feature.home.screen.ondevice

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.glass.controls.PageButton
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.helpers.ui.bold

@Composable
internal fun LazyItemScope.OnDevicePermissionDenied(onOpenSettings: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillParentMaxSize()
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                painter = painterResource(R.drawable.locked),
                tint = colorPalette().textDisabled,
                contentDescription = null,
                modifier = Modifier.fillMaxSize( .4f )
            )

            BasicText(
                text = stringResource( R.string.library_local_media_permission_message ),
                style = typography().m.copy( color = colorPalette().textDisabled )
            )

            Spacer( Modifier.height( 20.dp ) )

            PageButton(
                border = BorderStroke( 2.dp, colorPalette().accent ),
                colors = ButtonDefaults.buttonColors().copy( containerColor = Color.Transparent ),
                onClick = onOpenSettings,
            ) {
                BasicText(
                    text = stringResource( R.string.visualizer_action_open_permission_settings ),
                    style = typography().l.bold.copy( color = colorPalette().accent )
                )
            }
        }
    }
}
