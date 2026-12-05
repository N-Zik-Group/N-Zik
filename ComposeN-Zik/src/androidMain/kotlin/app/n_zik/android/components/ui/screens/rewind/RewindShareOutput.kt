package app.n_zik.android.components.ui.screens.rewind

import java.io.File
import java.io.IOException

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.utils.coroutines.NzikDispatchers

/** Grants the share target read access to a PNG through the app's FileProvider. */
internal fun shareImageFile(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )
    val share = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(share, context.getString(R.string.rewind_share_slide))
    if (context !is Activity) {
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}

/**
 * Writes one SAF document per page in slide order and removes unfinished output after a write failure.
 * @return The number of pages successfully written, including a partial export.
 */
internal suspend fun exportRewindPagesToFolder(
    context: Context,
    folderUri: Uri,
    files: List<File>
): Int = withContext(NzikDispatchers.DATA) {
    var written = 0
    runCatching {
        val resolver = context.contentResolver
        val treeDocId = DocumentsContract.getTreeDocumentId(folderUri)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(folderUri, treeDocId)
        for (file in files) {
            val docUri = DocumentsContract.createDocument(resolver, parentUri, "image/png", file.name)
                ?: throw IOException("Failed to create document for ${file.name}")
            try {
                resolver.openOutputStream(docUri)
                    ?.use { out -> file.inputStream().use { it.copyTo(out) } }
                    ?: throw IOException("Failed to open output stream for ${file.name}")
            } catch (writeError: Exception) {
                if (writeError is CancellationException) throw writeError
                // The document exists in the user's folder but the write failed: remove it
                // so the partial export leaves no empty or truncated PNG behind
                runCatching { resolver.delete(docUri, null) }
                throw writeError
            }
            written++
            Timber.tag("RewindShare").d("Exported %s (%d bytes)", file.name, file.length())
            file.delete()
        }
    }.onFailure { error ->
        if (error is CancellationException) throw error
        // Partial export: clean up the temp copies that never made it into the folder
        files.drop(written).forEach { runCatching { it.delete() } }
        Timber.tag("RewindShare").e(
            error,
            "Rewind export failed (%d/%d pages written)",
            written,
            files.size
        )
    }
    written
}
