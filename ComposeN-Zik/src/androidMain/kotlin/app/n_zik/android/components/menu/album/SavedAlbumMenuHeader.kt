package app.n_zik.android.components.menu.album

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import app.n_zik.android.R
import app.n_zik.android.components.glass.material.GlassHorizontalSeparator
import app.n_zik.android.components.menu.actions.openExternalMenuLink
import app.n_zik.android.components.menu.entries.MenuBookmarkBadge
import app.n_zik.android.components.menu.entries.menuLikeActionDescription
import app.n_zik.android.components.menu.sheet.MenuMediaHeader
import app.n_zik.android.components.menu.sheet.MenuMediaHeaderDragHandle
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.metadata.MODIFIED_PREFIX
import app.n_zik.android.enums.preferences.DislikeMode
import app.n_zik.android.models.Album
import app.n_zik.android.components.ui.buttons.IconButton
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.favoritesIcon
import app.n_zik.android.ui.styling.thumbnailShape
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.core.settings.excludeDislikedAlbumsKey
import app.n_zik.android.core.settings.rememberPreference

@Composable
internal fun SavedAlbumMenuHeader(
    album: Album,
    ownerProfile: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val showDisliked by rememberPreference(excludeDislikedAlbumsKey, DislikeMode.Enabled)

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
            // Album's thumbnail
            Box(
                Modifier.size(Dimensions.thumbnails.album / 2) // Reduced size for the menu
            ) {
                Box(
                    modifier = Modifier
                        .size(Dimensions.thumbnails.album / 2)
                        .clip(thumbnailShape())
                ) {
                    ImageCacheFactory.Thumbnail(
                        thumbnailUrl = album.thumbnailUrl,
                        modifier = Modifier.size(Dimensions.thumbnails.album / 2)
                    )
                }

                val likeState by remember(album.id) {
                    Database.albumTable
                        .likeState(album.id)
                        .distinctUntilChanged()
                }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)

                likeState?.let { MenuBookmarkBadge(bookmarked = it) }
            }

            // Album's information
            AlbumMenuMetadata(
                title = album.title,
                authors = album.authorsText,
                year = album.year,
                modifier = Modifier.weight(1f),
            )

            // Trailing content (Bookmark & Share)
            val likeState by remember(album.id) {
                Database.albumTable
                    .likeState(album.id)
                    .distinctUntilChanged()
            }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)

            Column(
                Modifier.width(48.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                IconButton(
                    contentDescription = menuLikeActionDescription(
                        likeState, showDisliked.isEnabled, R.string.album_action_bookmark, R.string.library_action_remove_bookmark,
                    ),
                    icon = when(likeState) {
                        true -> R.drawable.bookmark
                        false -> R.drawable.bookmark_slash
                        null -> R.drawable.bookmark_outline
                    },
                    color = when(likeState) {
                        true -> colorPalette().favoritesIcon
                        false -> colorPalette().red
                        null -> colorPalette().text
                    },
                    onClick = {
                        toggleAlbumMenuFavorite(context, ownerProfile, album, showDisliked.isEnabled)
                    },
                    modifier = Modifier
                        .padding(all = 4.dp)
                        .size(20.dp)
                )

                val sourceId = album.id.removePrefix(MODIFIED_PREFIX)
                if (sourceId.isNotBlank() && !sourceId.startsWith("LOCAL_")) {
                    IconButton(
                        icon = R.drawable.share_social,
                        contentDescription = stringResource(R.string.player_mini_button_share),
                        color = colorPalette().text,
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, currentAlbumShareUrl(album))
                            }
                            openExternalMenuLink { context.startActivity(Intent.createChooser(intent, null)) }
                        },
                        modifier = Modifier
                            .padding(all = 4.dp)
                            .size(20.dp)
                    )
                }
            }
        }

        GlassHorizontalSeparator(Modifier.height(1.dp))
    }
}
