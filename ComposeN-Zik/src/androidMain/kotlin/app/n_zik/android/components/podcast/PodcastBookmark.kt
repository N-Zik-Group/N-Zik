package app.n_zik.android.components.podcast

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.compose.ui.res.stringResource
import app.n_zik.android.models.Playlist
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.core.rewind.RewindPlaylists.portablePlaylistName
import app.n_zik.android.components.ui.buttons.HeaderIconButton
import app.n_zik.android.ui.styling.favoritesIcon
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.R
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.components.glass.toolbar.GlassToolbarRow
import app.n_zik.android.components.menu.playlist.PlaylistOwner
import app.n_zik.android.components.menu.playlist.withSourcePlaylistOwner
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.isPodcastBrowseId
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import timber.log.Timber

internal enum class PodcastBookmarkOperation { Create, Remove, ExistingImport }

/** Editable imports and ordinary remote-library entries keep their existing workflows. */
internal fun podcastBookmarkOperation(existing: Playlist?): PodcastBookmarkOperation = when {
    existing == null -> PodcastBookmarkOperation.Create
    !existing.isEditable && (!existing.isYoutubePlaylist || isPodcastBrowseId(existing.browseId)) ->
        PodcastBookmarkOperation.Remove
    else -> PodcastBookmarkOperation.ExistingImport
}

internal val PodcastBookmarkOperation.actionLabel: Int
    get() = when (this) {
        PodcastBookmarkOperation.Create -> R.string.library_action_bookmark
        PodcastBookmarkOperation.Remove -> R.string.library_action_remove_bookmark
        PodcastBookmarkOperation.ExistingImport -> R.string.playlist_action_import
    }

/** Podcast browse IDs (including MPSP...) are not playlist IDs: keep them verbatim and local. */
internal fun podcastBookmarkPlaylist(browseId: String, title: String, owner: PlaylistOwner? = null): Playlist =
    Playlist(name = title, browseId = browseId, isEditable = false, isYoutubePlaylist = false)
        .withSourcePlaylistOwner(owner)

/** Both the podcast page and search menu update the same exact browse-ID snapshot. */
@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun togglePodcastBookmark(
    browseId: String,
    title: String,
    episodes: List<MediaItem>,
    owner: PlaylistOwner? = null,
): PodcastBookmarkOperation = withContext(NzikDispatchers.DATA) {
    var operation = PodcastBookmarkOperation.Create
    Database.transaction {
        val latest = playlistTable.findByBrowseId(browseId).first()
        operation = podcastBookmarkOperation(latest)
        when (operation) {
            PodcastBookmarkOperation.Create -> {
                val playlist = podcastBookmarkPlaylist(browseId, appContext().portablePlaylistName(title), owner)
                // mapIgnore intentionally skips an empty track list.
                if (episodes.isEmpty()) playlistTable.insert(playlist)
                else mapIgnore(playlist, *episodes.toTypedArray())
            }
            PodcastBookmarkOperation.Remove -> latest?.let { playlistTable.delete(it) }
            PodcastBookmarkOperation.ExistingImport -> Unit
        }
    }
    operation
}

@androidx.annotation.OptIn(UnstableApi::class)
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
