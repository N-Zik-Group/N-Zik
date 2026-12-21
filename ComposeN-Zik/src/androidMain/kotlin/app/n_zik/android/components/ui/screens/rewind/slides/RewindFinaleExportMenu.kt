package app.n_zik.android.components.ui.screens.rewind.slides

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.n_zik.android.R
import app.n_zik.android.components.glass.menu.SampledMenuSheet
import app.n_zik.android.components.menu.GridMenu
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.ui.icons.iconBadgeBackground
import app.n_zik.android.components.ui.screens.rewind.rewindShareCaptureActive
import app.n_zik.android.enums.appearance.MenuStyle
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.core.settings.menuStyleKey
import app.n_zik.android.core.settings.rememberPreference

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RewindFinaleExportMenu(
    showExportMenu: Boolean,
    onDismiss: () -> Unit,
    regenConfirmed: () -> Boolean,
    onRegenerationConfirmation: (Boolean) -> Unit,
    regeneratesPeriodPlaylist: Boolean,
    onRegenerate: (suspend () -> Int)?,
    regenScope: CoroutineScope,
    onShareSlide: (() -> Unit)?,
    onShare: () -> Unit,
    onRestart: () -> Unit,
) {
    // The measured surface is capped in both hosts; List/Grid retain their own scrolling.
    SampledMenuSheet(
        showSheet = showExportMenu && !rewindShareCaptureActive.value,
        onDismissRequest = onDismiss,
        maxHeightFraction = 0.5f,
        containerColor = Color.Transparent,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = (uiRoundnessShape() as? RoundedCornerShape)?.let {
            RoundedCornerShape(
                topStart = it.topStart,
                topEnd = it.topEnd,
                bottomStart = CornerSize(0.dp),
                bottomEnd = CornerSize(0.dp)
            )
        } ?: uiRoundnessShape(),
    ) {
        // The same style toggle as the song item menu (settings: list or grid) - the
        // entries are defined once and rendered in whichever layout the user picked.
        val menuStyle by rememberPreference(menuStyleKey, MenuStyle.List)
        val exportTitle = stringResource(R.string.rewind_finale_export_options)
        val regenLabel = stringResource(
            if (regenConfirmed()) R.string.rewind_finale_playlist_updated
            else if (regeneratesPeriodPlaylist) R.string.rewind_finale_action_regenerate_playlist
            else R.string.rewind_finale_action_regenerate_all_time
        )
        val onExportPage: (() -> Unit)? = onShareSlide?.let {
            {
                onDismiss()
                it()
            }
        }
        val onRegenerateAction: (() -> Unit)? = onRegenerate?.let {
            {
                regenScope.launch {
                    val count = it()
                    if (count > 0) {
                        onRegenerationConfirmation(true)
                        delay(2_000)
                        onRegenerationConfirmation(false)
                    }
                }
            }
        }
        if (menuStyle == MenuStyle.List) {
            ListMenu.Menu(title = exportTitle) {
                if (onExportPage != null) {
                    ListMenu.Entry(
                        text = stringResource(R.string.rewind_finale_export_page),
                        icon = { ExportMenuIcon(R.drawable.share_social) },
                        onClick = onExportPage
                    )
                }
                if (onRegenerateAction != null) {
                    ListMenu.Entry(
                        text = regenLabel,
                        icon = { ExportMenuIcon(R.drawable.refresh) },
                        onClick = onRegenerateAction
                    )
                }
                ListMenu.Entry(
                    text = stringResource(R.string.rewind_finale_share),
                    icon = { ExportMenuIcon(R.drawable.share_social) },
                    onClick = {
                        onDismiss()
                        onShare()
                    }
                )
                ListMenu.Entry(
                    text = stringResource(R.string.rewind_finale_play_again),
                    icon = { ExportMenuIcon(R.drawable.refresh) },
                    onClick = {
                        onDismiss()
                        onRestart()
                    }
                )
            }
        } else {
            GridMenu.Menu(title = exportTitle) {
                if (onExportPage != null) {
                    item {
                        GridMenu.Entry(
                            iconHasOwnBackground = true,
                            text = stringResource(R.string.rewind_finale_export_page),
                            icon = { ExportMenuIcon(R.drawable.share_social) },
                            onClick = onExportPage
                        )
                    }
                }
                if (onRegenerateAction != null) {
                    item {
                        GridMenu.Entry(
                            iconHasOwnBackground = true,
                            text = regenLabel,
                            icon = { ExportMenuIcon(R.drawable.refresh) },
                            onClick = onRegenerateAction
                        )
                    }
                }
                item {
                    GridMenu.Entry(
                        iconHasOwnBackground = true,
                        text = stringResource(R.string.rewind_finale_share),
                        icon = { ExportMenuIcon(R.drawable.share_social) },
                        onClick = {
                            onDismiss()
                            onShare()
                        }
                    )
                }
                item {
                    GridMenu.Entry(
                        iconHasOwnBackground = true,
                        text = stringResource(R.string.rewind_finale_play_again),
                        icon = { ExportMenuIcon(R.drawable.refresh) },
                        onClick = {
                            onDismiss()
                            onRestart()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExportMenuIcon(iconRes: Int) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .iconBadgeBackground(
                colorPalette().accent.copy(alpha = 0.1f),
                uiRoundnessShape()
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = colorPalette().accent,
            modifier = Modifier.size(18.dp)
        )
    }
}
