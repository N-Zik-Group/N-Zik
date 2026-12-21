package app.n_zik.android.feature.library.playlists.screen.actions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.design.collection.CollectionButtonToolbar
import app.n_zik.android.data.database.mappings.isPlaylistBookmarked
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.models.Playlist
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.feature.library.playlists.screen.tracks.DisabledPlaylistAction
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.helpers.ui.medium

@Composable
internal fun OnlinePlaylistActions(
    hasPlaylistPage: Boolean,
    isInitialLoading: Boolean,
    localPlaylist: Playlist?,
    toolbarLoading: Boolean,
    toolbarButtons: List<Button>,
    importAction: () -> Button?,
    canBookmark: () -> Boolean,
    onBookmark: (isBookmarked: Boolean) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(top = 10.dp)
            .fillMaxWidth()
    ) {
        if (hasPlaylistPage) {
            val bookmarkAction: @Composable () -> Unit = {
                val isBookmarked = isPlaylistBookmarked(localPlaylist)
                val bookmarkEnabled = canBookmark()
                val bookmarkLabel = if (isBookmarked) R.string.library_action_remove_bookmark
                    else R.string.library_action_bookmark
                HeaderIconButton(
                    icon = if (isBookmarked) R.drawable.bookmark else R.drawable.bookmark_outline,
                    color = when {
                        !bookmarkEnabled -> colorPalette().textDisabled
                        isBookmarked -> colorPalette().favoritesIcon
                        else -> colorPalette().text
                    },
                    contentDescription = stringResource(bookmarkLabel),
                    enabled = bookmarkEnabled,
                    modifier = Modifier.padding(horizontal = 5.dp).clip(uiRoundnessShape()),
                    onClick = {
                        if (bookmarkEnabled) onBookmark(isBookmarked)
                    },
                    onLongClick = { Toaster.i(bookmarkLabel) }
                )
            }

            CollectionButtonToolbar(
                bookmark = bookmarkAction,
                buttons = toolbarButtons,
                enabled = !toolbarLoading,
                availableWhileDisabled = importAction(),
            )
        } else if (isInitialLoading) {
            CollectionButtonToolbar(
                bookmark = {
                    DisabledPlaylistAction(
                        if (localPlaylist?.isYoutubePlaylist == true) R.drawable.bookmark
                        else R.drawable.bookmark_outline,
                    )
                },
                buttons = toolbarButtons,
                enabled = false,
                availableWhileDisabled = importAction(),
            )
        } else {
            BasicText(
                text = stringResource(R.string.playlist_operation_wait_message),
                style = typography().xxs.medium,
                maxLines = 1
            )
        }
    }
}
