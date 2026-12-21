package app.n_zik.android.feature.settings.components.appearance.preview.archive

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal fun writeThemeArchive(output: OutputStream, files: Map<String, ByteArray>) {
    ZipOutputStream(output).use { zip ->
        files.forEach { (path, bytes) ->
            zip.putNextEntry(ZipEntry(path))
            zip.write(bytes)
            zip.closeEntry()
        }
    }
}
