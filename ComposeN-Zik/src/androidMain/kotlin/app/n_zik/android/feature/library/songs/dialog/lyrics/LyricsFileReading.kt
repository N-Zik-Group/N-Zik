package app.n_zik.android.feature.library.songs.dialog.lyrics

import java.io.ByteArrayOutputStream
import java.io.InputStream
import android.content.Context
import android.net.Uri
import app.n_zik.android.feature.player.components.lyrics.fetching.ImportedLyrics
import app.n_zik.android.feature.player.components.lyrics.fetching.LyricsFileCodec

internal fun readBoundedLyricsFile(input: InputStream): String {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        require(count <= LyricsFileCodec.MAX_FILE_BYTES - output.size()) {
            "Lyricsfile exceeds the input limit"
        }
        output.write(buffer, 0, count)
    }
    return output.toByteArray().decodeToString(throwOnInvalidSequence = true)
}

internal fun readLyricsDocument(context: Context, uri: Uri): ImportedLyrics =
    checkNotNull(context.contentResolver.openInputStream(uri)).use {
        LyricsFileCodec.decode(readBoundedLyricsFile(it))
    }
