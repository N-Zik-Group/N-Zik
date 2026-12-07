package app.n_zik.android.components.dialog.song

import java.io.ByteArrayOutputStream
import java.io.InputStream
import app.n_zik.android.components.player.lyrics.LyricsFileCodec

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
