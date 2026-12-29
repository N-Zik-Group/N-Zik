package app.n_zik.android.feature.find.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.feedback.LocalGlassRippleActive
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.material.surfaces.LocalSurfaceBackdropColor
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.loading.InlineCircularLoader
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.feature.recognition.RecognizedTrack
import app.n_zik.android.feature.search.components.overlay.searchOverlayAction
import app.n_zik.android.feature.search.components.overlay.searchOverlayForegroundColor
import app.n_zik.android.feature.search.components.overlay.searchOverlaySurface
import app.n_zik.android.feature.search.components.overlay.searchOverlaySurfaceColor

@Composable
internal fun RecognizedTrackCard(
    track: RecognizedTrack,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onSearch: () -> Unit
) {
    val artworkShape = thumbnailShape()
    val showHighlight = LocalGlassRippleActive.current
    val cardBackdrop = rememberLayerBackdrop()
    val cardFill = colorPalette().background2
    val cardSurface = searchOverlaySurfaceColor(cardFill, GlassArea.SettingsCards)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .searchOverlaySurface(
                nativeShape = RoundedCornerShape(18.dp),
                fill = cardFill,
                area = GlassArea.SettingsCards,
                nativeBorder = colorPalette().accent.copy(alpha = 0.18f),
                exportedBackdrop = cardBackdrop,
            )
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(artworkShape)
        ) {
            ImageCacheFactory.Thumbnail(
                shape = artworkShape,
                thumbnailUrl = track.coverUrl ?: track.backgroundUrl,
                contentDescription = track.title,
                modifier = Modifier.matchParentSize()
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                track.title,
                style = typography().s,
                color = searchOverlayForegroundColor(colorPalette().text, cardFill, GlassArea.SettingsCards),
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                track.subtitle,
                style = typography().xs,
                color = searchOverlayForegroundColor(colorPalette().textSecondary, cardFill, GlassArea.SettingsCards),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            track.genre?.takeIf { it.isNotBlank() }?.let { genre ->
                Text(genre, style = typography().xxs, color = colorPalette().accent)
            }
            Spacer(Modifier.height(4.dp))
            CompositionLocalProvider(LocalSurfaceBackdropColor provides (cardSurface ?: cardFill),
                LocalGlassContainerBackdrop provides cardBackdrop,
                LocalGlassMaterialSource provides cardBackdrop) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .searchOverlayAction(CircleShape, colorPalette().accent, nativeIndication = showHighlight, onClick = onPlay),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isPlaying) {
                            InlineCircularLoader(
                                modifier = Modifier.size(18.dp),
                                color = searchOverlayForegroundColor(colorPalette().onAccent, colorPalette().accent),
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.play),
                                contentDescription = stringResource(R.string.player_action_play),
                                tint = searchOverlayForegroundColor(colorPalette().onAccent, colorPalette().accent, glyph = true),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .searchOverlayAction(RoundedCornerShape(10.dp), colorPalette().accent, nativeIndication = showHighlight, onClick = onSearch)
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            stringResource(R.string.recognition_action_more_details),
                            style = typography().xxs,
                            color = searchOverlayForegroundColor(colorPalette().onAccent, colorPalette().accent),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
