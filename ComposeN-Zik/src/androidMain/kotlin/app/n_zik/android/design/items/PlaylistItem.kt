package app.n_zik.android.design.items

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.glass.material.surfaces.glassImageRim
import app.n_zik.android.feature.library.playlists.components.rememberOnlinePlaylistBookmark
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.design.loading.ShimmerFade
import app.n_zik.android.data.database.mappings.canEditPlaylistMembership
import app.n_zik.android.data.database.mappings.isPlaylistBookmarked
import app.n_zik.android.data.database.mappings.isYouTubePlaylistSource
import app.n_zik.android.data.metadata.MONTHLY_PREFIX
import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.rewind.data.RewindPlaylists.rewindDisplayName
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.onOverlay
import app.n_zik.android.design.styling.overlay
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.helpers.ui.color
import app.n_zik.android.design.helpers.ui.conditional
import app.n_zik.android.design.helpers.ui.medium
import app.n_zik.android.design.helpers.ui.secondary
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.innertube.Innertube

@Composable
fun PlaylistItem(
    @DrawableRes icon: Int,
    colorTint: Color,
    name: String?,
    songCount: Int?,
    thumbnailSizeDp: Dp,
    modifier: Modifier = Modifier,
    alternative: Boolean = false,
    showName: Boolean = true,
    iconSize: Dp = 34.dp,
    disableScrollingText: Boolean,
    isYoutubePlaylist : Boolean = false,
    isEditable : Boolean = false
) {
    PlaylistItem(
        thumbnailContent = {
            Image(
                painter = painterResource(icon),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colorTint),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(iconSize)
            )
        },
        songCount = songCount,
        name = name,
        channelName = null,
        thumbnailSizeDp = thumbnailSizeDp,
        modifier = modifier,
        alternative = alternative,
        showName = showName,
        disableScrollingText = disableScrollingText,
        isYoutubePlaylist = isYoutubePlaylist,
        isEditable = isEditable
    )
}

@Composable
internal fun PlaylistReadOnlyBadge(playlist: Playlist) {
    if (canEditPlaylistMembership(playlist)) return

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
        Image(
            painter = painterResource(R.drawable.locked),
            contentDescription = stringResource(R.string.playlist_add_destination_locked),
            colorFilter = ColorFilter.tint(Color.Red),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .padding(5.dp)
                .background(colorPalette().text, CircleShape)
                .padding(5.dp)
                .size(18.dp),
        )
    }
}

@Composable
fun PlaylistItem(
    playlist: PlaylistPreview,
    thumbnailSizePx: Int,
    thumbnailSizeDp: Dp,
    modifier: Modifier = Modifier,
    alternative: Boolean = false,
    showName: Boolean = true,
    disableScrollingText: Boolean,
    isYoutubePlaylist: Boolean,
    showInfo: Boolean = true,
    isEditable: Boolean,
    thumbnailOverlay: @Composable () -> Unit = {}
) {
    val preview = LocalThemePreview.current
    val playlistId = playlist.playlist.id
    val knownCovers = if (preview != null) listOfNotNull(ThemePreviewDemo.playlistCover(playlistId))
        else rememberPlaylistThumbnail(playlistId)?.let(::listOf)
    val thumbnails = knownCovers ?: rememberPlaylistSongThumbnails(playlistId)

    PlaylistItem(
        browseId = playlist.playlist.browseId,
        thumbnailContent = {
            if (thumbnails != null) ThumbnailRenderer(thumbnails)
            ShimmerFade(thumbnails == null) {
                ItemArtworkPlaceholder(thumbnailSizeDp, alternative, thumbnailShape())
            }
        },
        songCount = playlist.songCount,
        name = playlist.playlist.name,
        channelName = null,
        thumbnailSizeDp = thumbnailSizeDp,
        modifier = modifier,
        alternative = alternative,
        showName = showName,
        disableScrollingText = disableScrollingText,
        isYoutubePlaylist = isPlaylistBookmarked(playlist.playlist, isYoutubePlaylist),
        showInfo = showInfo,
        isEditable = isEditable,
        thumbnailOverlay = {
            thumbnailOverlay()
            PlaylistReadOnlyBadge(playlist.playlist)
        },
    )
}

@Composable
fun PlaylistItem(
    playlist: Innertube.PlaylistItem,
    thumbnailSizePx: Int,
    thumbnailSizeDp: Dp,
    modifier: Modifier = Modifier,
    alternative: Boolean = false,
    // Remote YT cards: no song-count badge and no dark scrim.
    showSongsCount: Boolean = false,
    showName: Boolean = true,
    disableScrollingText: Boolean,
    isYoutubePlaylist : Boolean = false,
    showInfo: Boolean = true,
    isEditable : Boolean = false,
    isBookmarked: Boolean? = null
) {
    val isBookmarkedResolved = isBookmarked ?: isPlaylistBookmarked(
        rememberOnlinePlaylistBookmark(LocalContext.current, playlist.key).value,
    )

    PlaylistItem(
        thumbnailContent = thumb@ {
            val thumbnailUrl = playlist.thumbnail?.url ?: return@thumb

            RenderThumbnail(
                thumbnailUrl,
                null,
                ContentScale.FillHeight,
                Modifier.fillMaxSize()
            )
        },
        songCount = playlist.songCount,
        showSongsCount = showSongsCount,
        name = playlist.info?.name,
        channelName = playlist.channel?.name,
        thumbnailSizeDp = thumbnailSizeDp,
        modifier = modifier,
        alternative = alternative,
        showName = showName,
        disableScrollingText = disableScrollingText,
        browseId = playlist.key,
        remoteSource = true,
        isYoutubePlaylist = isBookmarkedResolved,
        showInfo = showInfo,
        isEditable = isEditable
    )
}

@Composable
fun PlaylistItem(
    browseId: String? = null,
    thumbnailContent: @Composable BoxWithConstraintsScope.() -> Unit,
    songCount: Int?,
    name: String?,
    channelName: String?,
    thumbnailSizeDp: Dp,
    modifier: Modifier = Modifier,
    alternative: Boolean = false,
    showName: Boolean = true,
    showSongsCount: Boolean = true,
    disableScrollingText: Boolean,
    isYoutubePlaylist : Boolean = false,
    showInfo: Boolean = true,
    isEditable : Boolean = false,
    remoteSource: Boolean = false,
    thumbnailOverlay: @Composable () -> Unit = {}
) {
    val context = LocalContext.current
    ItemContainer(
        alternative = alternative,
        thumbnailSizeDp = thumbnailSizeDp,
        modifier = modifier.conditional((!showInfo || !showName) && name != null) {
            semantics { contentDescription = context.rewindDisplayName(cleanPrefix(name.orEmpty())) }
        }
    ) {
        Box {
            BoxWithConstraints(
                modifier = Modifier
                    .conditional(alternative) { fillMaxWidth().aspectRatio(1f) }
                    .conditional(!alternative) { size(thumbnailSizeDp) }
                    .clip(thumbnailShape())
                    .glassImageRim(thumbnailShape())
                    .background(colorPalette().background4)
            ) {
                // Clipped thumbnail area with overlay, icon and song count
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(thumbnailShape())
                ) {
                    this@BoxWithConstraints.run {
                        thumbnailContent()
                        // Pair the scrim with the song count to keep the badge legible over artwork.
                        if( name != null && songCount != null && showSongsCount ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(colorPalette().overlay)
                            )
                        }
                        thumbnailOverlay()
                    }

                    if (name != null) {
                        val rewindIcon = RewindPlaylists.iconForPlaylist(name)
                        val (icon, color) = when {
                            name.startsWith( PINNED_PREFIX, true ) ->
                                painterResource( R.drawable.pin_filled ) to colorPalette().accent

                            name.startsWith( MONTHLY_PREFIX, true ) ->
                                painterResource( R.drawable.stat_month ) to colorPalette().accent

                            rewindIcon != null ->
                                painterResource(rewindIcon) to colorPalette().accent

                            browseId == "SPOTIFY_IMPORT" || browseId?.startsWith("SPOTIFY_IMPORT") == true ->
                                painterResource( R.drawable.spotify ) to Color.Unspecified

                            browseId == "RIPLAY_IMPORT" || browseId?.startsWith("RIPLAY_IMPORT") == true ->
                                painterResource( R.drawable.riplay ) to Color.Unspecified

                            isYouTubePlaylistSource(browseId, remoteSource || isYoutubePlaylist) ->
                                painterResource( R.drawable.ytmusic ) to Color.Red

                            browseId.isNullOrEmpty() ->
                                painterResource( R.drawable.ic_launcher ) to Color.Unspecified

                            else ->
                                painterResource( R.drawable.ic_launcher ) to Color.Unspecified
                        }

                        Icon(
                            painter = icon,
                            contentDescription = stringResource(R.string.accessibility_origin_indicator),
                            tint = color,
                            // Dark badge background: the origin icon stays legible over
                            // any cover (same overlay color as the song-count badge).
                            modifier = Modifier.size( 40.dp ).padding( all = 5.dp )
                                                   .background( colorPalette().overlay, CircleShape )
                        )

                        songCount?.let {
                            if( showSongsCount )
                                BasicText(
                                    text = songCount.toString(),
                                    style = typography().xxs.medium.color( colorPalette().onOverlay ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding( all = 4.dp )
                                                       .background(
                                                           color = colorPalette().overlay,
                                                           shape = uiRoundnessShape()
                                                       )
                                                       .padding( all = 6.dp)
                                                       .align(Alignment.BottomEnd)
                                )
                        }
                    }
                }
            }

            // Bookmark icon outside clip so it's not clipped
            if (isYoutubePlaylist)
                HeaderIconButton(
                    onClick = {},
                    icon = R.drawable.bookmark,
                    color = colorPalette().favoritesIcon,
                    iconSize = 12.dp,
                    placementModifier = Modifier.align( Alignment.BottomStart )
                                       .absoluteOffset( x = (-8).dp )
                )
        }

        if (showInfo) {
            ItemInfoContainer(
                horizontalAlignment = if (alternative && channelName == null) Alignment.CenterHorizontally else Alignment.Start,
                modifier = Modifier
                    .fillMaxSize()
            ) {
                if (showName)
                    if (name != null) {
                        BasicText(
                            text = context.rewindDisplayName(cleanPrefix(name)),
                            style = typography().xs.semiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .conditional(!disableScrollingText) { basicMarquee(iterations = Int.MAX_VALUE) }
                        )
                    }

                channelName?.let {
                    BasicText(
                        text = channelName,
                        style = typography().xs.semiBold.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .conditional(!disableScrollingText) { basicMarquee(iterations = Int.MAX_VALUE) }
                    )
                }
            }
        }
    }
}

@Composable
fun PlaylistItemPlaceholder(
    thumbnailSizeDp: Dp,
    modifier: Modifier = Modifier,
    alternative: Boolean = false,
    showChannel: Boolean = true,
    showTitle: Boolean = true,
    title: String? = null,
    channel: String? = null,
) {
    ItemContainer(
        alternative = alternative,
        thumbnailSizeDp = thumbnailSizeDp,
        modifier = modifier
    ) {
        ItemArtworkPlaceholder(thumbnailSizeDp, alternative, thumbnailShape())

        ItemInfoContainer(
            modifier = if (alternative) Modifier.fillMaxWidth() else Modifier,
            horizontalAlignment = if (alternative && !showChannel) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            if (showTitle) ItemTextPlaceholder(title, typography().xs.semiBold)
            if (showChannel) ItemTextPlaceholder(channel, typography().xs.semiBold.secondary, width = 0.45f)
        }
    }
}
