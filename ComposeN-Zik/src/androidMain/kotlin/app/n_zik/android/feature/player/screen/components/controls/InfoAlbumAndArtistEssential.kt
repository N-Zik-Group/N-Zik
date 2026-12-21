package app.n_zik.android.feature.player.screen.components.controls

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.launch

import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.player.dialog.SelectorArtistsDialog
import app.n_zik.android.design.glass.actions.GlassStandaloneActionSize
import app.n_zik.android.design.glass.material.surfaces.surfaceSourcePalette
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.feature.player.components.artwork.opposingTextOutlineColor
import app.n_zik.android.feature.player.components.artwork.playerTextOutlineColor
import app.n_zik.android.feature.player.components.artwork.playerTrackLabelColor
import app.n_zik.android.feature.player.components.background.LocalPlayerArtworkUnderControls
import app.n_zik.android.feature.player.components.background.rememberPlayerControlBackdrop
import app.n_zik.android.feature.player.components.information.PlayerInformationFavoriteAction
import app.n_zik.android.feature.player.components.information.PlayerInformationFavoriteBackdrop
import app.n_zik.android.feature.player.components.information.PlayerTitleBadges
import app.n_zik.android.feature.player.components.information.playerFavoriteIcon
import app.n_zik.android.feature.player.components.information.rememberPlayerTitleBadgeTransition
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.sync.YouTubeSync
import app.n_zik.android.data.settings.options.ButtonState
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.feature.player.options.PlayerControlsType
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.data.models.ui.UiMedia
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.helpers.ui.HorizontalfadingEdge2
import app.n_zik.android.design.helpers.ui.bold
import app.n_zik.android.data.settings.buttonStateKey
import app.n_zik.android.design.helpers.ui.conditional
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.playerControlsTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.core.clipboard.textCopyToClipboard
import app.n_zik.android.data.settings.textoutlineKey

/** Renders title and artist information in the Essential player style. */
@UnstableApi
@ExperimentalFoundationApi
@Composable
fun InfoAlbumAndArtistEssential(
    player: Player,
    navController: NavController,
    albumId: String?,
    media: UiMedia,
    mediaId: String,
    title: String?,
    likedAt: Long?,
    artistIds: List<Info>?,
    artist: String?,
    isExplicit: Boolean,
    onCollapse: () -> Unit,
    disableScrollingText: Boolean = false,
    isRecommended: Boolean = false,
) {
    val glassTextFeedback = rememberGlassSettings().enabled
    val sampleNativeText = !glassTextFeedback && LocalPlayerArtworkUnderControls.current
    val (measureTitle, titleSurface) = rememberPlayerControlBackdrop(sampleNativeText, Color.Transparent, measureText = true)
    val (measureArtist, artistSurface) = rememberPlayerControlBackdrop(sampleNativeText, Color.Transparent, measureText = true)
    val titleColor = playerTrackLabelColor(albumId != null, titleSurface)
    val artistColor = playerTrackLabelColor(artistIds?.isEmpty() != true, artistSurface)

    val playerControlsType by rememberPreference(playerControlsTypeKey, PlayerControlsType.Essential)
    var showthumbnail by rememberPreference(showthumbnailKey, true)
    var selectedArtists by remember(mediaId, artistIds) { mutableStateOf<List<Info>?>(null) }
    var textoutline by rememberPreference(textoutlineKey, false)
    val buttonState by rememberPreference(buttonStateKey, ButtonState.Idle)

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
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {


            val badges = rememberPlayerTitleBadgeTransition(isRecommended, isExplicit)
            val badgeOverflow = glassTextFeedback && (badges.currentState.hasBadges || badges.targetState.hasBadges)
            var modifierTitle = Modifier
                .then(if (badgeOverflow) Modifier else Modifier.clip(uiRoundnessShape()))
                .combinedClickable (
                    indication = if (glassTextFeedback) LocalIndication.current else ripple(bounded = true),
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {
                        if (albumId != null) {
                            navController.navigate(route = "${NavRoutes.album.name}/${albumId}")
                            onCollapse()
                        }
                    },
                    onLongClick = {
                        textCopyToClipboard(cleanPrefix(title ?: ""), context = appContext())
                    }
                )

            if (!disableScrollingText && !badgeOverflow) modifierTitle = modifierTitle.basicMarquee()

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .then(if (badgeOverflow) Modifier else titleBackdrop)
                    .conditional(!disableScrollingText && !badgeOverflow){HorizontalfadingEdge2(0.025f)},
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = modifierTitle
                    .conditional(!disableScrollingText) {padding(horizontal = maxWidth * 0.025f)}
                    .conditional(playerControlsType == PlayerControlsType.Modern) { padding(start = GlassStandaloneActionSize) }
                ) {
                    PlayerTitleBadges(badges, 18.dp, gap = 5.dp)
                    // The badge must stay outside the text's clip, marquee and offscreen fade canvas.
                    Box(modifier = (if (badgeOverflow) Modifier
                        .weight(1f, fill = false)
                        .then(titleBackdrop)
                        .clip(uiRoundnessShape())
                        .conditional(!disableScrollingText) { HorizontalfadingEdge2(0.025f).basicMarquee() }
                        else Modifier).then(measureTitle)) {
                        BasicText(
                            text = cleanPrefix(title ?: ""),
                            style = TextStyle(
                                textAlign = TextAlign.Center,
                                color = titleColor,
                                fontStyle = typography().l.bold.fontStyle,
                                fontWeight = typography().l.bold.fontWeight,
                                fontSize = typography().l.bold.fontSize,
                                fontFamily = typography().l.bold.fontFamily
                            ),
                            maxLines = 1,
                        )
                        BasicText(
                            text = cleanPrefix(title ?: ""),
                            style = TextStyle(
                                drawStyle = Stroke(width = 1.5f, join = StrokeJoin.Round),
                                textAlign = TextAlign.Center,
                                color = if (!textoutline) Color.Transparent
                                else if (titleSurface != null) opposingTextOutlineColor(titleColor, 0.5f)
                                else playerTextOutlineColor(colorPalette().isDark, 0.5f),
                                fontStyle = typography().l.bold.fontStyle,
                                fontWeight = typography().l.bold.fontWeight,
                                fontSize = typography().l.bold.fontSize,
                                fontFamily = typography().l.bold.fontFamily
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }

            if (playerControlsType == PlayerControlsType.Modern) {
                val favoritePalette = surfaceSourcePalette()
                PlayerInformationFavoriteAction(
                    ownBackdrop = favoriteBackdrop,
                    color = favoritePalette.favoritesIcon,
                    dislikedColor = favoritePalette.red,
                    icon = playerFavoriteIcon(likedAt),
                    onClick = {
                        player.currentMediaItem?.takeIf { it.mediaId == mediaId }?.let { item ->
                            NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                                YouTubeSync.rotateSongLikeState(appContext(), item)
                            }
                        }
                    },
                )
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
        horizontalArrangement = Arrangement.Center,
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


        var modifierArtist = Modifier
            .clip(uiRoundnessShape()).combinedClickable (
                indication = if (glassTextFeedback) LocalIndication.current else ripple(bounded = true),
                interactionSource = remember { MutableInteractionSource() },
                onClick = {
                    if (artistIds?.isNotEmpty() == true && artistIds.size > 1)
                        selectedArtists = artistIds
                    if (artistIds?.isNotEmpty() == true && artistIds.size == 1) {
                        navController.navigate(route = "${NavRoutes.artist.name}/${artistIds[0].id}")
                        onCollapse()
                    }
                },
                onLongClick = {
                    textCopyToClipboard(artist ?: "", context = appContext())
                }
            )

        if (!disableScrollingText) modifierArtist = modifierArtist.basicMarquee()

        BoxWithConstraints(
            modifier = Modifier
                .conditional(!disableScrollingText){HorizontalfadingEdge2(0.025f)},
            contentAlignment = Alignment.Center
        ) {
            val artistHorizontalInset = maxWidth * .025f
            Box((if (glassTextFeedback) modifierArtist
                .conditional(!disableScrollingText) { padding(horizontal = artistHorizontalInset) } else Modifier)
                .then(measureArtist)) {
            BasicText(
                text = artist ?: "",
                style = TextStyle(
                    textAlign = TextAlign.Center,
                    color = artistColor,
                    fontStyle = typography().m.bold.fontStyle,
                    fontSize = typography().m.bold.fontSize,
                    fontFamily = typography().m.bold.fontFamily
                ),
                maxLines = 1,
                modifier = if (glassTextFeedback) Modifier else modifierArtist
                    .conditional(!disableScrollingText){padding(horizontal = artistHorizontalInset)}

            )
            BasicText(
                text = artist ?: "",
                style = TextStyle(
                    drawStyle = Stroke(width = 1.5f, join = StrokeJoin.Round),
                    textAlign = TextAlign.Center,
                    color = if (!textoutline) Color.Transparent
                    else if (artistSurface != null) opposingTextOutlineColor(artistColor, 0.5f)
                    else playerTextOutlineColor(colorPalette().isDark, 0.5f),
                    fontStyle = typography().m.bold.fontStyle,
                    fontSize = typography().m.bold.fontSize,
                    fontFamily = typography().m.bold.fontFamily
                ),
                maxLines = 1,
                modifier = if (glassTextFeedback) Modifier else modifierArtist
                    .conditional(!disableScrollingText){padding(horizontal = artistHorizontalInset)}

            )
            }
        }

    }

}
