package app.n_zik.android.feature.library.songs.dialog.lyrics

import java.io.File
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.launch
import app.n_zik.android.feature.player.components.lyrics.fetching.LyricsFileCodec
import app.n_zik.android.core.coroutines.NzikDispatchers

private const val EXPORT_STAGING_FOLDER = "lyricsfile-export"
private const val MAX_STAGED_EXPORTS = 16
private const val MAX_STAGING_AGE_MS = 24 * 60 * 60 * 1000L
private val stagingNamePattern = Regex("lyrics-[a-f0-9-]{36}\\.yaml")
private val exportStagingLock = Any()

internal fun stagedExportFile(context: Context, fileName: String): File {
    require(stagingNamePattern.matches(fileName))
    return File(File(context.cacheDir, EXPORT_STAGING_FOLDER), fileName)
}

internal fun stageExport(file: File, contents: ByteArray) {
    val directory = checkNotNull(file.parentFile)
    synchronized(exportStagingLock) {
        check(directory.isDirectory || directory.mkdirs())
        val cutoff = System.currentTimeMillis() - MAX_STAGING_AGE_MS
        val oldFiles = directory.listFiles().orEmpty().filter { stagingNamePattern.matches(it.name) }
        val remaining = oldFiles.count { it.lastModified() >= cutoff || !it.delete() }
        check(remaining < MAX_STAGED_EXPORTS)
        file.writeBytes(contents)
    }
}

internal fun deleteStagedExport(context: Context, fileName: String?) {
    if (fileName == null || !stagingNamePattern.matches(fileName)) return
    val appContext = context.applicationContext
    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
        stagedExportFile(appContext, fileName).delete()
    }
}

internal fun writeStagedLyricsDocument(context: Context, uri: Uri, stagedName: String) {
    val stagedFile = stagedExportFile(context, stagedName)
    check(stagedFile.isFile && stagedFile.length() in 1L..LyricsFileCodec.MAX_FILE_BYTES.toLong())
    stagedFile.inputStream().use { input ->
        checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))
            .use { output -> input.copyTo(output) }
    }
}
