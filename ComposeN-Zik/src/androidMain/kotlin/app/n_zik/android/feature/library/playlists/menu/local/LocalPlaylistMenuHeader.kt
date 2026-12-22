package app.n_zik.android.feature.library.playlists.menu.local

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import app.n_zik.android.R
import app.n_zik.android.design.glass.material.indicators.GlassHorizontalSeparator
import app.n_zik.android.design.glass.material.surfaces.glassImageRim
import app.n_zik.android.design.menu.entries.MenuBookmarkBadge
import app.n_zik.android.design.menu.entries.MenuMetadataText
import app.n_zik.android.design.menu.entries.menuLikeActionDescription
import app.n_zik.android.feature.library.playlists.menu.picker.menuItemCount
import app.n_zik.android.design.menu.sheet.MenuMediaHeader
import app.n_zik.android.design.menu.sheet.MenuMediaHeaderDragHandle
import app.n_zik.android.design.menu.state.EntityMenuSnapshot
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.canBookmarkPlaylist
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.profiles.storage.findPlaylistThumbnail
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.playback.services.automotive.models.artwork.ArtworkRevisions
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.design.styling.secondary
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.feature.library.playlists.menu.actions.playlistMenuThumbnails
import app.n_zik.android.feature.library.playlists.menu.online.playlistMenuAuthorSubtitle

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LocalPlaylistMenuHeader(
    snapshot: EntityMenuSnapshot<Playlist, Long>,
    hasYouTubeLink: () -> Boolean,
    playlistPreview: PlaylistPreview,
    isBookmarked: Boolean,
    ownerName: String?,
    bookmarkEnabled: Boolean,
    onBookmarkToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Bookmarking saves to the YouTube Music library: meaningless for a local playlist
    val canBookmark = canBookmarkPlaylist(playlistPreview.playlist)
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
    val context = LocalContext.current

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
            // Playlist's thumbnail
            Box(
                Modifier.size(Dimensions.thumbnails.album / 2)
            ) {
                val thumbnails by remember(snapshot) {
                    playlistMenuThumbnails(
                        songs = Database.songPlaylistMapTable.sortSongsByPlayTime(snapshot.id),
                        revisions = ArtworkRevisions.changes,
                        ownsProfile = { getActiveProfile(context) == snapshot.profile },
                        customThumbnail = { findPlaylistThumbnail(context, snapshot.id, snapshot.profile)?.toURI()?.toString() }
                    )
                }.collectAsStateWithLifecycle(emptyList(), context = NzikDispatchers.DATA)

                // Clipped thumbnail content
                Box(
                    modifier = Modifier
                        .size(Dimensions.thumbnails.album / 2)
                        .clip(thumbnailShape())
                        .glassImageRim(thumbnailShape())
                ) {
                    if (thumbnails.isEmpty()) {
                        Image(
                            painter = painterResource(R.drawable.library),
                            contentDescription = null,
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(colorPalette().textSecondary),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(Dimensions.thumbnails.album / 4)
                        )
                    } else if (thumbnails.size == 1) {
                        ImageCacheFactory.Thumbnail(
                            shape = null,
                            thumbnailUrl = thumbnails[0],
                            modifier = Modifier.size(Dimensions.thumbnails.album / 2)
                        )
                    } else {
                        // 4 grid
                        Row(modifier = Modifier.size(Dimensions.thumbnails.album / 2)) {
                            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                ImageCacheFactory.Thumbnail(shape = null, thumbnailUrl = thumbnails[0], modifier = Modifier.weight(1f).fillMaxWidth())
                                if (thumbnails.size > 2) {
                                    ImageCacheFactory.Thumbnail(shape = null, thumbnailUrl = thumbnails[2], modifier = Modifier.weight(1f).fillMaxWidth())
                                }
                            }
                            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                if (thumbnails.size > 1) {
                                    ImageCacheFactory.Thumbnail(shape = null, thumbnailUrl = thumbnails[1], modifier = Modifier.weight(1f).fillMaxWidth())
                                }
                                if (thumbnails.size > 3) {
                                    ImageCacheFactory.Thumbnail(shape = null, thumbnailUrl = thumbnails[3], modifier = Modifier.weight(1f).fillMaxWidth())
                                }
                            }
                        }
                    }
                }

                if (canBookmark && isBookmarked) MenuBookmarkBadge(bookmarked = true)
            }

            // Playlist's information
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
                MenuMetadataText(
                    text = cleanPrefix(playlistPreview.playlist.name),
                    style = typography().xs.semiBold.copy(color = colorPalette().text),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.conditional(!disableScrollingText) { basicMarquee(iterations = Int.MAX_VALUE) }
                )
                playlistMenuAuthorSubtitle(
                    title = playlistPreview.playlist.name,
                    author = ownerName,
                    missingAuthor = if (hasYouTubeLink()) stringResource(R.string.metadata_unknown_author) else null,
                )?.let { name ->
                    MenuMetadataText(
                        text = name,
                        style = typography().xs.semiBold.secondary.copy(color = colorPalette().textSecondary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                MenuMetadataText(
                    text = playlistPreview.menuItemCount(),
                    style = typography().xs.semiBold.secondary.copy(color = colorPalette().textSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.conditional(!disableScrollingText) { basicMarquee(iterations = Int.MAX_VALUE) }
                )
            }

            // Trailing content (Bookmark & Open)
            Column(
                Modifier.width(48.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (canBookmark)
                    IconButton(
                        contentDescription = menuLikeActionDescription(
                            isBookmarked, false, R.string.library_action_bookmark, R.string.library_action_remove_bookmark,
                        ),
                        icon = if (isBookmarked) R.drawable.bookmark else R.drawable.bookmark_outline,
                        color = colorPalette().favoritesIcon,
                        enabled = bookmarkEnabled,
                        onClick = onBookmarkToggle,
                        modifier = Modifier
                            .padding(all = 4.dp)
                            .size(20.dp)
                    )
            }
        }

        GlassHorizontalSeparator(Modifier.height(1.dp))
    }
}
