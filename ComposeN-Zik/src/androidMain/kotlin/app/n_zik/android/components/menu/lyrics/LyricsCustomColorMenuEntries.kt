package app.n_zik.android.components.menu.lyrics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.menu.GridMenu
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.menu.entries.AnimatedMenuContent
import app.n_zik.android.components.menu.entries.SettingIcon
import app.n_zik.android.ui.styling.uiRoundnessShape

@Composable
internal fun LyricsCustomColorListEntry(visible: Boolean, color: Int, onClick: () -> Unit) {
    AnimatedMenuContent(visible = visible) {
        ListMenu.Entry(
            text = stringResource(R.string.common_color_custom),
            onClick = onClick,
            icon = { SettingIcon(R.drawable.droplet) },
            trailingContent = { LyricsColorSwatch(color) },
        )
    }
}

@Composable
internal fun LyricsCustomColorGridEntry(color: Int, onClick: () -> Unit) {
    GridMenu.Entry(
        text = stringResource(R.string.common_color_custom),
        onClick = onClick,
        icon = { SettingIcon(R.drawable.droplet) },
        iconHasOwnBackground = true,
        trailingContent = { LyricsColorSwatch(color) },
    )
}

@Composable
private fun LyricsColorSwatch(color: Int) {
    Box(Modifier.size(24.dp).background(Color(color), shape = uiRoundnessShape()))
}
