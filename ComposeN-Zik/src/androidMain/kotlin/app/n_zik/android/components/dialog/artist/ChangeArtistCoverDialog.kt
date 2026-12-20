package app.n_zik.android.components.dialog.artist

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
import app.n_zik.android.models.Artist

class ChangeArtistCoverDialog private constructor(
    activeState: MutableState<Boolean>,
    valueState: MutableState<TextFieldValue>,
    context: Context,
    scope: CoroutineScope,
    getArtist: () -> Artist?,
) : StagedCoverDialog(
    activeState, valueState, context, scope,
    getTarget = {
        getArtist()?.let { item ->
            CoverEditTarget(item.id, item.thumbnailUrl) { url ->
                artistTable.insertIgnore(item)
                artistTable.updateCover(item.id, url)
            }
        }
    },
    save = { context, uri, _, directory, name -> saveCoverArt(context, uri, directory, name) }
) {
    companion object {
        @Composable
        operator fun invoke(getArtist: () -> Artist?): ChangeArtistCoverDialog {
            val current = rememberUpdatedState(getArtist)
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val dialog = remember(context, scope) {
                ChangeArtistCoverDialog(mutableStateOf(false), mutableStateOf(TextFieldValue()), context, scope) { current.value() }
            }
            DisposableEffect(dialog) { onDispose { dialog.hideDialog() } }
            return dialog
        }

        /** Saves only after confirmation; a failed decode keeps the existing cover. */
        internal fun saveCoverArt(context: Context, uri: Uri, dirPath: String, fileName: String): Uri? {
            return saveOwnedImage(context, uri, dirPath, fileName)
        }
    }
}
