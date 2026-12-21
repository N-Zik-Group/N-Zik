package app.n_zik.android.feature.library.playlists.dialog

import android.content.Context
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
import app.n_zik.android.design.dialog.common.cover.CoverEditTarget
import app.n_zik.android.design.dialog.common.cover.StagedCoverDialog
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.feature.library.playlists.actions.savePlaylistThumbnail

class ChangePlaylistCoverDialog private constructor(
    activeState: MutableState<Boolean>,
    valueState: MutableState<TextFieldValue>,
    context: Context,
    scope: CoroutineScope,
    getPlaylistId: () -> Long?,
    getThumbnail: () -> String?,
    setThumbnail: (String) -> Unit,
    owner: ProfileStorageIdentity?,
) : StagedCoverDialog(
    activeState, valueState, context, scope,
    getTarget = { getPlaylistId()?.let { CoverEditTarget(it.toString(), getThumbnail()) } },
    savesOwnedArtwork = true,
    applyDraft = { target, uri, isCurrent ->
        val saved = savePlaylistThumbnail(context, uri, "playlist_${target.id}", owner, isCurrent)
        if (saved != null && isCurrent()) {
            setThumbnail(saved.toString())
            true
        } else {
            false
        }
    },
) {
    companion object {
        @Composable
        operator fun invoke(
            getPlaylistId: () -> Long?,
            getThumbnail: () -> String?,
            setThumbnail: (String) -> Unit,
        ): ChangePlaylistCoverDialog {
            val currentId = rememberUpdatedState(getPlaylistId)
            val currentThumbnail = rememberUpdatedState(getThumbnail)
            val currentSetThumbnail = rememberUpdatedState(setThumbnail)
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val dialog = remember(context, scope) {
                ChangePlaylistCoverDialog(
                    mutableStateOf(false), mutableStateOf(TextFieldValue()), context, scope,
                    { currentId.value() }, { currentThumbnail.value() }, { currentSetThumbnail.value(it) },
                    boundProcessStorageIdentity() ?: ProfileWorkOwner.capture(context),
                )
            }
            DisposableEffect(dialog) { onDispose { dialog.hideDialog() } }
            return dialog
        }
    }
}
