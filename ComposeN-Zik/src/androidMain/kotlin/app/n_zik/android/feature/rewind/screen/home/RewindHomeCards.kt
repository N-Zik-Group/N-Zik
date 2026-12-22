package app.n_zik.android.feature.rewind.screen.home

import java.util.Locale
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.n_zik.android.R
import app.n_zik.android.design.glass.controls.PageButtonFeedback
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.loading.ShimmerFade
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.feature.rewind.screen.slides.RewindArtwork
import app.n_zik.android.feature.rewind.screen.slides.RewindPlaylistArtwork
import app.n_zik.android.feature.rewind.screen.slides.formatRewindNumber
import app.n_zik.android.feature.rewind.screen.slides.rewindCollageFrame
import app.n_zik.android.feature.rewind.screen.slides.rewindCount
import app.n_zik.android.design.loading.MeasuredMetadataPlaceholder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.layout.modifiers.shimmerEffect
import app.n_zik.android.feature.rewind.screen.data.MonthlyStat
import app.n_zik.android.feature.rewind.screen.data.TopArtworks

/** Card artwork keeps Glass; native feedback lets overview drags scroll the parent page. */
@Composable
private fun RewindHomeCardFeedback(
    content: @Composable (Modifier, MutableInteractionSource?) -> Unit,
) {
    PageButtonFeedback(
        material = false,
        enabled = true,
        shape = uiRoundnessShape(),
        interactionSource = null,
        settings = rememberGlassSettings().copy(jellyEnabled = false),
        content = content,
    )
}

/** The year and all-time rows put period totals over a strip of top artwork. */
@Composable
internal fun RewindHomeYearRow(
    label: String,
    stats: String,
    tops: TopArtworks,
    // An unfinished year hides previews until its deck unlocks.
    locked: Boolean,
    onClick: () -> Unit,
    onLockedTap: () -> Unit = {},
    shimmer: Boolean = false,
) {
    val palette = colorPalette()
    val rowHeight = 96.dp
    val hasArtwork = !tops.song.isNullOrBlank() ||
        !tops.album.isNullOrBlank() ||
        !tops.artist.isNullOrBlank() ||
        tops.playlist != null
    RewindHomeCardFeedback { feedback, source ->
        Box(
            modifier = Modifier.then(feedback)
                .fillMaxWidth()
                .height(rowHeight)
                .rewindCollageFrame(palette.background1, uiRoundnessShape())
                .clip(uiRoundnessShape())
                // Use the theme background while the artwork is loading.
                .background(palette.background1)
                .clickable(enabled = !shimmer, interactionSource = source,
                    indication = if (source == null) LocalIndication.current else null,
                    onClick = if (locked) onLockedTap else onClick),
            contentAlignment = Alignment.CenterStart
        ) {
            if (!shimmer) {
                if (locked) {
                    // Hide previews to avoid spoiling the annual deck.
                    RewindHomeLauncherBox(Modifier.fillMaxSize())
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.7f))
                    )
                } else if (hasArtwork) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (tops.song.isNullOrBlank()) {
                                RewindHomeLauncherBox(Modifier.fillMaxSize())
                            } else {
                                RewindArtwork(
                                    imageUrl = tops.song,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            if (tops.album.isNullOrBlank()) {
                                RewindHomeLauncherBox(Modifier.fillMaxSize())
                            } else {
                                RewindArtwork(
                                    imageUrl = tops.album,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            if (tops.artist.isNullOrBlank()) {
                                RewindHomeLauncherBox(Modifier.fillMaxSize())
                            } else {
                                RewindArtwork(
                                    imageUrl = tops.artist,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        // Size the mosaic by height so its covers fill the quadrant.
                        BoxWithConstraints(modifier = Modifier.weight(1f)) {
                            val playlist = tops.playlist
                            if (playlist != null) {
                                RewindPlaylistArtwork(
                                    playlistId = playlist.playlist.id,
                                    title = playlist.playlist.cleanName(),
                                    name = playlist.playlist.name,
                                    browseId = playlist.playlist.browseId,
                                    isYoutubePlaylist = playlist.playlist.isYoutubePlaylist,
                                    sizeDp = maxHeight,
                                    shape = RoundedCornerShape(0.dp),
                                    emptyFallback = true,
                                    // The year row paints its own dark scrim over the strip.
                                    dimOverlay = false,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                RewindHomeLauncherBox(Modifier.fillMaxSize())
                            }
                        }
                    }
                    // The scrim keeps the text legible over any artwork.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.7f))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.55f))
                    )
                    RewindHomeLauncherBox(Modifier.fillMaxSize())
                }
            }
            ShimmerFade(shimmer, Modifier.fillMaxSize()) {
                Spacer(Modifier.fillMaxSize().alpha(0.25f).shimmerEffect())
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RewindValueText(shimmer,
                        text = label,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.5.sp
                    )
                    Spacer(Modifier.weight(1f))
                    RewindValueText(shimmer,
                        text = stats,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(4.dp))
                    if (locked) {
                        Icon(
                            painter = painterResource(R.drawable.locked),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(15.dp)
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.chevron_forward),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun RewindHomeMonthCell(
    modifier: Modifier = Modifier,
    month: MonthlyStat,
    empty: Boolean,
    locked: Boolean,
    tops: TopArtworks,
    onClick: () -> Unit,
    onLockedTap: () -> Unit = {},
    onEmptyTap: () -> Unit = {},
    shimmer: Boolean = false,
) {
    val palette = colorPalette()
    val playable = !empty && !locked
    val showArtwork = playable &&
        (!tops.song.isNullOrBlank() ||
            !tops.artist.isNullOrBlank() ||
            !tops.album.isNullOrBlank() ||
            tops.playlist != null)
    RewindHomeCardFeedback { feedback, source ->
        Box(
            modifier = modifier.then(feedback)
                .aspectRatio(0.92f)
                .rewindCollageFrame(palette.background1, uiRoundnessShape())
                .clip(uiRoundnessShape())
                // Use the theme background while the artwork is loading.
                .background(palette.background1)
                .clickable(enabled = !shimmer, interactionSource = source,
                    indication = if (source == null) LocalIndication.current else null,
                    onClick = when {
                        playable -> onClick
                        locked -> onLockedTap
                        else -> onEmptyTap
                    }),
            contentAlignment = Alignment.CenterStart
        ) {
            if (!shimmer) {
                if (showArtwork) {
                    RewindHomeMonthCollage(tops, Modifier.fillMaxSize())
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.7f))
                    )
                } else {
                    RewindHomeLauncherBox(Modifier.fillMaxSize())
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.7f))
                    )
                    if (locked) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.locked),
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }
            ShimmerFade(shimmer, Modifier.fillMaxSize()) {
                Spacer(Modifier.fillMaxSize().alpha(0.25f).shimmerEffect())
            }
            Column(modifier = Modifier.padding(9.dp)) {
                RewindValueText(shimmer,
                    text = month.month.uppercase(Locale.getDefault()),
                    color = if (showArtwork || empty || locked) Color.White else palette.text,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.7.sp
                )
                if (locked) {
                    Spacer(Modifier.height(4.dp))
                    RewindValueText(shimmer,
                        text = stringResource(R.string.rewind_home_locked),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Medium
                    )
                } else if (playable) {
                    Spacer(Modifier.height(4.dp))
                    RewindValueText(shimmer,
                        text = rewindHomeDuration(month.minutes),
                        color = if (showArtwork) Color.White else palette.text,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(2.dp))
                    RewindValueText(shimmer,
                        text = rewindCount(R.plurals.rewind_play_count_label, month.plays.toLong()),
                        color = if (showArtwork) Color.White.copy(alpha = 0.7f) else palette.textSecondary,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    Spacer(Modifier.height(4.dp))
                    RewindValueText(shimmer,
                        text = stringResource(R.string.rewind_home_month_empty_sad),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
internal fun RewindValueText(
    shimmer: Boolean,
    text: String,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
) {
    ShimmerSlot(shimmer, placeholder = {
        val style = LocalTextStyle.current
        MeasuredMetadataPlaceholder(text, style.copy(
            fontSize = if (fontSize == TextUnit.Unspecified) style.fontSize else fontSize,
            fontWeight = fontWeight ?: style.fontWeight,
            letterSpacing = if (letterSpacing == TextUnit.Unspecified) style.letterSpacing else letterSpacing,
        ))
    }) {
        Text(text, color = color, fontSize = fontSize, fontWeight = fontWeight, letterSpacing = letterSpacing)
    }
}

/** Formats compact listening time using the deck string for durations under an hour. */
@Composable
internal fun rewindHomeDuration(minutes: Long): String {
    val hours = (minutes / 60L).toInt()
    val rest = (minutes % 60L).toInt()
    return if (hours > 0) {
        stringResource(R.string.rewind_home_duration, hours, rest)
    } else {
        stringResource(R.string.rewind_minutes_compact, formatRewindNumber(minutes))
    }
}
