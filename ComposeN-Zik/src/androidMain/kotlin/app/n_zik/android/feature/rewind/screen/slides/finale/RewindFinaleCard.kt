package app.n_zik.android.feature.rewind.screen.slides.finale

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import app.n_zik.android.R
import app.n_zik.android.design.glass.feedback.glassGlobalIndication
import app.n_zik.android.design.icons.iconBadgeBackground
import app.n_zik.android.feature.rewind.screen.data.RewindData
import app.n_zik.android.feature.rewind.screen.rewindShareCaptureActive
import app.n_zik.android.feature.rewind.screen.slides.LocalRewindTextScale
import app.n_zik.android.feature.rewind.screen.slides.RewindActionFeedback
import app.n_zik.android.feature.rewind.screen.slides.RewindCardSurface
import app.n_zik.android.feature.rewind.screen.slides.RewindSlideSize
import app.n_zik.android.feature.rewind.screen.slides.RewindKicker
import app.n_zik.android.feature.rewind.screen.slides.RewindReveal
import app.n_zik.android.feature.rewind.screen.slides.RewindRevealDirection
import app.n_zik.android.feature.rewind.screen.slides.RewindStoryShell
import app.n_zik.android.feature.rewind.screen.slides.calculateListenerBadge
import app.n_zik.android.feature.rewind.screen.slides.formatRewindMinutes
import app.n_zik.android.feature.rewind.screen.slides.formatRewindNumber
import app.n_zik.android.feature.rewind.screen.slides.rewindActionShape
import app.n_zik.android.feature.rewind.screen.slides.rewindCardBackground
import app.n_zik.android.feature.rewind.screen.slides.rewindColors
import app.n_zik.android.feature.rewind.screen.slides.rewindCount

/** Shows the export menu live and the brand footer in captured frames. */
@Composable
fun RewindFinaleCard(
    data: RewindData,
    username: String,
    page: Int,
    pageCount: Int,
    active: Boolean,
    shareMode: Boolean,
    onShare: () -> Unit,
    onRestart: () -> Unit,
    onShareSlide: (() -> Unit)? = null,
    onRegeneratePlaylist: (suspend () -> Int)? = null,
    onRegenerateAlltime: (suspend () -> Int)? = null
) {
    val textScale = LocalRewindTextScale.current
    val topArtist = data.topArtists.firstOrNull()
    val topSong = data.topSongs.firstOrNull()
    val topAlbum = data.topAlbums.firstOrNull()
    val topPlaylist = data.topPlaylists.firstOrNull()
    val badge = calculateListenerBadge(data)
    var regenConfirmed by remember { mutableStateOf(false) }
    val regenScope = rememberCoroutineScope()
    val onRegenerate = onRegeneratePlaylist ?: onRegenerateAlltime
    var showExportMenu by remember { mutableStateOf(false) }
    // Solid tiles need contrast against their own surface without the slide scrim.
    val onLime = rewindColors.value.flatTextOn(rewindColors.value.lime)
    val onPink = rewindColors.value.flatTextOn(rewindColors.value.pink)
    val onBlue = rewindColors.value.flatTextOn(rewindColors.value.blue)
    val onOrange = rewindColors.value.flatTextOn(rewindColors.value.orange)
    val onPurple = rewindColors.value.flatTextOn(rewindColors.value.purple)
    val onYellow = rewindColors.value.flatTextOn(rewindColors.value.yellow)
    RewindStoryShell(
        page = page,
        pageCount = pageCount,
        background = rewindColors.value.ink,
        progressColor = rewindColors.value.cream,
        onNext = null,
        // The export menu already provides single-slide sharing.
        onShareSlide = null,
        showProgress = !shareMode,
        showBrand = true,
        backgroundArt = {
            RewindFinaleBackground()
        }
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val slideSize = RewindSlideSize.forHeight(maxHeight)
            // A smaller base delays the fit clamp on narrow screens.
            val statSize = textScale.size(slideSize.sp(14, 17))
            Column(modifier = Modifier.fillMaxSize()) {
                RewindReveal(active, 40, direction = RewindRevealDirection.Left) {
                    RewindKicker(stringResource(R.string.rewind_finale_kicker, data.periodLabel), rewindColors.value.lime, preserveCase = true)
                }
                Spacer(Modifier.height(10.dp))
                RewindReveal(active, 110, direction = RewindRevealDirection.Left) {
                    Text(
                        text = stringResource(R.string.rewind_finale_heading, data.periodLabel),
                        color = rewindColors.value.cream,
                        fontSize = textScale.size(slideSize.sp(34, 42)),
                        lineHeight = textScale.size(slideSize.sp(32, 38)),
                        letterSpacing = textScale.letterSpacing((-2.4).sp),
                        fontWeight = FontWeight.Black,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                RewindReveal(active, 190) {
                    Text(
                        text = username,
                        color = rewindColors.value.lime,
                        fontSize = textScale.size(9.sp),
                        fontWeight = FontWeight.Black,
                        letterSpacing = textScale.letterSpacing(0.8.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(slideSize.dp(8, 12)))
                // The grid yields before the export button because the deck cannot scroll.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(2f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FinaleStatTile(
                            label = stringResource(R.string.rewind_label_minutes),
                            value = formatRewindMinutes(data.stats.totalMinutes),
                            background = rewindColors.value.lime,
                            foreground = onLime,
                            valueSize = statSize,
                            active = active,
                            delayMillis = 260,
                            modifier = Modifier.weight(1f)
                        )
                        FinaleStatTile(
                            label = stringResource(R.string.rewind_label_plays),
                            value = formatRewindNumber(data.stats.totalPlays.toLong()),
                            background = rewindColors.value.pink,
                            foreground = onPink,
                            valueSize = statSize,
                            active = active,
                            delayMillis = 340,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FinaleStatTile(
                            label = stringResource(R.string.rewind_label_days),
                            value = formatRewindNumber(data.daysWithMusic.toLong()),
                            background = rewindColors.value.blue,
                            foreground = onBlue,
                            valueSize = statSize,
                            active = active,
                            delayMillis = 420,
                            modifier = Modifier.weight(1f)
                        )
                        FinaleStatTile(
                            label = stringResource(R.string.rewind_label_unique_songs),
                            value = formatRewindNumber(data.totalUniqueSongs.toLong()),
                            background = rewindColors.value.orange,
                            foreground = onOrange,
                            valueSize = statSize,
                            active = active,
                            delayMillis = 500,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FinaleStatTile(
                            label = stringResource(R.string.rewind_label_unique_artists),
                            value = formatRewindNumber(data.totalUniqueArtists.toLong()),
                            background = rewindColors.value.purple,
                            foreground = onPurple,
                            valueSize = statSize,
                            active = active,
                            delayMillis = 580,
                            modifier = Modifier.weight(1f)
                        )
                        FinaleStatTile(
                            label = stringResource(R.string.rewind_label_unique_albums),
                            value = formatRewindNumber(data.totalUniqueAlbums.toLong()),
                            background = rewindColors.value.yellow,
                            foreground = onYellow,
                            valueSize = statSize,
                            active = active,
                            delayMillis = 660,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(slideSize.dp(8, 10)))
                // Captured frames already show the badge in the footer.
                if (!shareMode && !rewindShareCaptureActive.value) {
                    RewindReveal(active, 740, scaleFrom = 0.94f) {
                        RewindCardSurface(rewindColors.value.cream, RoundedCornerShape(10.dp)) { cardSurface ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(cardSurface)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.rewind_finale_listener_level),
                                        color = rewindColors.value.ink.copy(alpha = 0.54f),
                                        fontSize = textScale.size(8.sp),
                                        fontWeight = FontWeight.Black,
                                        letterSpacing = textScale.letterSpacing(0.8.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(badge.titleId),
                                        color = rewindColors.value.ink,
                                        fontSize = textScale.size(13.sp),
                                        fontWeight = FontWeight.Black,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = badge.index.toString(),
                                    color = onLime,
                                    fontSize = textScale.size(15.sp),
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .rewindCardBackground(rewindColors.value.lime, CircleShape)
                                        .padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(slideSize.dp(8, 9)))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RewindReveal(
                        active = active,
                        delayMillis = 820,
                        direction = RewindRevealDirection.Left,
                        modifier = Modifier.weight(1f)
                    ) {
                        FinaleFeature(
                            label = stringResource(R.string.rewind_finale_top_artist),
                            title = topArtist?.artist?.cleanName() ?: "—",
                            subtitle = topArtist?.let { stringResource(R.string.rewind_minutes_compact, formatRewindNumber(it.minutes)) } ?: "",
                            imageUrl = topArtist?.artist?.thumbnailUrl,
                            circular = true,
                            artistName = topArtist?.artist?.cleanName(),
                            background = rewindColors.value.purple
                        )
                    }
                    RewindReveal(
                        active = active,
                        delayMillis = 880,
                        direction = RewindRevealDirection.Right,
                        modifier = Modifier.weight(1f)
                    ) {
                        FinaleFeature(
                            label = stringResource(R.string.rewind_finale_top_song),
                            title = topSong?.song?.cleanTitle() ?: "—",
                            subtitle = topSong?.let { rewindCount(R.plurals.rewind_play_count_label, it.playCount.toLong()) } ?: "",
                            imageUrl = topSong?.song?.thumbnailUrl,
                            circular = false,
                            artistName = null,
                            background = rewindColors.value.red
                        )
                    }
                }
                Spacer(Modifier.height(slideSize.dp(8, 9)))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RewindReveal(
                        active = active,
                        delayMillis = 940,
                        direction = RewindRevealDirection.Left,
                        modifier = Modifier.weight(1f)
                    ) {
                        FinaleFeature(
                            label = stringResource(R.string.rewind_finale_top_album),
                            title = topAlbum?.album?.cleanTitle() ?: "—",
                            subtitle = topAlbum?.let { stringResource(R.string.rewind_minutes_compact, formatRewindNumber(it.minutes)) } ?: "",
                            imageUrl = topAlbum?.album?.thumbnailUrl,
                            circular = false,
                            artistName = null,
                            background = rewindColors.value.yellow,
                            labelColor = rewindColors.value.ink
                        )
                    }
                    RewindReveal(
                        active = active,
                        delayMillis = 1_000,
                        direction = RewindRevealDirection.Right,
                        modifier = Modifier.weight(1f)
                    ) {
                        // Playlists have no cover field, so use the most-played track.
                        FinaleFeature(
                            label = stringResource(R.string.rewind_finale_top_playlist),
                            title = topPlaylist?.playlist?.playlist?.cleanName() ?: "—",
                            subtitle = topPlaylist?.let { rewindCount(R.plurals.rewind_meta_song_count, it.songCount.toLong()) } ?: "",
                            imageUrl = null,
                            circular = false,
                            artistName = null,
                            playlistId = topPlaylist?.playlist?.playlist?.id,
                            playlistName = topPlaylist?.playlist?.playlist?.name.orEmpty(),
                            playlistBrowseId = topPlaylist?.playlist?.playlist?.browseId,
                            playlistIsYoutube = topPlaylist?.playlist?.playlist?.isYoutubePlaylist ?: false,
                            background = rewindColors.value.lime,
                            labelColor = rewindColors.value.ink
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                // Single-page captures must match the full deck export.
                if (shareMode || rewindShareCaptureActive.value) {
                    RewindReveal(active, 1_060) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.rewind_finale_brand, data.periodLabel),
                                color = rewindColors.value.lime,
                                fontSize = textScale.size(10.sp),
                                fontWeight = FontWeight.Black,
                                letterSpacing = textScale.letterSpacing(1.0.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            // A solid surface keeps the badge readable over the artwork.
                            RewindCardSurface(rewindColors.value.cream, RoundedCornerShape(100.dp)) { cardSurface ->
                                Row(
                                    modifier = Modifier
                                        .then(cardSurface)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(badge.titleId),
                                        color = rewindColors.value.ink,
                                        fontSize = textScale.size(11.sp),
                                        fontWeight = FontWeight.Black,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = badge.index.toString(),
                                        color = onLime,
                                        fontSize = textScale.size(12.sp),
                                        fontWeight = FontWeight.Black,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .rewindCardBackground(rewindColors.value.lime, CircleShape)
                                            .padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    RewindReveal(active, 1_080) {
                        val actionShape = rewindActionShape(RoundedCornerShape(100.dp))
                        RewindActionFeedback(actionShape, nativeIndicationEnabled = false) { feedback, source ->
                            Row(
                                modifier = Modifier.then(feedback)
                                    .fillMaxWidth()
                                    .iconBadgeBackground(rewindColors.value.lime, actionShape)
                                    .clickable(
                                        onClick = { showExportMenu = true },
                                        indication = if (source == null) glassGlobalIndication(null) else null,
                                        interactionSource = source
                                    )
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.share_social),
                                    contentDescription = null,
                                    tint = onLime,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.rewind_finale_export_options),
                                    color = onLime,
                                    fontSize = textScale.size(11.sp),
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = textScale.letterSpacing(0.7.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    RewindFinaleExportMenu(
        showExportMenu = showExportMenu,
        onDismiss = { showExportMenu = false },
        regenConfirmed = { regenConfirmed },
        onRegenerationConfirmation = { regenConfirmed = it },
        regeneratesPeriodPlaylist = onRegeneratePlaylist != null,
        onRegenerate = onRegenerate,
        regenScope = regenScope,
        onShareSlide = onShareSlide,
        onShare = onShare,
        onRestart = onRestart,
    )
}
