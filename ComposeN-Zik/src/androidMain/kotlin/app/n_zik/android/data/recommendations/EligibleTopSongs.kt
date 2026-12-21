package app.n_zik.android.data.recommendations

import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isUnmatchedImport
import app.n_zik.android.playback.services.streaming.isExplicitPlaybackTitle

internal fun List<Song>.eligibleTopSongs(limit: Int, duration: DurationInMinutes, parentalControl: Boolean): List<Song> =
    asSequence().filter { song ->
        song.title.isNotBlank() && !song.isUnmatchedImport && song.likedAt != -1L &&
            (!parentalControl || !song.title.isExplicitPlaybackTitle()) &&
            (duration == DurationInMinutes.Disabled ||
                song.durationText?.let { durationTextToMillis(it) < duration.asMillis } == true)
    }.take(limit).toList()
