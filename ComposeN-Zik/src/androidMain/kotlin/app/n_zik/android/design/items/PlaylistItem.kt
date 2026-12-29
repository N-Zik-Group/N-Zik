package app.n_zik.android.design.items

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Row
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
import app.n_zik.android.data.database.mappings.canEditPlaylistMembership
import app.n_zik.android.data.database.mappings.isPlaylistBookmarked
import app.n_zik.android.data.database.mappings.isYouTubePlaylistSource
import app.n_zik.android.data.metadata.MONTHLY_PREFIX
import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.design.glass.material.surfaces.glassImageRim
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.loading.ShimmerFade
import app.n_zik.android.design.styling.color
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.medium
import app.n_zik.android.design.styling.onOverlay
import app.n_zik.android.design.styling.overlay
import app.n_zik.android.design.styling.secondary
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.library.playlists.components.rememberOnlinePlaylistBookmark
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.rewind.data.RewindPlaylists.rewindDisplayName
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.models.Playlist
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
    isYoutubePlaylist : Boolean = false) {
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
        isYoutubePlaylist = isYoutubePlaylist)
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
    thumbnailSizeDp: Dp,
    modifier: Modifier = Modifier,
    alternative: Boolean = false,
    showName: Boolean = true,
    disableScrollingText: Boolean,
    isYoutubePlaylist: Boolean,
    showInfo: Boolean = true,
    listDetails: (@Composable () -> Unit)? = null,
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
        listDetails = if (listDetails == null) null else {
            {
                if (!canEditPlaylistMembership(playlist.playlist)) {
                    Icon(
                        painterResource(R.drawable.locked),
                        stringResource(R.string.playlist_add_destination_locked),
                        Modifier.size(16.dp),
                        tint = Color.Red,
                    )
                }
                listDetails()
            }
        },
        thumbnailOverlay = {
            thumbnailOverlay()
            if (listDetails == null) PlaylistReadOnlyBadge(playlist.playlist)
        },
    )
}

@Composable
fun PlaylistItem(
    playlist: Innertube.PlaylistItem,
    thumbnailSizeDp: Dp,
    modifier: Modifier = Modifier,
    alternative: Boolean = false,
    // Remote YT cards: no song-count badge and no dark scrim.
    showSongsCount: Boolean = false,
    showName: Boolean = true,
    disableScrollingText: Boolean,
    showInfo: Boolean = true,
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
        showInfo = showInfo)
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
    remoteSource: Boolean = false,
    listDetails: (@Composable () -> Unit)? = null,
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
        PlaylistArtwork(
            thumbnailContent, thumbnailOverlay, thumbnailSizeDp, alternative, name, browseId,
            songCount, showSongsCount, isYoutubePlaylist, remoteSource, showBadges = listDetails == null,
        )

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

                if (listDetails != null && name != null) {
                    PlaylistDetailsRow(name, browseId, remoteSource, isYoutubePlaylist, showSongsCount, songCount, listDetails)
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
private fun PlaylistArtwork(
    thumbnailContent: @Composable BoxWithConstraintsScope.() -> Unit,
    thumbnailOverlay: @Composable () -> Unit,
    thumbnailSizeDp: Dp,
    alternative: Boolean,
    name: String?,
    browseId: String?,
    songCount: Int?,
    showSongsCount: Boolean,
    isYoutubePlaylist: Boolean,
    remoteSource: Boolean,
    showBadges: Boolean,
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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(thumbnailShape())
            ) {
                this@BoxWithConstraints.run {
                    thumbnailContent()
                    // Pair the scrim with the song count to keep the badge legible over artwork.
                    if (showBadges && name != null && songCount != null && showSongsCount) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(colorPalette().overlay)
                        )
                    }
                    thumbnailOverlay()
                }

                if (showBadges && name != null) {
                    PlaylistOrigin(name, browseId, remoteSource || isYoutubePlaylist,
                        Modifier.size(40.dp).padding(5.dp).background(colorPalette().overlay, CircleShape))
                    songCount?.let {
                        if (showSongsCount)
                            BasicText(
                                text = songCount.toString(),
                                style = typography().xxs.medium.color(colorPalette().onOverlay),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(4.dp)
                                                   .background(
                                                       color = colorPalette().overlay,
                                                       shape = uiRoundnessShape()
                                                   )
                                                   .padding(6.dp)
                                                   .align(Alignment.BottomEnd)
                            )
                    }
                }
            }
        }

        // The bookmark extends beyond the artwork clip.
        if (showBadges && isYoutubePlaylist)
            HeaderIconButton(
                onClick = {},
                icon = R.drawable.bookmark,
                color = colorPalette().favoritesIcon,
                iconSize = 12.dp,
                placementModifier = Modifier.align(Alignment.BottomStart)
                                   .absoluteOffset(x = (-8).dp)
            )
    }
}

@Composable
private fun PlaylistDetailsRow(
    name: String,
    browseId: String?,
    remoteSource: Boolean,
    isYoutubePlaylist: Boolean,
    showSongsCount: Boolean,
    songCount: Int?,
    listDetails: @Composable () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        PlaylistOrigin(name, browseId, remoteSource || isYoutubePlaylist, Modifier.size(16.dp))
        if (isYoutubePlaylist) {
            Icon(painterResource(R.drawable.bookmark), null, Modifier.size(16.dp), colorPalette().favoritesIcon)
        }
        if (showSongsCount && songCount != null) {
            BasicText(songCount.toString(), style = typography().xxs.medium.secondary, maxLines = 1)
        }
        listDetails()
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

@Composable
private fun PlaylistOrigin(name: String, browseId: String?, youtube: Boolean, modifier: Modifier) {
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

        isYouTubePlaylistSource(browseId, youtube) ->
            painterResource( R.drawable.ytmusic ) to Color.Red

        browseId.isNullOrEmpty() ->
            painterResource( R.drawable.ic_launcher ) to Color.Unspecified

        else ->
            painterResource( R.drawable.ic_launcher ) to Color.Unspecified
    }
    Icon(icon, stringResource(R.string.accessibility_origin_indicator), modifier, tint = color)
}
