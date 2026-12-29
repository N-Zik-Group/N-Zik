package app.n_zik.android.feature.library.playlists.menu.online

import java.io.ByteArrayOutputStream
import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.toolbar.Clickable
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.youtube.actions.rememberYouTubeAction
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.glass.controls.GlassTextField
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.design.toggles.NzikCheckbox
import app.n_zik.android.feature.library.media.dialog.extractYouTubePlaylistId
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.commands.YouTubeAction
import app.n_zik.innertube.commands.YouTubePlaylistEditor
import app.n_zik.innertube.commands.forPlaylistEditor

private enum class Edit { Options, Select, Remove, Rename, Describe, Move, Copy, SetCover, RemoveCover, ClearDescription }

internal fun destinationPlaylistId(input: String, sourceId: String): String? {
    val value = input.trim()
    val id = (extractYouTubePlaylistId(value) ?: value).removePrefix("VL")
    return id.takeIf { it.matches(Regex("PL[A-Za-z0-9_-]+")) && it != sourceId.removePrefix("VL") }
}

@Composable
internal fun rememberPlaylistEditor(id: String, ownsSource: () -> Boolean, onEdited: () -> Unit): MenuIcon? {
    val account = rememberYouTubeAction() ?: return null
    if (!id.removePrefix("VL").matches(Regex("PL[A-Za-z0-9_-]+"))) return null
    return key(id, account) {
        var open by remember { mutableStateOf(false) }
        val current by rememberUpdatedState(ownsSource)
        val guarded = remember { account.forPlaylistEditor { current() } }
        DialogPresence(visible = open) {
            PlaylistEditorDialog(guarded, id, guarded::isCurrent, onEdited) { open = false }
        }
        remember {
            object : MenuIcon, Descriptive, Clickable {
                override val iconId = R.drawable.title_edit
                override val messageId = R.string.playlist_youtube_edit
                @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
                override fun onShortClick() {
                    if (current()) open = true
                }
                override fun onLongClick() = Unit
            }
        }
    }
}

private class PlaylistEditorState(
    val account: YouTubeAction,
    val id: String,
    private val scope: CoroutineScope,
    private val current: () -> Boolean,
    private val onEdited: () -> Unit,
    val dismiss: () -> Unit,
) {
    var source by mutableStateOf<YouTubePlaylistEditor?>(null)
    var destination by mutableStateOf<YouTubePlaylistEditor?>(null)
    var edit by mutableStateOf(Edit.Options)
    var input by mutableStateOf("")
    var selection by mutableStateOf(emptySet<Int>())
    var target by mutableStateOf("")
    var selectedCover by mutableStateOf<Uri?>(null)
    var busy by mutableStateOf(false)
    var error by mutableStateOf<Int?>(null)

    fun load(destinationId: String? = null, write: (suspend () -> Unit)? = null) {
        if (busy) return
        busy = true
        val refreshConfirmed = error == R.string.playlist_youtube_changed
        error = null
        scope.launch {
            var confirmed = false
            try {
                executeWrite(write)
                if (!current()) return@launch
                if (write != null) {
                    confirmed = true
                    if (destinationId == null) onEdited()
                }
                reload(destinationId, confirmed || refreshConfirmed)
            } catch (cancelled: CancellationException) {
                currentCoroutineContext().ensureActive()
                dismiss()
            } catch (failure: Exception) {
                Timber.tag("YouTubePlaylist").w("Playlist request failed (%s)", failure.javaClass.simpleName)
                error = editorError(confirmed || refreshConfirmed, write != null)
            } finally {
                busy = false
            }
        }
    }

    private suspend fun executeWrite(write: (suspend () -> Unit)?) {
        withContext(NzikDispatchers.DATA) {
            check(current())
            write?.invoke()
        }
    }

    private suspend fun reload(destinationId: String?, confirmed: Boolean) {
        val fresh = withContext(NzikDispatchers.DATA) {
            YtMusic.openPlaylistEditor(account, destinationId ?: id)
        }
        if (!current()) return
        if (destinationId == null) source = fresh else {
            check(fresh.editable)
            destination = fresh
        }
        if (confirmed) {
            Toaster.done()
            dismiss()
        }
    }

    private fun editorError(changed: Boolean, writing: Boolean) = when {
        changed -> R.string.playlist_youtube_changed
        writing -> R.string.playlist_youtube_edit_error
        else -> R.string.playlist_youtube_read_error
    }

    fun coverPicked(uri: Uri?) {
        if (uri != null && source != null && !busy && error == null) {
            selectedCover = uri
            edit = Edit.SetCover
        }
    }
}

@Composable
private fun PlaylistEditorDialog(
    account: YouTubeAction,
    id: String,
    current: () -> Boolean,
    onEdited: () -> Unit,
    dismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val resolver = LocalContext.current.contentResolver
    val isCurrent by rememberUpdatedState(current)
    val edited by rememberUpdatedState(onEdited)
    val close by rememberUpdatedState(dismiss)
    val editor = remember(scope, account, id) {
        PlaylistEditorState(account, id, scope, { isCurrent() }, { edited() }, { close() })
    }
    LaunchedEffect(editor) { editor.load() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), editor::coverPicked)
    val page = editor.source
    val issue = editor.error
    if (!editor.busy && issue == null && page != null) {
        when (editor.edit) {
            Edit.Select -> return editor.SelectTracks(page)
            Edit.Remove -> return editor.RemoveTracks(page)
            Edit.RemoveCover, Edit.ClearDescription -> return editor.ClearDetails(page)
            else -> Unit
        }
    }
    editor.EditDetails(page, issue, resolver) { picker.launch(arrayOf("image/jpeg", "image/png")) }
}

@Composable
private fun PlaylistEditorState.SelectTracks(page: YouTubePlaylistEditor) {
    DialogFrame(
        title = stringResource(R.string.playlist_youtube_select, selection.size),
        onDismiss = { edit = Edit.Options },
        footer = {
            ButtonRow(buildList {
                add(DialogButton(stringResource(R.string.common_action_back), { edit = Edit.Options }))
                if (page.canMove && selection.size < page.titles.size) {
                    add(DialogButton(stringResource(R.string.playlist_youtube_move_group), {
                        target = ""
                        edit = Edit.Move
                    }, enabled = selection.isNotEmpty()))
                }
                add(DialogButton(stringResource(R.string.playlist_youtube_copy_group), {
                    input = ""
                    edit = Edit.Copy
                }, enabled = selection.isNotEmpty()))
                if (page.editable) add(DialogButton(stringResource(R.string.common_action_remove),
                    { edit = Edit.Remove }, danger = true, enabled = selection.isNotEmpty()))
            })
        },
    ) {
        EditorText(page.title)
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            itemsIndexed(page.titles, key = { index, _ -> index }, contentType = { _, _ -> "track" }) { index, title ->
                val checked = index in selection
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                        value = checked,
                        interactionSource = null,
                        indication = shapedPressIndication(uiRoundnessShape()),
                        role = Role.Checkbox,
                    ) {
                        selection = if (it) selection + index else selection - index
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NzikCheckbox(checked, onCheckedChange = null)
                    EditorText(stringResource(R.string.playlist_youtube_row, index + 1, title))
                }
            }
        }
    }
}

@Composable
private fun PlaylistEditorState.RemoveTracks(page: YouTubePlaylistEditor) {
    ConfirmationDialog(
        title = stringResource(R.string.playlist_youtube_edit),
        text = stringResource(R.string.playlist_youtube_remove_group, selection.size, page.title, account.channel),
        confirmText = stringResource(R.string.common_action_remove),
        onDismiss = { edit = Edit.Select },
        dismissOnConfirm = false,
        onConfirm = { load(write = { page.remove(selection) }) },
    )
}

@Composable
private fun PlaylistEditorState.ClearDetails(page: YouTubePlaylistEditor) {
    val cover = edit == Edit.RemoveCover
    ConfirmationDialog(
        text = stringResource(
            if (cover) R.string.playlist_youtube_cover_confirm else R.string.playlist_youtube_description_confirm,
            page.title, account.channel,
        ),
        title = stringResource(R.string.playlist_youtube_edit),
        confirmText = stringResource(R.string.common_action_remove),
        onDismiss = { edit = Edit.Options },
        dismissOnConfirm = false,
        onConfirm = { load(write = { if (cover) page.removeCover() else page.describe("") }) },
    )
}

@Composable
private fun PlaylistEditorState.EditDetails(
    page: YouTubePlaylistEditor?,
    issue: Int?,
    resolver: ContentResolver,
    chooseCover: () -> Unit,
) {
    DefaultDialog(
        title = stringResource(R.string.playlist_youtube_edit),
        onDismiss = dismiss,
        footer = { EditorBackButton(issue) },
    ) {
        EditorText(account.channel)
        page?.let { EditorText(it.title) }
        when {
            issue != null -> EditorFailure(issue)
            busy || page == null -> EditorText(stringResource(R.string.common_loading_message))
            edit == Edit.Options -> EditorOptions(page, chooseCover)
            edit == Edit.SetCover -> SetCover(page, resolver)
            edit == Edit.Copy -> CopyTracks(page)
            edit == Edit.Move -> MoveTracks(page)
            else -> EditTextDetails(page)
        }
    }
}

@Composable
private fun PlaylistEditorState.EditorBackButton(issue: Int?) {
    val back = edit != Edit.Options && !busy
    EditorButton(if (back) R.string.common_action_back else R.string.common_action_close) {
        if (!back || issue == R.string.playlist_youtube_changed) dismiss() else {
            edit = if (selection.isEmpty()) Edit.Options else Edit.Select
            destination = null
            if (issue == R.string.playlist_youtube_read_error) error = null
        }
    }
}

@Composable
private fun PlaylistEditorState.EditorFailure(issue: Int) {
    EditorText(stringResource(issue))
    EditorButton(R.string.playlist_youtube_refresh) {
        val copyId = destination?.id.takeIf { issue == R.string.playlist_youtube_changed }
        selection = emptySet()
        destination = null
        edit = Edit.Options
        load(copyId)
    }
}

@Composable
private fun PlaylistEditorState.EditorOptions(page: YouTubePlaylistEditor, chooseCover: () -> Unit) {
    if (page.editable) {
        EditorButton(R.string.playlist_action_rename) {
            input = page.title
            edit = Edit.Rename
        }
        EditorButton(R.string.playlist_youtube_description) {
            input = page.description
            edit = Edit.Describe
        }
        EditorButton(R.string.playlist_youtube_cover, click = chooseCover)
        EditorButton(R.string.playlist_youtube_cover_remove) { edit = Edit.RemoveCover }
    }
    if (page.canSelect) EditorButton(R.string.playlist_youtube_select_tracks) {
        selection = emptySet()
        edit = Edit.Select
    }
    EditorButton(R.string.playlist_youtube_copy) {
        selection = emptySet()
        input = ""
        edit = Edit.Copy
    }
}

@Composable
private fun PlaylistEditorState.SetCover(page: YouTubePlaylistEditor, resolver: ContentResolver) {
    val uri = selectedCover
    EditorText(stringResource(R.string.playlist_youtube_cover_apply, page.title, account.channel))
    EditorButton(R.string.common_action_save, uri != null) {
        if (uri != null) load(write = { page.setCover(readSelectedCover(resolver, uri)) })
    }
}

@Composable
private fun PlaylistEditorState.CopyTracks(page: YouTubePlaylistEditor) {
    val dest = destination
    if (dest == null) {
        EditorField(input, stringResource(R.string.playlist_youtube_destination)) { input = it }
        val candidate = destinationPlaylistId(input, id)
        EditorButton(R.string.playlist_youtube_check, candidate != null) { candidate?.let { load(it) } }
    } else {
        val partial = selection.isNotEmpty()
        val fits = dest.fitsCopy(if (partial) selection.size else page.titles.size)
        val confirmation = if (partial) {
            stringResource(R.string.playlist_youtube_copy_selection, selection.size, page.title, dest.title, account.channel)
        } else {
            stringResource(R.string.playlist_youtube_copy_confirm, page.title, dest.title, dest.titles.size, account.channel)
        }
        EditorText(confirmation)
        if (!fits) EditorText(stringResource(R.string.playlist_youtube_song_limit_message))
        EditorButton(R.string.common_action_confirm, fits) {
            load(dest.id) { if (partial) dest.copyFrom(page, selection) else dest.addFrom(page) }
        }
    }
}

@Composable
private fun PlaylistEditorState.MoveTracks(page: YouTubePlaylistEditor) {
    val size = page.titles.size - selection.size + 1
    val destinationIndex = playlistMoveIndex(target, size, selection)
    EditorText(stringResource(R.string.playlist_youtube_select, selection.size))
    EditorField(target, stringResource(R.string.playlist_youtube_to, size), number = true) { target = it }
    EditorButton(R.string.common_action_save, destinationIndex != null) {
        if (destinationIndex != null) load(write = { page.move(selection, destinationIndex) })
    }
}

@Composable
private fun PlaylistEditorState.EditTextDetails(page: YouTubePlaylistEditor) {
    val rename = edit == Edit.Rename
    val label = if (rename) R.string.playlist_action_rename else R.string.playlist_youtube_description
    val text = input.trim()
    val valid = if (rename) text.length in 1..100 && text != page.title
        else text.length <= 5000 && text != page.description
    EditorField(input, stringResource(label), multiline = !rename) { input = it }
    EditorButton(R.string.common_action_save, valid) {
        if (!rename && text.isEmpty()) edit = Edit.ClearDescription
        else load(write = { if (rename) page.rename(text) else page.describe(text) })
    }
}

@Composable
private fun EditorField(
    value: String,
    label: String,
    number: Boolean = false,
    multiline: Boolean = false,
    changed: (String) -> Unit,
) {
    GlassTextField(
        value = value,
        onValueChange = changed,
        modifier = Modifier.fillMaxWidth(),
        singleLine = !multiline,
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
    )
}

@Composable
private fun EditorText(value: String) {
    BasicText(value, style = typography().s.copy(color = colorPalette().text))
}

@Composable
private fun EditorButton(label: Int, enabled: Boolean = true, click: () -> Unit) {
    ButtonRow(listOf(DialogButton(stringResource(label), click, enabled = enabled, wrapLabel = true)))
}

private fun readSelectedCover(resolver: ContentResolver, uri: Uri): ByteArray {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    val bytes = requireNotNull(resolver.openInputStream(uri)).use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(count > 0 && output.size() + count <= YouTubePlaylistEditor.MAX_COVER_BYTES)
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outMimeType in setOf("image/jpeg", "image/png"))
    return bytes
}

/** Convert the one-based input to a move index and skip an already contiguous selection. */
internal fun playlistMoveIndex(input: String, positions: Int, selection: Set<Int>): Int? {
    val target = input.toIntOrNull()?.takeIf { it in 1..positions } ?: return null
    val index = target - 1
    val range = index until index + selection.size
    return index.takeUnless { selection.all { position -> position in range } }
}
