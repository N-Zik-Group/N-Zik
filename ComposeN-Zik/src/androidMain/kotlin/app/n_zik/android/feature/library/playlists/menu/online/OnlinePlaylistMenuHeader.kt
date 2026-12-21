package app.n_zik.android.feature.library.playlists.menu.online

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.glass.material.indicators.GlassHorizontalSeparator
import app.n_zik.android.design.menu.actions.openExternalMenuLink
import app.n_zik.android.design.menu.entries.MenuBookmarkBadge
import app.n_zik.android.design.menu.entries.MenuMetadataText
import app.n_zik.android.design.menu.entries.menuLikeActionDescription
import app.n_zik.android.design.menu.sheet.MenuMediaHeader
import app.n_zik.android.design.menu.sheet.MenuMediaHeaderDragHandle
import app.n_zik.android.feature.library.playlists.components.PlaylistBookmarkRequest
import app.n_zik.android.feature.library.playlists.components.rememberOnlinePlaylistBookmark
import app.n_zik.android.feature.library.playlists.components.toggleOnlinePlaylistBookmark
import app.n_zik.android.feature.podcast.components.PodcastBookmarkOperation
import app.n_zik.android.feature.podcast.components.podcastBookmarkOperation
import app.n_zik.android.feature.podcast.components.togglePodcastBookmark
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.database.mappings.canBookmarkPlaylist
import app.n_zik.android.data.database.mappings.isPlaylistBookmarked
import app.n_zik.android.data.database.mappings.isPodcastBrowseId
import app.n_zik.android.feature.rewind.data.RewindPlaylists.portablePlaylistName
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.helpers.toast.ToastRelay
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.design.helpers.ui.conditional
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.helpers.ui.secondary
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.innertube.Innertube
import app.n_zik.android.feature.library.playlists.menu.actions.PlaylistOwner
import app.n_zik.android.feature.library.playlists.menu.actions.withSourcePlaylistOwner

@Composable
internal fun RowScope.OnlinePlaylistMenuArtworkAndMetadata(
    thumbnailUrl: String?,
    isBookmarked: Boolean,
    title: String,
    authorText: String?,
    metadataLoading: Boolean,
    disableScrollingText: () -> Boolean,
) {
    // Playlist's thumbnail
    Box(
        Modifier.size(Dimensions.thumbnails.album / 2)
    ) {
        // Clipped thumbnail content
        Box(
            modifier = Modifier
                .size(Dimensions.thumbnails.album / 2)
                .clip(thumbnailShape())
        ) {
            ImageCacheFactory.Thumbnail(
                thumbnailUrl = thumbnailUrl,
                modifier = Modifier.size(Dimensions.thumbnails.album / 2)
            )
        }

        if (isBookmarked) MenuBookmarkBadge(bookmarked = true)
    }

    // Playlist's information
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.weight(1f)
    ) {
        MenuMetadataText(
            text = title,
            style = typography().xs.semiBold.copy(
                color = colorPalette().text,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .conditional(!disableScrollingText()) { basicMarquee(iterations = Int.MAX_VALUE) }
        )

        playlistMenuAuthorSubtitle(
            title = title,
            author = authorText,
            missingAuthor = if (metadataLoading) null else stringResource(R.string.metadata_unknown_author),
        )?.let { author ->
            MenuMetadataText(
                text = author,
                style = typography().xs.semiBold.secondary.copy(
                    color = colorPalette().textSecondary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .conditional(!disableScrollingText()) { basicMarquee(iterations = Int.MAX_VALUE) }
            )
        }
    }
}

@Composable
internal fun OnlinePlaylistMenuShare(context: Context, shareUrl: String?) {
    if (shareUrl != null) IconButton(
        icon = R.drawable.share_social,
        contentDescription = stringResource(R.string.player_mini_button_share),
        color = colorPalette().text,
        onClick = {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareUrl)
            }
            openExternalMenuLink { context.startActivity(Intent.createChooser(intent, null)) }
        },
        modifier = Modifier
            .padding(all = 4.dp)
            .size(20.dp)
    )
}

@UnstableApi
@Composable
internal fun OnlinePlaylistMenuHeader(
    ownerProfile: String,
    browseGeneration: Long,
    sourceId: String,
    shareUrl: String?,
    title: String,
    authorText: String?,
    metadataLoading: Boolean,
    thumbnailUrl: String?,
    songs: List<Song>?,
    completeSourceTracks: List<Song>?,
    contentLoadFailed: Boolean,
    owner: PlaylistOwner?,
    onExistingPodcastImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    val localPlaylist by rememberOnlinePlaylistBookmark(context, sourceId)
    val isBookmarked = isPlaylistBookmarked(localPlaylist)

    MenuMediaHeader(modifier.fillMaxWidth()) {
        MenuMediaHeaderDragHandle()

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    vertical = Dimensions.itemsVerticalPadding,
                    horizontal = 16.dp
                )
        ) {
            OnlinePlaylistMenuArtworkAndMetadata(
                thumbnailUrl = thumbnailUrl,
                isBookmarked = isBookmarked,
                title = title,
                authorText = authorText,
                metadataLoading = metadataLoading,
                disableScrollingText = { disableScrollingText },
            )

            // Trailing content (Bookmark & Share)
            val bookmarkSource = Playlist(name = "", browseId = sourceId)
            val canBookmark = canBookmarkPlaylist(bookmarkSource)
            val coroutineScope = rememberCoroutineScope()
            var bookmarkBusy by remember(sourceId) { mutableStateOf(false) }
            val bookmarkContent by rememberUpdatedState(Triple(completeSourceTracks, contentLoadFailed, owner))
            val openExistingPodcastImport by rememberUpdatedState(onExistingPodcastImport)
            val isPodcast = isPodcastBrowseId(sourceId)

            Column(
                Modifier.width(48.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (canBookmark) IconButton(
                    contentDescription = menuLikeActionDescription(
                        isBookmarked, false, R.string.library_action_bookmark, R.string.library_action_remove_bookmark,
                    ),
                    icon = if (isBookmarked) R.drawable.bookmark else R.drawable.bookmark_outline,
                    color = colorPalette().favoritesIcon,
                    enabled = !bookmarkBusy,
                    onClick = {
                        if (bookmarkBusy || !canBookmark || Innertube.browseSessionGeneration.value != browseGeneration) {
                            return@IconButton
                        }
                        if (isPodcast) {
                            bookmarkBusy = true
                            coroutineScope.launch {
                                try {
                                    val pendingOperation = podcastBookmarkOperation(localPlaylist)
                                    val ready = if (pendingOperation == PodcastBookmarkOperation.Remove) bookmarkContent
                                        else snapshotFlow { bookmarkContent }.first { it.first != null || it.second }
                                    if (pendingOperation != PodcastBookmarkOperation.Remove && ready.first == null) {
                                        warnPlaylistSongsUnavailable(true)
                                        return@launch
                                    }
                                    val operation = togglePodcastBookmark(
                                        sourceId,
                                        title.orEmpty(),
                                        ready.first.orEmpty().map { it.asMediaItem },
                                        owner = ready.third ?: authorText?.let { Innertube.Info(it, null) },
                                    )
                                    if (operation == PodcastBookmarkOperation.ExistingImport) openExistingPodcastImport()
                                    else Toaster.done()
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    Timber.tag("PodcastBookmark").e(error, "Unable to update podcast bookmark from search")
                                    Toaster.e(R.string.playlist_import_failed)
                                } finally {
                                    bookmarkBusy = false
                                }
                            }
                            return@IconButton
                        }
                        if (!isBookmarked && owner == null && songs == null) {
                            warnPlaylistSongsUnavailable(contentLoadFailed)
                            return@IconButton
                        }
                        val request = PlaylistBookmarkRequest.capture(context)
                            ?: return@IconButton Toaster.e(R.string.library_collection_favorites_update_failed)
                        if (request.owner.id != ownerProfile || !request.isCurrent()) return@IconButton
                        val draft = Playlist(
                            name = request.app.portablePlaylistName(title.orEmpty()),
                            browseId = sourceId,
                        ).withSourcePlaylistOwner(owner)
                        bookmarkBusy = true
                        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                            try {
                                val tracks = completeSourceTracks?.map { it.asMediaItem }
                                val result = toggleOnlinePlaylistBookmark(request, draft, isBookmarked, tracks)
                                if (result == null) {
                                    if (request.isCurrent()) Toaster.e(R.string.library_collection_favorites_update_failed)
                                    return@launch
                                }
                                val updated = result.playlist
                                if (!request.isCurrent()) return@launch
                                if (updated.isYoutubePlaylist) {
                                    MyDownloadHelper.downloadBookmarkedPlaylist(request.app, sourceId, updated)
                                }
                                if (!request.isCurrent()) return@launch
                                if (result.remoteSyncFailed) {
                                    Toaster.w(R.string.library_collection_favorites_sync_failed)
                                } else {
                                    Toaster.s(if (updated.isYoutubePlaylist) R.string.library_favorites_added
                                        else R.string.library_favorites_removed)
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                Timber.tag("PlaylistBookmark").e(error, "Unable to update the online playlist bookmark")
                                if (request.isCurrent()) Toaster.e(R.string.common_error_title)
                            } finally {
                                withContext(NzikDispatchers.UI) { bookmarkBusy = false }
                            }
                        }
                    },
                    modifier = Modifier
                        .padding(all = 4.dp)
                        .size(20.dp)
                )

                OnlinePlaylistMenuShare(context, shareUrl)
            }
        }

        GlassHorizontalSeparator(Modifier.height(1.dp))
    }
}

internal fun warnPlaylistSongsUnavailable(loadFailed: Boolean) {
    if (loadFailed) Toaster.e(R.string.common_load_failed)
    else ToastRelay.loadingWarning()
}
