package app.n_zik.android.feature.podcast.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.design.collection.CollectionButtonToolbar
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.design.styling.colorPalette

@Composable
internal fun DisabledPodcastAction(icon: Int) {
    HeaderIconButton(
        icon = icon,
        color = colorPalette().textDisabled,
        enabled = false,
        iconSize = if (icon == R.drawable.search_circle) 24.dp else 20.dp,
        modifier = Modifier.padding(horizontal = 5.dp),
        onClick = {},
    )
}

@UnstableApi
internal fun LazyListScope.podcastActionItem(
    hasPage: () -> Boolean,
    toolbarButtons: List<Button>,
    toolbarLoading: Boolean,
    enabledWhileLoading: Button?,
    search: Search,
    bookmark: @Composable () -> Unit,
) {
    item(key = "actions", contentType = 0) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 10.dp).fillMaxWidth(),
        ) {
            if (hasPage()) {
                CollectionButtonToolbar(
                    bookmark = bookmark,
                    buttons = toolbarButtons,
                    enabled = !toolbarLoading,
                    availableWhileDisabled = enabledWhileLoading,
                )
            } else {
                CollectionButtonToolbar(
                    bookmark = { DisabledPodcastAction(R.drawable.bookmark_outline) },
                    buttons = toolbarButtons,
                    enabled = false,
                    availableWhileDisabled = enabledWhileLoading,
                )
            }
        }
        Column { search.SearchBar(this, barPadding = PaddingValues(10.dp)) }
    }
}
