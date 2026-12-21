package app.n_zik.android.feature.backup.exporting.dialog

import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.lyrics
import app.n_zik.kugou.KuGou
import app.n_zik.lrclib.LrcLib
import app.n_zik.android.betterlyrics.BetterLyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import timber.log.Timber

import app.n_zik.android.feature.player.components.lyrics.karaoke.KaraokeLine
import app.n_zik.android.feature.player.components.lyrics.fetching.LyricsFileCodec
import app.n_zik.android.feature.player.components.lyrics.karaoke.parseKaraokeLrc
import app.n_zik.android.feature.player.components.lyrics.rendering.parseSyncedSentences
import app.n_zik.android.data.database.Database
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.models.Lyrics
import app.n_zik.android.models.Song

private fun hasInternalTimedLineTag(text: String): Boolean = text.lineSequence().any { line ->
    val timestampEnd = line.indexOf(']')
    if (!line.startsWith('[') || timestampEnd < 2) {
        false
    } else {
        val content = line.substring(timestampEnd + 1).trimStart()
        content.startsWith("{lyricsfile-line:") || content.startsWith("{agent:") || content.startsWith("{bg}")
    }
}

internal suspend fun writeLyricsSidecar(
    resolver: ContentResolver,
    parentUri: Uri,
    baseName: String,
    song: Song,
    choice: CachedLyricsExport,
) {
    if (choice == CachedLyricsExport.None) return
    val isLyricsfile = choice == CachedLyricsExport.Lyricsfile
    val text = if (isLyricsfile) {
        getSavedLyricsfile(song)
    } else {
        val type = checkNotNull(choice.legacyType)
        loadExportLyricsText(song, type.name)?.let { formatLrcSidecar(type, it) }
    } ?: return

    currentCoroutineContext().ensureActive()
    val extension = if (isLyricsfile) "lyricsfile.yaml" else "lrc"
    val mimeType = if (isLyricsfile) "application/yaml" else "application/octet-stream"
    val uri = checkNotNull(DocumentsContract.createDocument(resolver, parentUri, mimeType, "$baseName.$extension"))
    try {
        checkNotNull(resolver.openOutputStream(uri, "wt")).use { output ->
            output.write(text.toByteArray(Charsets.UTF_8))
        }
    } catch (failure: Exception) {
        try {
            DocumentsContract.deleteDocument(resolver, uri)
        } catch (cleanupFailure: Exception) {
            Timber.tag("ExportCache").w("Could not remove incomplete lyrics sidecar (%s)", cleanupFailure.javaClass.simpleName)
        }
        throw failure
    }
}

/** Uses saved lyrics only, following Auto's format preference. */
private suspend fun getSavedLyricsfile(song: Song): String? {
    val saved = Database.lyricsTable.findAllBySongId(song.id).first()
    for (type in listOf(LyricsType.Karaoke, LyricsType.Synced, LyricsType.Unsynced)) {
        val row = saved.firstOrNull { it.type == type.name && !it.data.isNullOrBlank() } ?: continue
        try {
            return LyricsFileCodec.encode(row, song.cleanTitle(), song.cleanArtistsText())
        } catch (failure: IllegalArgumentException) {
            Timber.tag("ExportCache").w("Could not encode saved %s lyrics", type.name)
        }
    }
    return null
}

/** Existing standard LRC is copied as-is. Internal timings use portable Enhanced LRC tags. */
internal fun formatLrcSidecar(type: LyricsType, text: String): String? = when (type) {
    LyricsType.Synced -> if (hasInternalTimedLineTag(text)) {
        parseSyncedSentences(text, preserveText = true).drop(1)
            .joinToString("\n") { "[${lrcTimestamp(it.timeMs)}]${it.text}" }
            .ifBlank { null }
    } else {
        text.ifBlank { null }
    }
    LyricsType.Karaoke -> {
        val lines = parseKaraokeLrc(text, preserveText = true)
        if (hasInternalTimedLineTag(text) || lines.any { it.words.isNotEmpty() }) {
            lines.joinToString("\n") { line ->
                "[${lrcTimestamp(line.timeMs)}]${enhancedLrcText(line)}"
            }.ifBlank { null }
        } else {
            text.ifBlank { null }
        }
    }
    LyricsType.Unsynced -> text.ifBlank { null }
    LyricsType.Auto -> null
}

private fun enhancedLrcText(line: KaraokeLine): String {
    if (line.words.isEmpty()) return line.text
    var offset = 0
    val wordStarts = line.words.map { word ->
        val index = line.text.indexOf(word.text, startIndex = offset)
        if (index < 0) return line.text
        offset = index + word.text.length
        index
    }
    return buildString {
        append(line.text.substring(0, wordStarts.first()))
        for ((index, word) in line.words.withIndex()) {
            val start = wordStarts[index]
            val end = wordStarts.getOrElse(index + 1) { line.text.length }
            append('<').append(lrcTimestamp(word.startMs)).append('>')
            append(line.text.substring(start, end))
        }
        val lastWord = line.words.last()
        val endTime = if (lastWord.hasExplicitEnd) lastWord.endMs else line.endMs
        endTime?.takeIf { it >= lastWord.startMs }?.let {
            append('<').append(lrcTimestamp(it)).append('>')
        }
    }
}

private fun lrcTimestamp(timeMs: Long): String {
    val nonnegativeTime = timeMs.coerceAtLeast(0)
    return String.format(
        Locale.ROOT, "%02d:%02d.%03d", nonnegativeTime / 60_000,
        nonnegativeTime / 1000 % 60, nonnegativeTime % 1000
    )
}

private fun <T> Result<T>.lyricsResultOrNull(): T? = getOrElse { failure ->
    if (failure is CancellationException) throw failure
    null
}

internal suspend fun loadExportLyricsText(song: Song, type: String): String? {
    try {
        val matching = Database.lyricsTable.findBySongIdAndType(song.id, type).first()
        if (matching != null && (matching.data != null || matching.isEdited)) return matching.data
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Timber.tag("ExportCache").w("Could not read saved lyrics (%s)", failure.javaClass.simpleName)
    }

    val artist = song.cleanArtistsText()
    val title = song.cleanTitle()
    val durationMs = song.durationText?.let {
        val parts = it.split(":")
        if (parts.size == 2) (parts[0].toLongOrNull() ?: 0) * 60_000 + (parts[1].toLongOrNull() ?: 0) * 1000 else 0L
    } ?: 0L
    val durationSec = (durationMs / 1000).toInt()
    val data = try {
        when (type) {
            LyricsType.Karaoke.name -> {
                val blResult = runCatching { BetterLyrics.getLyrics(title, artist, durationSec) }.lyricsResultOrNull()
                val blText = blResult?.lyricsResultOrNull()
                val hasKaraoke = blText?.lines()?.any {
                    it.trim().startsWith("<") && it.contains(":") && it.contains(">")
                } == true
                Timber.tag("ExportCache").i("getLyricsText: BetterLyrics karaoke=$hasKaraoke")
                if (hasKaraoke) blText else null
            }
            LyricsType.Synced.name -> {
                val blResult = runCatching { BetterLyrics.getLyrics(title, artist, durationSec) }.lyricsResultOrNull()
                val blText = blResult?.lyricsResultOrNull()
                val hasKaraoke = blText?.lines()?.any {
                    it.trim().startsWith("<") && it.contains(":") && it.contains(">")
                } == true
                if (!hasKaraoke && blText != null) {
                    Timber.tag("ExportCache").i("getLyricsText: BetterLyrics synced")
                    blText
                } else {
                    val lrcResult = runCatching { LrcLib.lyrics(artist, title, durationMs.milliseconds) }.lyricsResultOrNull()
                    val lrcText = lrcResult?.lyricsResultOrNull()?.text
                    if (lrcText != null) {
                        Timber.tag("ExportCache").i("getLyricsText: LrcLib synced")
                        lrcText
                    } else {
                        Timber.tag("ExportCache").i("getLyricsText: trying KuGou synced")
                        KuGou.lyrics(artist, title, durationSec.toLong())?.lyricsResultOrNull()?.value
                    }
                }
            }
            LyricsType.Unsynced.name -> {
                val lrcResult = runCatching { LrcLib.lyricsUnsynced(artist, title, durationMs.milliseconds) }.lyricsResultOrNull()
                val plainText = lrcResult?.lyricsResultOrNull()?.let { lyrics -> lyrics.plainText.ifBlank { lyrics.text } }
                if (!plainText.isNullOrBlank()) {
                    Timber.tag("ExportCache").i("getLyricsText: LrcLib unsynced OK")
                    plainText
                } else {
                    Timber.tag("ExportCache").i("getLyricsText: trying Innertube unsynced")
                    val ytResult = runCatching { Innertube.lyrics(videoId = song.id) }.lyricsResultOrNull()
                    ytResult?.lyricsResultOrNull()
                }
            }
            else -> null
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Timber.tag("ExportCache").w("Lyrics request failed (%s)", failure.javaClass.simpleName)
        null
    }

    if (data.isNullOrBlank()) return null
    var exportText: String? = data
    try {
        Database.transaction {
            val stored = lyricsTable.findBySongIdAndType(song.id, type).first()
            if (stored?.isEdited == true || !stored?.data.isNullOrBlank()) {
                exportText = stored?.data
            } else {
                lyricsTable.upsert(Lyrics(song.id, type, data, lastFetchedAt = System.currentTimeMillis()))
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Timber.tag("ExportCache").w("Could not store fetched lyrics (%s)", failure.javaClass.simpleName)
    }
    return exportText?.ifBlank { null }
}
