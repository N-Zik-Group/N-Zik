package app.n_zik.android.feature.library.albums.menu

import android.content.Intent
import android.net.Uri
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
import app.n_zik.android.design.glass.material.indicators.GlassHorizontalSeparator
import app.n_zik.android.design.menu.actions.openExternalMenuLink
import app.n_zik.android.design.menu.entries.MenuBookmarkBadge
import app.n_zik.android.design.menu.entries.menuLikeActionDescription
import app.n_zik.android.design.menu.sheet.MenuMediaHeader
import app.n_zik.android.design.menu.sheet.MenuMediaHeaderDragHandle
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.models.Album
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.rememberPreference

@Composable
internal fun OnlineAlbumMenuHeader(
    ownerProfile: String,
    browseId: String,
    sourcePlaylistId: String?,
    title: String?,
    authorsText: String?,
    year: String?,
    thumbnailUrl: String?,
    loading: Boolean,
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
                Modifier.size(Dimensions.thumbnails.album / 2)
            ) {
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

                val likeState by remember(browseId) {
                    Database.albumTable
                        .likeState(browseId)
                        .distinctUntilChanged()
                }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)

                likeState?.let { MenuBookmarkBadge(bookmarked = it) }
            }

            // Album's information
            AlbumMenuMetadata(
                title = title,
                authors = authorsText,
                year = year,
                modifier = Modifier.weight(1f),
                loading = loading,
            )

            // Trailing content (Bookmark & Share)
            val likeState by remember(browseId) {
                Database.albumTable
                    .likeState(browseId)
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
                        toggleAlbumMenuFavorite(
                            context, ownerProfile,
                            Album(id = browseId, title = title, thumbnailUrl = thumbnailUrl, year = year, authorsText = authorsText),
                            showDisliked.isEnabled, onlineEntry = true, sourcePlaylistId = sourcePlaylistId,
                        )
                    },
                    modifier = Modifier
                        .padding(all = 4.dp)
                        .size(20.dp)
                )

                if (!browseId.startsWith("LOCAL_ALBUM_")) IconButton(
                    icon = R.drawable.share_social,
                    contentDescription = stringResource(R.string.player_mini_button_share),
                    color = colorPalette().text,
                    onClick = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/browse/${Uri.encode(browseId.removePrefix(MODIFIED_PREFIX))}")
                        }
                        openExternalMenuLink { context.startActivity(Intent.createChooser(intent, null)) }
                    },
                    modifier = Modifier
                        .padding(all = 4.dp)
                        .size(20.dp)
                )
            }
        }

        GlassHorizontalSeparator(Modifier.height(1.dp))
    }
}
