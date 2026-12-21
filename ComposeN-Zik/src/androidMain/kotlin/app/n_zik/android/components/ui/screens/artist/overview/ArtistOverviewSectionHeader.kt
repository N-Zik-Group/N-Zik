package app.n_zik.android.components.ui.screens.artist.overview

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.glass.actions.GlassSectionAction
import app.n_zik.android.components.glass.actions.GlassSectionActions
import app.n_zik.android.components.navigation.header.HeaderActionCanvasSize
import app.n_zik.android.components.ui.icons.shuffleButtonIcon
import app.n_zik.android.components.ui.loading.InlineCircularLoader
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.utils.ui.semiBold

@Composable
internal fun ArtistOverviewSectionHeader(
    title: String,
    modifier: Modifier,
    canPlaySection: Boolean,
    isSectionLoading: Boolean,
    playbackEnabled: Boolean,
    onShuffle: () -> Unit,
    onPlay: () -> Unit,
    onMore: (() -> Unit)?,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Text(text = title, style = typography().m.semiBold, modifier = Modifier.weight(1f))
        val shuffleDescription = stringResource(R.string.home_action_shuffle)
        val playDescription = stringResource(R.string.home_action_play_all)
        if (isSectionLoading) {
            Box(
                Modifier.size(HeaderActionCanvasSize * 2, HeaderActionCanvasSize),
                contentAlignment = Alignment.Center,
            ) {
                InlineCircularLoader(
                    modifier = Modifier.size(24.dp),
                    color = colorPalette().textSecondary,
                )
            }
        }
        val shuffleIcon = shuffleButtonIcon()
        val actions = buildList {
            if (canPlaySection && !isSectionLoading) {
                add(GlassSectionAction(
                    icon = R.drawable.play,
                    contentDescription = playDescription,
                    enabled = playbackEnabled,
                    nativeEndPadding = 12.dp,
                    onClick = onPlay,
                ))
                add(GlassSectionAction(
                    icon = shuffleIcon,
                    contentDescription = shuffleDescription,
                    enabled = playbackEnabled,
                    nativeEndPadding = 12.dp,
                    onClick = onShuffle,
                ))
            }
            if (onMore != null) {
                add(GlassSectionAction(
                    icon = R.drawable.chevron_forward,
                    separateBefore = true,
                    contentDescription = title,
                    onClick = onMore,
                ))
            }
        }
        GlassSectionActions(actions)
    }
}
