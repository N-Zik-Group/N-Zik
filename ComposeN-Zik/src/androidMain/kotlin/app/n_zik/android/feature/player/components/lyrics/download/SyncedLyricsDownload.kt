package app.n_zik.android.feature.player.components.lyrics.download

import kotlinx.coroutines.flow.first
import app.n_zik.android.feature.player.components.lyrics.fetching.LyricsFetchWorker
import app.n_zik.android.feature.player.components.lyrics.fetching.LyricsPreloadInterrupted
import app.n_zik.android.feature.lyrics.options.LyricsProvider
import app.n_zik.android.data.database.Database
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.lyricsTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.models.Lyrics
import app.n_zik.android.models.Song
import app.n_zik.android.core.formatting.durationTextToMillis

/** Preloads the active profile's preferred lyrics without replacing an existing edit. */
internal suspend fun downloadSyncedLyrics(song: Song, eligible: () -> Boolean) {
    val prefs = appContext().preferences
    val mode = prefs.getEnum(lyricsTypeKey, LyricsType.Auto)
    val providers = LyricsProvider.decode(mode, prefs.getString(LyricsProvider.preferenceKey(mode), "").orEmpty())
    val cached = Database.lyricsTable.findAllBySongId(song.id).first()
        .filter { it.isEdited || !it.data.isNullOrBlank() }.mapTo(mutableSetOf()) { it.type }
    val lyrics = LyricsFetchWorker().preload(
        mode, providers, song.id, song.cleanArtistsText(), song.cleanTitle(),
        durationTextToMillis(song.durationText.orEmpty()), cached, eligible,
    ) ?: return
    Database.transaction {
        val current = lyricsTable.findBySongIdAndType(song.id, lyrics.type).first()
        if (!eligible()) throw LyricsPreloadInterrupted()
        if (current?.data.isNullOrBlank() && current?.isEdited != true) {
            lyricsTable.upsert(Lyrics(song.id, lyrics.type, lyrics.data, lastFetchedAt = System.currentTimeMillis()))
        }
    }
}
