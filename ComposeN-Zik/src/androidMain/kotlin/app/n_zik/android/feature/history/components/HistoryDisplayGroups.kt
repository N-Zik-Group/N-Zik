package app.n_zik.android.feature.history.components

import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.database.ext.EventWithSong
import app.n_zik.android.enums.SortOrder

internal fun <T> List<T>.sortHistoryByText(order: SortOrder, text: (T) -> String?): List<T> =
    if (order == SortOrder.Ascending) sortedBy(text) else sortedByDescending(text)

/** Group visible names without changing the stored events used for playback or removal. */
internal fun historyTitleGroups(events: List<EventWithSong>, order: SortOrder): Map<String, List<EventWithSong>> =
    events.sortHistoryByText(order) { cleanPrefix(it.song.title) }
        .groupBy { cleanPrefix(it.song.title).firstOrNull()?.uppercase() ?: "#" }

internal fun historyArtistGroups(events: List<EventWithSong>, order: SortOrder): Map<String?, List<EventWithSong>> =
    events.sortHistoryByText(order) { it.song.artistsText?.let(::cleanPrefix) }
        .groupBy { event ->
            event.song.artistsText?.let(::cleanPrefix)?.substringBefore(',')?.trim()?.takeIf(String::isNotEmpty)
        }
