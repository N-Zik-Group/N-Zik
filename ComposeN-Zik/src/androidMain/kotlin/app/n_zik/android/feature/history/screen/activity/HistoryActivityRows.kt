package app.n_zik.android.feature.history.screen.activity

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.home.buildSectionDefs
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.feature.home.screen.feed.sections.displayLabel
import app.n_zik.android.enums.Countries
import app.n_zik.android.models.Song
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.items.ItemArtworkPlaceholder
import app.n_zik.android.design.items.ItemContainer
import app.n_zik.android.design.items.RenderThumbnail
import app.n_zik.android.feature.history.screen.list.HistorySectionTitle
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.feature.player.components.controls.getLikedIcon
import app.n_zik.android.core.media.homeSectionId
import app.n_zik.android.core.media.remoteSectionTitle
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.design.helpers.ui.shimmerEffect

@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.historyActivityRows(
    rows: List<HistoryActivity>,
    expanded: Set<String>,
    toggle: (String) -> Unit,
    shimmer: Boolean,
    songRow: @Composable LazyItemScope.(Song) -> Unit,
) {
    val today = LocalDate.now()
    rows.groupBy { it.day }.forEach { (day, activities) ->
        stickyHeader(key = "day:$day") {
            HistorySectionTitle(when (day) {
                today -> stringResource(R.string.calendar_today)
                today.minusDays(1) -> stringResource(R.string.calendar_yesterday)
                else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
            }, shimmer = shimmer)
        }
        activities.forEach { activity ->
            val open = activity.key in expanded
            item(key = activity.key, contentType = "activity") {
                val motion = !shimmer && isGlassMotionAllowed()
                Box(if (motion) Modifier.animateItem() else Modifier) {
                    if (shimmer) HistoryActivityPlaceholder(activity)
                    else ActivitySummary(activity, open, motion) { toggle(activity.key) }
                }
            }
            if (open) {
                itemsIndexed(
                    activity.songs,
                    key = { _, song -> "detail:${activity.key}:${song.id}" },
                    contentType = { _, _ -> "detail" },
                ) { _, song ->
                    val itemScope = this
                    val animation = if (!shimmer && isGlassMotionAllowed()) Modifier.animateItem() else Modifier
                    Column(animation.padding(start = 24.dp)) {
                        itemScope.songRow(song)
                        activity.originLabel(song.id)?.let { label ->
                            val inset = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                            if (shimmer) ItemTextPlaceholder(label, typography().s, inset)
                            else BasicText(label, style = typography().s.copy(color = colorPalette().textSecondary),
                                modifier = inset)
                        }
                    }
                }
            }
        }
    }
}

private val homeSectionLabels by lazy { buildSectionDefs().mapValues { it.value.labelRes } }

@Composable
internal fun homeSectionLabel(section: String): String {
    val id = section.homeSectionId() ?: return section.remoteSectionTitle()
    if (id.startsWith("charts:")) {
        val country = Countries.entries.firstOrNull { it.name == id.substringAfter(':') }
        if (country != null) return stringResource(
            R.string.recommendations_charts_country_format,
            stringResource(R.string.recommendations_charts_title),
            country.displayLabel(),
        )
    }
    return homeSectionLabels[id]?.let { stringResource(it) } ?: section
}

@Composable
private fun HistoryActivity.originLabel(songId: String): String? {
    if (added) return null
    val origin = origins[songId] ?: return null
    val surface = PlaybackSurface.entries.firstOrNull { it.name == origin.page }
    val page = when (surface) {
        PlaybackSurface.OnlineSearch, PlaybackSurface.LocalSearch, PlaybackSurface.Recognition,
        PlaybackSurface.Link -> R.string.search_title
        PlaybackSurface.QuickPicks, PlaybackSurface.Charts, PlaybackSurface.Moods -> R.string.home_title
        PlaybackSurface.Top, PlaybackSurface.Downloads, PlaybackSurface.Cached,
        PlaybackSurface.Disliked, PlaybackSurface.Device -> R.string.library_songs_title
        null -> when (sourceType) {
            "favorites" -> R.string.library_songs_title
            "album" -> R.string.history_activity_album
            "artist" -> R.string.history_activity_artist
            "playlist" -> R.string.settings_local_playlist_title
            "youtubePlaylist" -> R.string.playlist_youtube_title
            "podcast" -> R.string.podcast_title
            else -> return null
        }
        else -> surface.label
    }
    val section = origin.section?.let {
        displaySourceTitle(LocalContext.current, if (surface == PlaybackSurface.Home) homeSectionLabel(it) else it)
    } ?: when {
        surface != null && page != surface.label -> stringResource(surface.label)
        sourceType == "favorites" -> stringResource(R.string.library_favorites_title)
        else -> displaySourceTitle(LocalContext.current)
    }
    return listOfNotNull(stringResource(page), section?.takeIf { it.isNotBlank() }).distinct().joinToString(" › ")
}

@Composable
internal fun HistoryActivity.caption(): String {
    val count = songs.size
    val summary = pluralStringResource(if (added) R.plurals.history_tracks_added else R.plurals.history_tracks_played, count, count)
    val kind = stringResource(when (sourceType) {
        "artist" -> R.string.history_activity_artist
        "album" -> R.string.history_activity_album
        "favorites", "playlist", "youtubePlaylist" -> R.string.history_activity_playlist
        "podcast" -> R.string.podcast_title
        else -> R.string.metadata_track
    })
    val credits = if (sourceType == null || sourceType == "album") {
        songs.mapNotNull { it.artistsText?.takeIf(String::isNotBlank) }.distinct().singleOrNull()
    } else null
    val detail = if (credits == null) kind else stringResource(R.string.history_activity_description, kind, credits)
    return stringResource(R.string.history_activity_description, summary, detail)
}

@Composable
internal fun HistoryActivity.AdditionBadge(modifier: Modifier = Modifier) {
    if (!added) return
    val palette = colorPalette()
    if (sourceType == "favorites") {
        Icon(painterResource(getLikedIcon()), null, modifier.size(12.dp), tint = palette.favoritesIcon)
    } else {
        Icon(
            painterResource(R.drawable.playlist), null,
            modifier.size(24.dp).clip(thumbnailShape()).background(palette.accent).padding(5.dp),
            tint = palette.onAccent,
        )
    }
}

@Composable
internal fun HistoryActivityPlaceholder(row: HistoryActivity? = null) {
    val size = Dimensions.thumbnails.song
    ItemContainer(false, size, Modifier) {
        ItemArtworkPlaceholder(size, false, if (row?.sourceType == "artist") artistThumbnailShape() else thumbnailShape())
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ItemTextPlaceholder(row?.displaySourceTitle(LocalContext.current) ?: row?.songs?.firstOrNull()?.cleanTitle(), typography().m.semiBold)
                ItemTextPlaceholder(row?.caption(), typography().s, width = 0.45f)
            }
            Box(Modifier.size(20.dp).clip(CircleShape).shimmerEffect())
        }
    }
}

@Composable
private fun ActivitySummary(row: HistoryActivity, expanded: Boolean, motion: Boolean, toggle: () -> Unit) {
    val rotation = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(if (motion) 220 else 0),
        label = "historyExpansion",
    )
    val title = if (row.sourceType == "favorites") stringResource(R.string.library_favorites_title)
        else row.displaySourceTitle(LocalContext.current) ?: row.songs.first().cleanTitle()
    val size = Dimensions.thumbnails.song
    val palette = colorPalette()
    ItemContainer(false, size, Modifier.clip(uiRoundnessShape()).clickable(onClick = toggle)) {
        val shape = if (row.sourceType == "artist") artistThumbnailShape() else thumbnailShape()
        Box(Modifier.size(size)) {
            val image = if (row.added) row.songs.first().thumbnailUrl else row.sourceThumbnail
            RenderThumbnail(image ?: row.songs.first().thumbnailUrl.orEmpty(), null, ContentScale.Crop,
                modifier = Modifier.size(size).clip(shape))
            row.AdditionBadge(Modifier.align(Alignment.BottomStart).offset(x = (-4).dp, y = 4.dp))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(title, style = typography().m.semiBold.copy(color = palette.text),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(row.caption(), style = typography().s.copy(color = palette.textSecondary),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(painterResource(R.drawable.chevron_down),
                contentDescription = null, modifier = Modifier.size(20.dp).rotate(rotation.value), tint = palette.textSecondary)
        }
    }
}
