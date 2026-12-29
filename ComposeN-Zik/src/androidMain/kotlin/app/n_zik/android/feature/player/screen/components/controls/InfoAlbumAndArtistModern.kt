package app.n_zik.android.feature.player.screen.components.controls

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController

import app.n_zik.android.R
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.clipboard.textCopyToClipboard
import app.n_zik.android.core.media.localTrackTag
import app.n_zik.android.core.media.playerTrackName
import app.n_zik.android.core.media.splitArtistNames
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.data.models.ui.UiMedia
import app.n_zik.android.data.settings.playerControlsTypeKey
import app.n_zik.android.data.settings.playerInfoShowIconsKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.textoutlineKey
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.glass.feedback.glassControlIndication
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.styling.bold
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.library.songs.components.TrackMetadataSearch
import app.n_zik.android.feature.library.songs.components.isArtistIdForSong
import app.n_zik.android.feature.library.songs.components.openTrackMetadataSearch
import app.n_zik.android.feature.library.songs.components.trackAlbumSearchQuery
import app.n_zik.android.feature.player.components.artwork.opposingTextOutlineColor
import app.n_zik.android.feature.player.components.artwork.playerTextOutlineColor
import app.n_zik.android.feature.player.components.artwork.playerTrackLabelColor
import app.n_zik.android.feature.player.components.background.LocalPlayerArtworkUnderControls
import app.n_zik.android.feature.player.components.background.rememberPlayerControlBackdrop
import app.n_zik.android.feature.player.components.information.PlayerInfoGlassRail
import app.n_zik.android.feature.player.components.information.PlayerInfoGlassRailScope
import app.n_zik.android.feature.player.components.information.PlayerInfoIconButton
import app.n_zik.android.feature.player.components.information.PlayerInformationFavoriteBackdrop
import app.n_zik.android.feature.player.components.information.PlayerTitleBadges
import app.n_zik.android.feature.player.dialog.SelectorArtistsDialog
import app.n_zik.android.feature.player.options.PlayerControlsType

private data class PlayerInfoGlyphs(
    val album: Int,
    val artist: Int,
    val albumLinked: Boolean,
    val artistLinked: Boolean,
)

/** Renders title and artist information in the Modern player style. */
@UnstableApi
@ExperimentalFoundationApi
@Composable
fun InfoAlbumAndArtistModern(
    player: Player,
    navController: NavController,
    albumId: String?,
    media: UiMedia,
    mediaId: String,
    title: String?,
    likedAt: Long?,
    artistIds: List<Info>?,
    isExplicit: Boolean,
    artist: String?,
    onCollapse: () -> Unit,
    disableScrollingText: Boolean = false,
    albumTitle: String? = player.currentMediaItem?.takeIf { it.mediaId == mediaId }?.mediaMetadata?.albumTitle?.toString(),
    albumPending: Boolean = false,
    artistsPending: Boolean = false,
    isRecommended: Boolean = false,
) {
    val glassTextFeedback = rememberGlassSettings().enabled
    val sampleNativeText = !glassTextFeedback && LocalPlayerArtworkUnderControls.current
    val (measureTitle, titleSurface) = rememberPlayerControlBackdrop(sampleNativeText, Color.Transparent, measureText = true)
    val (measureArtist, artistSurface) = rememberPlayerControlBackdrop(sampleNativeText, Color.Transparent, measureText = true)
    val linkedAlbumId = albumId?.takeIf(String::isNotBlank)
    val linkedArtists = remember(artistIds, media.isLocal) {
        artistIds.orEmpty().filter { isArtistIdForSong(it.id, media.isLocal) && (!media.isLocal || localTrackTag(it.name) != null) }
    }
    val titleColor = playerTrackLabelColor(linkedAlbumId != null, titleSurface)
    val artistColor = playerTrackLabelColor(linkedArtists.isNotEmpty(), artistSurface)

    val playerControlsType by rememberPreference(playerControlsTypeKey, PlayerControlsType.Essential)
    var selectedArtists by remember(mediaId, linkedArtists) { mutableStateOf<List<Info>?>(null) }
    val playerInfoShowIcon by rememberPreference(playerInfoShowIconsKey, true)
    val displayedArtistCount = remember(artist) { artist.splitArtistNames().size }
    val unknownArtist = stringResource(R.string.metadata_unknown_artist)
    val unknownTitle = stringResource(R.string.metadata_unknown_title)
    val artistQuery = playerTrackName(artist, isLocal = media.isLocal)
    val knownTitle = playerTrackName(title, isLocal = media.isLocal)
    val knownAlbum = playerTrackName(albumTitle, isLocal = media.isLocal)
    val displayTitle = knownTitle ?: unknownTitle
    val displayArtist = artistQuery ?: unknownArtist
    val (resolvedGlyphs, visibleGlyphs) = rememberInfoGlyphs(
        albumPending || artistsPending, knownAlbum, knownTitle, artistQuery,
        displayedArtistCount, linkedArtists, linkedAlbumId,
    )
    val albumActionLabel = stringResource(R.string.library_albums_title)
    val artistActionLabel = stringResource(R.string.library_artists_title)
    val albumQuery = trackAlbumSearchQuery(knownAlbum, knownTitle, artistQuery)
    val openAlbum: () -> Unit = {
        openPlayerAlbum(navController, linkedAlbumId, albumPending, albumQuery, onCollapse)
    }
    val openArtist: () -> Unit = {
        when (linkedArtists.size) {
            0 -> if (!artistsPending && openTrackMetadataSearch(navController, artistQuery, TrackMetadataSearch.Artist)) onCollapse()
            1 -> {
                navController.navigate("${NavRoutes.artist.name}/${linkedArtists.single().id}")
                onCollapse()
            }
            else -> selectedArtists = linkedArtists
        }
    }

    PlayerInfoGlassRail(iconsVisible = playerInfoShowIcon) {
    PlayerInformationFavoriteBackdrop(playerControlsType == PlayerControlsType.Modern) { titleBackdrop, favoriteBackdrop ->
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .padding(horizontal = 10.dp)
            .fillMaxWidth()
    ) {

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
            modifier = Modifier.fillMaxWidth()
        ) {

            ModernAlbumAction(
                playerInfoShowIcon, visibleGlyphs, resolvedGlyphs, linkedAlbumId, albumQuery,
                openAlbum, albumActionLabel,
            )

            ModernTitle(
                glassTextFeedback, openAlbum, displayTitle, disableScrollingText, isRecommended,
                isExplicit, titleBackdrop, measureTitle, titleColor, titleSurface,
            )
            if (playerControlsType == PlayerControlsType.Modern) {
                PlayerMetadataFavorite(favoriteBackdrop, likedAt, player, mediaId)
            }
        }

    }

    }

    Spacer(
        modifier = Modifier
            .height(10.dp)
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
        modifier = Modifier
            .padding(horizontal = 10.dp)
            .fillMaxWidth()
    ) {

        DialogPresence(target = selectedArtists) { artists ->
            SelectorArtistsDialog(
                title = stringResource(R.string.library_artists_title),
                onDismiss = { selectedArtists = null },
                values = artists,
                onValueSelected = {
                    navController.navigate(route = "${NavRoutes.artist.name}/${it}")
                    selectedArtists = null
                    onCollapse()
                }
            )
        }

        ModernArtistAction(
            playerInfoShowIcon, visibleGlyphs, resolvedGlyphs, linkedArtists, artistQuery,
            openArtist, artistActionLabel,
        )

        ModernArtist(
            glassTextFeedback, openArtist, displayArtist, disableScrollingText, measureArtist,
            artistColor, artistSurface,
        )

    }

    }
}

@UnstableApi
@ExperimentalFoundationApi
@Composable
private fun PlayerInfoGlassRailScope.ModernAlbumAction(
    playerInfoShowIcon: Boolean,
    visibleGlyphs: PlayerInfoGlyphs?,
    resolvedGlyphs: PlayerInfoGlyphs?,
    linkedAlbumId: String?,
    albumQuery: String?,
    openAlbum: () -> Unit,
    albumActionLabel: String,
) {
    if (playerInfoShowIcon) {
        PlayerInfoIconButton(
            icon = visibleGlyphs?.album,
            linked = visibleGlyphs?.albumLinked == true,
            color = colorPalette().text,
            inactiveColor = colorPalette().textDisabled,
            enabled = resolvedGlyphs != null && (linkedAlbumId != null || albumQuery != null),
            onClick = openAlbum,
            modifier = Modifier
                .size(26.dp)
                .semantics { contentDescription = albumActionLabel }
                .albumIconBounds()
        )

        Spacer(
            modifier = Modifier
                .width(8.dp)
        )
    }
}

@UnstableApi
@ExperimentalFoundationApi
@Composable
private fun RowScope.ModernTitle(
    glassTextFeedback: Boolean,
    openAlbum: () -> Unit,
    displayTitle: String,
    disableScrollingText: Boolean,
    isRecommended: Boolean,
    isExplicit: Boolean,
    titleBackdrop: Modifier,
    measureTitle: Modifier,
    titleColor: Color,
    titleSurface: Color?,
) {
    var modifierTitle = Modifier
        .clip(uiRoundnessShape()).combinedClickable(
            indication = glassControlIndication(),
            interactionSource = remember { MutableInteractionSource() },
            onClick = openAlbum,
            onLongClick = {
                textCopyToClipboard(displayTitle, context = appContext())
            }
        )

    val textoutline by rememberPreference(textoutlineKey, false)

    if (!disableScrollingText) modifierTitle = modifierTitle.basicMarquee()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
         .weight(1f)
    ) {
        PlayerTitleBadges(isRecommended, isExplicit, 18.dp)
     // Capture text separately so the passive badge can deform beyond the title canvas.
     Box(modifier = titleBackdrop.then(if (glassTextFeedback) modifierTitle else Modifier).then(measureTitle)) {
        BasicText(
            text = displayTitle,
            style = TextStyle(
                color = titleColor,
                fontStyle = typography().l.bold.fontStyle,
                fontWeight = typography().l.bold.fontWeight,
                fontSize = typography().l.bold.fontSize,
                fontFamily = typography().l.bold.fontFamily
            ),
            maxLines = 1,
            modifier = if (glassTextFeedback) Modifier else modifierTitle
        )
        BasicText(
            text = displayTitle,
            style = TextStyle(
                drawStyle = Stroke(width = 1.5f, join = StrokeJoin.Round),
                color = if (!textoutline) Color.Transparent
                else if (titleSurface != null) opposingTextOutlineColor(titleColor, 0.5f)
                else playerTextOutlineColor(colorPalette().isDark, 0.5f),
                fontStyle = typography().l.bold.fontStyle,
                fontWeight = typography().l.bold.fontWeight,
                fontSize = typography().l.bold.fontSize,
                fontFamily = typography().l.bold.fontFamily
            ),
            maxLines = 1,
            modifier = if (glassTextFeedback) Modifier else modifierTitle
        )
        }
    }
}

@UnstableApi
@ExperimentalFoundationApi
@Composable
private fun PlayerInfoGlassRailScope.ModernArtistAction(
    playerInfoShowIcon: Boolean,
    visibleGlyphs: PlayerInfoGlyphs?,
    resolvedGlyphs: PlayerInfoGlyphs?,
    linkedArtists: List<Info>,
    artistQuery: String?,
    openArtist: () -> Unit,
    artistActionLabel: String,
) {
    if (playerInfoShowIcon) {
        PlayerInfoIconButton(
            icon = visibleGlyphs?.artist,
            linked = visibleGlyphs?.artistLinked == true,
            color = colorPalette().text,
            inactiveColor = colorPalette().textDisabled,
            enabled = resolvedGlyphs != null && (linkedArtists.isNotEmpty() || artistQuery != null),
            onClick = openArtist,
            modifier = Modifier
                .size(24.dp)
                .padding(start = 2.dp)
                .semantics { contentDescription = artistActionLabel }
                .artistIconBounds()
        )

        Spacer(
            modifier = Modifier
                .width(12.dp)
        )
    }
}

@UnstableApi
@ExperimentalFoundationApi
@Composable
private fun ModernArtist(
    glassTextFeedback: Boolean,
    openArtist: () -> Unit,
    displayArtist: String,
    disableScrollingText: Boolean,
    measureArtist: Modifier,
    artistColor: Color,
    artistSurface: Color?,
) {
    var modifierArtist = Modifier
        .clip(uiRoundnessShape()).combinedClickable(
            indication = glassControlIndication(),
            interactionSource = remember { MutableInteractionSource() },
            onClick = openArtist,
            onLongClick = {
                textCopyToClipboard(displayArtist, context = appContext())
            }
        )

    val textoutline by rememberPreference(textoutlineKey, false)
    if (!disableScrollingText) modifierArtist = modifierArtist.basicMarquee()
    Box(modifier = (if (glassTextFeedback) modifierArtist else Modifier).then(measureArtist)) {
        BasicText(
            text = displayArtist,
            style = TextStyle(
                color = artistColor,
                fontStyle = typography().m.bold.fontStyle,
                fontSize = typography().m.bold.fontSize,
                fontWeight = typography().m.bold.fontWeight,
                fontFamily = typography().m.bold.fontFamily
            ),
            maxLines = 1,
            modifier = if (glassTextFeedback) Modifier else modifierArtist

        )
        BasicText(
            text = displayArtist,
            style = TextStyle(
                drawStyle = Stroke(width = 1.5f, join = StrokeJoin.Round),
                color = if (!textoutline) Color.Transparent
                else if (artistSurface != null) opposingTextOutlineColor(artistColor, 0.5f)
                else playerTextOutlineColor(colorPalette().isDark, 0.5f),
                fontStyle = typography().m.bold.fontStyle,
                fontSize = typography().m.bold.fontSize,
                fontWeight = typography().m.bold.fontWeight,
                fontFamily = typography().m.bold.fontFamily
            ),
            maxLines = 1,
            modifier = if (glassTextFeedback) Modifier else modifierArtist

        )
    }
}
@Composable
private fun rememberInfoGlyphs(
    pending: Boolean,
    knownAlbum: String?,
    knownTitle: String?,
    artistQuery: String?,
    displayedArtistCount: Int,
    linkedArtists: List<Info>,
    linkedAlbumId: String?,
): Pair<PlayerInfoGlyphs?, PlayerInfoGlyphs?> {
    val resolvedGlyphs = if (pending) null else PlayerInfoGlyphs(
        album = if (knownAlbum == null && knownTitle == null) R.drawable.unknown else R.drawable.album,
        artist = when {
            artistQuery == null -> R.drawable.unknown
            displayedArtistCount > 1 || linkedArtists.size > 1 -> R.drawable.people
            else -> R.drawable.person
        },
        albumLinked = linkedAlbumId != null,
        artistLinked = linkedArtists.isNotEmpty(),
    )
    var presentedGlyphs by remember { mutableStateOf(resolvedGlyphs) }
    val visibleGlyphs = resolvedGlyphs ?: presentedGlyphs
    if (resolvedGlyphs != null) SideEffect { presentedGlyphs = resolvedGlyphs }
    return resolvedGlyphs to visibleGlyphs
}

private fun openPlayerAlbum(
    navController: NavController,
    linkedAlbumId: String?,
    albumPending: Boolean,
    albumQuery: String?,
    onCollapse: () -> Unit,
) {
    if (linkedAlbumId != null) {
        navController.navigate("${NavRoutes.album.name}/$linkedAlbumId")
        onCollapse()
    } else if (!albumPending && openTrackMetadataSearch(navController, albumQuery, TrackMetadataSearch.Album)) {
        onCollapse()
    }
}
