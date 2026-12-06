package app.n_zik.android.utils

import kotlin.time.Duration.Companion.milliseconds

import kotlinx.coroutines.flow.first

import app.n_zik.android.core.database.Database
import app.n_zik.android.enums.lyrics.LyricsType
import app.n_zik.android.models.Lyrics
import app.n_zik.android.models.Song
import app.n_zik.kugou.KuGou
import app.n_zik.lrclib.LrcLib

suspend fun downloadSyncedLyrics( song: Song ) {
    val storedLyrics = Database.lyricsTable.findBySongIdAndType( song.id, LyricsType.Synced.name ).first()
    if( storedLyrics?.data != null ) return

    var fetchedLyrics: Lyrics? = null
    LrcLib.lyrics(
        artist = song.cleanArtistsText(),
        title = song.cleanTitle(),
        duration = durationTextToMillis( song.durationText.orEmpty() ).milliseconds
    )?.onSuccess {
        fetchedLyrics = Lyrics(
            songId = song.id,
            type = LyricsType.Synced.name,
            data = it?.text.orEmpty()
        )
    }?.onFailure {
        // Try out different source for lyrics
        KuGou.lyrics(
            artist = song.cleanArtistsText(),
            title = song.cleanTitle(),
            duration = durationTextToMillis( song.durationText.orEmpty() ) / 1000
        )?.onSuccess {
            fetchedLyrics = Lyrics(
                songId = song.id,
                type = LyricsType.Synced.name,
                data = it?.value.orEmpty()
            )
        }
    }

    val lyrics = fetchedLyrics ?: return
    Database.asyncTransaction {
        lyricsTable.upsert(lyrics)
    }
}
