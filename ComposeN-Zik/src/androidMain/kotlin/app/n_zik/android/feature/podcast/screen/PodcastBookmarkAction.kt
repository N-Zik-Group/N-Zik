package app.n_zik.android.feature.podcast.screen

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.design.glass.toolbar.GlassToolbarRow
import app.n_zik.android.feature.library.playlists.menu.actions.PlaylistOwner
import app.n_zik.android.feature.podcast.components.PodcastBookmarkOperation
import app.n_zik.android.feature.podcast.components.actionLabel
import app.n_zik.android.feature.podcast.components.podcastBookmarkOperation
import app.n_zik.android.feature.podcast.components.togglePodcastBookmark
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.data.database.Database
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.design.helpers.toast.Toaster

@OptIn(UnstableApi::class)
@Composable
internal fun PodcastBookmarkAction(
    browseId: String,
    title: String,
    episodes: List<MediaItem>,
    owner: PlaylistOwner?,
    enabled: Boolean,
    onExistingImport: () -> Unit,
) {
    val existing by remember(browseId) { Database.playlistTable.findByBrowseId(browseId) }
        .collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
    var busy by remember(browseId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val actionLabel = podcastBookmarkOperation(existing).actionLabel
    GlassToolbarRow(actionCount = 1, compact = true) {
        HeaderIconButton(
            icon = if (existing != null) R.drawable.bookmark else R.drawable.bookmark_outline,
            contentDescription = stringResource(actionLabel),
            color = when {
                !enabled -> colorPalette().textDisabled
                existing != null -> colorPalette().favoritesIcon
                else -> colorPalette().text
            },
            modifier = Modifier.padding(horizontal = 5.dp).clip(uiRoundnessShape()),
            enabled = enabled && !busy,
            onClick = {
                if (enabled && !busy) {
                    busy = true
                    scope.launch {
                        try {
                            val operation = togglePodcastBookmark(browseId, title, episodes, owner)
                            if (operation == PodcastBookmarkOperation.ExistingImport) onExistingImport()
                            else Toaster.done()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Timber.tag("PodcastBookmark").e(error, "Unable to update local podcast bookmark")
                            Toaster.e(R.string.common_error_title)
                        } finally { busy = false }
                    }
                }
            },
            onLongClick = { Toaster.i(actionLabel) },
        )
    }
}
