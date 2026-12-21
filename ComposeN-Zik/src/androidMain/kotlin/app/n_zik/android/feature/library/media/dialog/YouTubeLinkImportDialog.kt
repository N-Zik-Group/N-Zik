package app.n_zik.android.feature.library.media.dialog

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.core.net.toUri
import kotlinx.coroutines.launch
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.design.dialog.common.input.InputDialog
import app.n_zik.android.design.dialog.common.presence.LocalDialogInput
import app.n_zik.android.design.dialog.common.presence.dialogInputEnabled
import app.n_zik.android.design.glass.controls.GlassTextField as TextField
import app.n_zik.android.feature.library.playlists.components.PlaylistLinkImportResult
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.helpers.ui.semiBold

/** Keeps a submitted link available until the import succeeds. */
@Composable
internal fun YouTubeLinkImportDialog(
    onImport: suspend (playlistId: String) -> PlaylistLinkImportResult,
    onDismiss: () -> Unit,
    onImported: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var youTubeUrl by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<Int?>(null) }
    var importing by remember { mutableStateOf(false) }

    fun dismiss() {
        if (!importing) onDismiss()
    }

    fun canSubmit() = !importing && youTubeUrl.isNotBlank()

    fun submit() {
        if (!canSubmit()) return
        val playlistId = extractYouTubePlaylistId(youTubeUrl)
        if (playlistId == null) {
            error = R.string.common_validation_invalid_input
            return
        }
        importing = true
        error = null
        scope.launch {
            try {
                val result = onImport(playlistId)
                error = result.error
                if (result == PlaylistLinkImportResult.Imported) {
                    onImported()
                    Toaster.done()
                    onDismiss()
                }
            } finally {
                importing = false
            }
        }
    }

    DialogFrame(
        onDismiss = ::dismiss,
        title = stringResource(R.string.playlist_import_youtube_link),
        footer = {
            ButtonRow(
                buttons = listOf(
                    DialogButton(
                        text = stringResource(R.string.common_action_cancel),
                        onClick = ::dismiss,
                        danger = true,
                        enabled = !importing
                    ),
                    DialogButton(
                        text = stringResource(if (importing) R.string.common_loading_message else R.string.common_action_import),
                        onClick = ::submit,
                        primary = true,
                        enabled = canSubmit()
                    )
                )
            )
        }
    ) {
        val presentation = LocalDialogInput.current
        TextField(
            enabled = dialogInputEnabled && !importing,
            value = youTubeUrl,
            onValueChange = {
                youTubeUrl = it
                error = null
            },
            isError = error != null,
            placeholder = {
                BasicText(
                    stringResource(R.string.playlist_import_youtube_link_hint),
                    style = typography().xs.semiBold.copy(color = colorPalette().textDisabled),
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                if (presentation?.interactive != false) submit()
            }),
            colors = InputDialog.defaultTextFieldColors(),
            modifier = Modifier.fillMaxWidth()
        )
        error?.let { message ->
            BasicText(
                stringResource(message),
                style = typography().xs.copy(color = colorPalette().red),
            )
        }
    }
}

internal fun extractYouTubePlaylistId(url: String): String? {
    val prefixes = listOf(
        "https://www.youtube.com/playlist?",
        "https://youtube.com/playlist?",
        "https://music.youtube.com/playlist?",
        "https://m.youtube.com/playlist?"
    )
    val trimmedUrl = url.trim()
    if (prefixes.none { trimmedUrl.startsWith(it, ignoreCase = true) }) return null
    return trimmedUrl.toUri().getQueryParameter("list")?.takeIf { it.matches(Regex("[A-Za-z0-9_-]+")) }
}
