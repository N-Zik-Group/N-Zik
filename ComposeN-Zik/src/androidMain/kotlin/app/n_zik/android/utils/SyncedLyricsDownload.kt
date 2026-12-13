package app.n_zik.android.utils

import kotlinx.coroutines.flow.first

import app.n_zik.android.appContext
import app.n_zik.android.components.player.lyrics.LyricsFetchWorker
import app.n_zik.android.components.player.lyrics.LyricsProvider
import app.n_zik.android.core.database.Database
import app.n_zik.android.enums.lyrics.LyricsType
import app.n_zik.android.models.Lyrics
import app.n_zik.android.models.Song

/** Preloads the active profile's preferred lyrics without replacing an existing edit. */
suspend fun downloadSyncedLyrics(song: Song) {
    val prefs = appContext().preferences
    val mode = prefs.getEnum(lyricsTypeKey, LyricsType.Auto)
    val providers = LyricsProvider.decode(mode, prefs.getString(LyricsProvider.preferenceKey(mode), "").orEmpty())
    val cached = Database.lyricsTable.findAllBySongId(song.id).first()
        .filter { it.isEdited || !it.data.isNullOrBlank() }.mapTo(mutableSetOf()) { it.type }
    val lyrics = LyricsFetchWorker().preload(
        mode, providers, song.id, song.cleanArtistsText(), song.cleanTitle(),
        durationTextToMillis(song.durationText.orEmpty()), cached,
    ) ?: return
    Database.transaction {
        val current = lyricsTable.findBySongIdAndType(song.id, lyrics.type).first()
        if (current?.data.isNullOrBlank() && current?.isEdited != true) {
            lyricsTable.upsert(Lyrics(song.id, lyrics.type, lyrics.data, lastFetchedAt = System.currentTimeMillis()))
        }
    }
}
