package app.n_zik.android.feature.history.screen.local

import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import android.content.Context
import app.n_zik.android.R
import app.n_zik.android.feature.history.components.historyArtistGroups
import app.n_zik.android.feature.history.components.historyTitleGroups
import app.n_zik.android.design.menu.sort.Sort
import app.n_zik.android.data.database.ext.EventWithSong
import app.n_zik.android.data.ondevice.groupByDeviceAvailability
import app.n_zik.android.feature.library.options.HistorySortOrder
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.playback.services.streaming.isExplicitPlaybackTitle

internal fun projectLocalHistory(
    context: Context,
    list: List<EventWithSong>,
    availableIds: Set<String>,
    sort: Sort<HistorySortOrder>,
    parentalControlEnabled: Boolean,
): Map<out String?, List<EventWithSong>> {
    val filtered = if (parentalControlEnabled) list.filterNot { it.song.title.isExplicitPlaybackTitle() } else list
    val sorted = when (sort.sortOrder) {
        SortOrder.Ascending -> filtered
        SortOrder.Descending -> filtered.reversed()
    }
    return when (sort.sortBy) {
        HistorySortOrder.DATE -> {
            val today = LocalDate.now()
            val yesterday = today.minusDays(1)
            sorted.groupBy { event ->
                val eventDate = Instant.ofEpochMilli(event.event.timestamp)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
                val daysBetween = ChronoUnit.DAYS.between(eventDate, today)
                when {
                    eventDate.isEqual(today) -> context.getString(R.string.calendar_today)
                    eventDate.isEqual(yesterday) -> context.getString(R.string.calendar_yesterday)
                    daysBetween in 2..7 -> context.getString(R.string.calendar_days_ago, daysBetween.toInt())
                    daysBetween in 8..14 -> context.getString(R.string.calendar_last_week)
                    eventDate.year == today.year && eventDate.monthValue == today.monthValue -> context.getString(R.string.calendar_this_month)
                    eventDate.year == today.year -> SimpleDateFormat("MMMM", Locale.getDefault()).format(Date(event.event.timestamp)).replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                    eventDate.year == today.year - 1 -> context.getString(R.string.calendar_last_year)
                    else -> SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(event.event.timestamp)).replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                }
            }
        }
        HistorySortOrder.ALPHABETICAL -> {
            historyTitleGroups(sorted, sort.sortOrder)
        }
        HistorySortOrder.OnDevice -> {
            val ordered = filtered.groupByDeviceAvailability(sort.sortOrder) { it.song.id in availableIds }
            ordered.groupBy { "" }
        }
        HistorySortOrder.ARTIST -> {
            historyArtistGroups(sorted, sort.sortOrder)
        }
    }
}
