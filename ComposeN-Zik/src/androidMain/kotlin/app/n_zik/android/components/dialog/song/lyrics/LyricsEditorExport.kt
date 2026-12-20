package app.n_zik.android.components.dialog.song.lyrics

import app.n_zik.android.components.player.lyrics.fetching.LyricsFileCodec
import app.n_zik.android.models.Lyrics

internal fun encodeLyricsEditorExport(row: Lyrics, title: String?, artist: String?): ByteArray {
    val encoded = LyricsFileCodec.encode(row, title, artist).encodeToByteArray()
    require(encoded.size <= LyricsFileCodec.MAX_FILE_BYTES)
    return encoded
}

private val invalidFilenameCharacters = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

internal fun lyricsEditorExportFileName(title: String?): String {
    val baseName = title.orEmpty().replace(invalidFilenameCharacters, "_")
        .take(100).trim(' ', '.').ifBlank { "lyrics" }
    return "$baseName.lyricsfile.yaml"
}
