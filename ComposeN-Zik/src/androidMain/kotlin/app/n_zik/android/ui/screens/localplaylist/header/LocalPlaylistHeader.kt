package app.n_zik.android.ui.screens.localplaylist.header

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.toolbar.GlassToolbarColumn
import app.n_zik.android.components.glass.toolbar.GlassToolbarRow
import app.n_zik.android.components.playlist.LocalPlaylistHeaderSurfaceScope
import app.n_zik.android.components.playlist.localPlaylistHeaderSurface
import app.n_zik.android.components.tab.toolbar.Button
import app.n_zik.android.ui.components.themed.HeaderWithIcon

@Composable
internal fun LocalPlaylistHeader(
    title: () -> String,
    glassSettings: GlassSettings,
    glassActions: Boolean,
    bookmark: () -> Button?,
    shuffle: Button,
    recommendation: Button?,
    artwork: @Composable RowScope.() -> Unit,
    summary: @Composable RowScope.() -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
    ) {
        HeaderWithIcon(
            title = title(),
            iconId = R.drawable.playlist,
            enabled = true,
            showIcon = false,
            modifier = Modifier.padding(bottom = 8.dp),
            onClick = {}
        )
    }

    LocalPlaylistHeaderSurfaceScope(glassSettings) { exported ->
        Row(
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .localPlaylistHeaderSurface(glassSettings, exported)
        ) {
            artwork()
            summary()

            Column(
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(end = 12.dp)
            ) {
                bookmark()?.let { bookmark ->
                    if (glassActions) {
                        GlassToolbarRow(actionCount = 1, settings = glassSettings) {
                            bookmark.ToolBarButton()
                        }
                    } else {
                        bookmark.ToolBarButton()
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
                if (glassActions) {
                    GlassToolbarColumn(actionCount = if (recommendation != null) 2 else 1, settings = glassSettings) {
                        shuffle.ToolBarButton()
                        recommendation?.ToolBarButton()
                    }
                } else {
                    shuffle.ToolBarButton()
                    if (recommendation != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        recommendation.ToolBarButton()
                    }
                }
            }
        }
    }
}
