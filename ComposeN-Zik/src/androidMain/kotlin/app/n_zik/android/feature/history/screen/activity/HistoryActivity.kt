package app.n_zik.android.feature.history.screen.activity

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import android.content.Context
import app.n_zik.android.R
import app.n_zik.android.data.database.ext.EventWithSong
import app.n_zik.android.data.database.ext.HistoryAdditionWithSong
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.rewind.data.RewindPlaylists.portablePlaylistName
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.streaming.isExplicitPlaybackTitle
import app.n_zik.android.core.media.historySourceType

internal data class PlayOrigin(val page: String?, val section: String?)

internal data class HistoryActivity(
    val key: String,
    val day: LocalDate,
    val sourceType: String?,
    val sourceId: String?,
    val sourceTitle: String?,
    val sourceThumbnail: String?,
    val added: Boolean,
    val timestamp: Long,
    val songs: List<Song>,
    val origins: Map<String, PlayOrigin> = emptyMap(),
)

internal fun HistoryActivity.displaySourceTitle(context: Context, title: String? = sourceTitle): String? {
    val name = title?.let(::cleanPrefix)?.takeIf(String::isNotBlank) ?: return null
    if (sourceType != "playlist" || !RewindPlaylists.isReservedName(name)) return name
    val normalized = name.trim().lowercase()
    if (!RewindPlaylists.isAlltime(normalized)) {
        val period = normalized.substringAfter(':')
        val digits = if (RewindPlaylists.isMonthly(normalized)) 6 else 4
        if (period.length != digits || period.any { it !in '0'..'9' }) return context.getString(R.string.rewind_title)
    }
    return context.portablePlaylistName(normalized)
}

/** Each context appears once per local day and action. Never infer a playlist from membership. */
internal fun historyActivities(
    events: List<EventWithSong>,
    additions: List<HistoryAdditionWithSong>,
    zone: ZoneId = ZoneId.systemDefault(),
    parental: Boolean = false,
): List<HistoryActivity> {
    val entries = buildList<HistoryActivity> {
        fun append(song: Song, time: Long, rawType: String?, id: String?, title: String?, cover: String?, added: Boolean, origin: PlayOrigin? = null) {
            if (parental && (song.title.isExplicitPlaybackTitle() || title?.isExplicitPlaybackTitle() == true)) return
            val type = rawType?.historySourceType()
            val day = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
            val source = when {
                type == "favorites" -> type
                !type.isNullOrBlank() && !id.isNullOrBlank() -> "$type:$id"
                else -> "song:${song.id}"
            }
            add(HistoryActivity("$day:$added:$source", day, type, id, title, cover, added, time, listOf(song),
                if (origin == null) emptyMap() else mapOf(song.id to origin)))
        }
        events.forEach { row ->
            with(row.event) {
                append(row.song, timestamp, sourceType, sourceId, sourceTitle, sourceThumbnail, false, PlayOrigin(sourcePage, sourceSection))
            }
        }
        additions.forEach { row ->
            with(row.addition) {
                append(row.song, timestamp, sourceType, sourceId, sourceTitle, sourceThumbnail, true)
            }
        }
    }
    return entries.sortedByDescending { it.timestamp }.groupBy { it.key }.values.map { group ->
        val distinct = group.distinctBy { it.songs.first().id }
        group.first().copy(
            songs = distinct.map { it.songs.first() },
            origins = distinct.flatMap { it.origins.entries }.associate { it.key to it.value },
        )
    }
}
