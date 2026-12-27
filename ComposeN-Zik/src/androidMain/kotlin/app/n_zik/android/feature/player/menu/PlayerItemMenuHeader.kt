package app.n_zik.android.feature.player.menu

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import app.n_zik.android.data.settings.playerMenuQualityKey
import app.n_zik.android.feature.player.screen.stats.PlaybackQualitySlot
import app.n_zik.android.feature.player.screen.stats.playbackQualityText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.distinctUntilChanged
import app.n_zik.android.R
import app.n_zik.android.design.glass.material.indicators.GlassHorizontalSeparator
import app.n_zik.android.design.menu.actions.openExternalMenuLink
import app.n_zik.android.design.menu.entries.menuLikeActionDescription
import app.n_zik.android.design.menu.sheet.MenuMediaHeader
import app.n_zik.android.design.menu.sheet.MenuMediaHeaderDragHandle
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.resolveTrackArtistName
import app.n_zik.android.core.media.isExplicit

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
internal fun PlayerItemMenuHeader(
    context: Context,
    song: Song,
    mediaItem: MediaItem,
    menuArtists: List<Info>,
    isDislikeEnabled: () -> Boolean,
    onFavoriteClick: () -> Unit,
) {
    MenuMediaHeader {
        MenuMediaHeaderDragHandle()

        SongItem(
            song = song,
            observeStoredMetadata = false,
            playbackExplicit = mediaItem.isExplicit,
            fallbackIfAbsent = true,
            belowArtist = {
                val quality = playbackQualityText(mediaItem.mediaId, playerMenuQualityKey)
                PlaybackQualitySlot(quality)
            },
            animateMetadataChanges = true,
            artistTextOverride = resolveTrackArtistName(
                mediaItem.mediaMetadata.artist?.toString(),
                song.artistsText,
                menuArtists,
                stringResource(R.string.metadata_unknown_artist),
                isLocal = song.isLocal,
            ),
            backgroundColor = Color.Transparent,
            modifier = Modifier.padding(
                top = 5.dp,
                bottom = 10.dp
            ),
            trailingContent = {
                TrackMenuHeaderActions(
                    context = context,
                    song = song,
                    isDislikeEnabled = isDislikeEnabled,
                    onFavoriteClick = onFavoriteClick,
                    canShare = !song.isLocal,
                )
            }
        )

        GlassHorizontalSeparator(Modifier.height(1.dp))
    }
}

@UnstableApi
@Composable
internal fun TrackMenuHeaderActions(
    context: Context,
    song: Song,
    isDislikeEnabled: () -> Boolean,
    onFavoriteClick: () -> Unit,
    canShare: Boolean,
    modifier: Modifier = Modifier,
) {
    val likeState by remember(song.id) {
        Database.songTable
            .likeState(song.id)
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)

    Column(modifier) {
        IconButton(
            contentDescription = menuLikeActionDescription(
                likeState, isDislikeEnabled(),
                R.string.library_favorites_action_add, R.string.library_favorites_action_remove,
            ),
            icon = when (likeState) {
                false -> R.drawable.heart_dislike
                null -> R.drawable.heart_outline
                else -> R.drawable.heart
            },
            color = when (likeState) {
                false -> colorPalette().red
                null -> colorPalette().text
                else -> colorPalette().favoritesIcon
            },
            onClick = onFavoriteClick,
            modifier = Modifier.padding(all = 4.dp).size(20.dp)
        )

        if (canShare) {
            IconButton(
                icon = R.drawable.share_social,
                contentDescription = stringResource(R.string.player_mini_button_share),
                color = colorPalette().text,
                onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=${song.id}")
                    }

                    openExternalMenuLink { context.startActivity(Intent.createChooser(intent, null)) }
                },
                modifier = Modifier.padding(all = 4.dp).size(20.dp)
            )
        }
    }
}
