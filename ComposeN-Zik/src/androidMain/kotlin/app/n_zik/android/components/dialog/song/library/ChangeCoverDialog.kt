package app.n_zik.android.components.dialog.song.library

import java.io.File
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.CoroutineScope
import app.n_zik.android.components.dialog.common.cover.CoverEditTarget
import app.n_zik.android.components.dialog.common.cover.StagedCoverDialog
import app.n_zik.android.components.image.saveOwnedImage
import app.n_zik.android.models.Song

class ChangeCoverDialog private constructor(
    activeState: MutableState<Boolean>,
    valueState: MutableState<TextFieldValue>,
    context: Context,
    scope: CoroutineScope,
    getSong: () -> Song?,
) : StagedCoverDialog(
    activeState, valueState, context, scope,
    getTarget = {
        getSong()?.let { item ->
            CoverEditTarget(item.id, item.thumbnailUrl) { url ->
                songTable.insertIgnore(item)
                songTable.updateCover(item.id, url)
            }
        }
    },
    save = { context, uri, file, directory, name -> saveCoverArt(context, uri, file, directory, name) }
) {
    companion object {
        @Composable
        operator fun invoke(getSong: () -> Song?): ChangeCoverDialog {
            val current = rememberUpdatedState(getSong)
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val dialog = remember(context, scope) {
                ChangeCoverDialog(mutableStateOf(false), mutableStateOf(TextFieldValue()), context, scope) { current.value() }
            }
            DisposableEffect(dialog) { onDispose { dialog.hideDialog() } }
            return dialog
        }

        /** Saves only after confirmation; a failed decode keeps the existing cover. */
        internal fun saveCoverArt(context: Context, uri: Uri, oldFile: File, dirPath: String, fileName: String): Uri? {
            require(oldFile.canonicalFile == File(File(context.filesDir, dirPath), fileName).canonicalFile)
            return saveOwnedImage(context, uri, dirPath, fileName)
        }
    }
}
