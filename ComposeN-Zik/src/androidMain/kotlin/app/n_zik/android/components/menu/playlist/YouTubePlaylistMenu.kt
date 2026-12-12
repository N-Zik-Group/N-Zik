package app.n_zik.android.components.menu.playlist

import java.io.ByteArrayOutputStream

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.dialog.common.ButtonRow
import app.n_zik.android.components.dialog.common.ConfirmationDialog
import app.n_zik.android.components.dialog.common.DefaultDialog
import app.n_zik.android.components.dialog.common.DialogButton
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.dialog.media.extractYouTubePlaylistId
import app.n_zik.android.components.glass.GlassTextField
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.core.youtube.rememberYouTubeAction
import app.n_zik.android.typography
import app.n_zik.android.ui.components.tab.toolbar.Clickable
import app.n_zik.android.ui.components.tab.toolbar.Descriptive
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.innertube.YouTubeAction
import app.n_zik.innertube.YouTubePlaylistEditor
import app.n_zik.innertube.YtMusic

private enum class Edit { Options, Rename, Describe, Move, Copy, SetCover, RemoveCover, ClearDescription }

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
        DialogPresence(visible = open) {
            PlaylistEditorDialog(account, id, { current() && account.isCurrent() }, onEdited) { open = false }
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
    var source by remember { mutableStateOf<YouTubePlaylistEditor?>(null) }
    var destination by remember { mutableStateOf<YouTubePlaylistEditor?>(null) }
    var edit by remember { mutableStateOf(Edit.Options) }
    var input by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var selectedCover by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    fun load(destinationId: String? = null, write: (suspend () -> Unit)? = null) {
        if (busy) return
        busy = true
        val refreshConfirmed = error == R.string.playlist_youtube_changed
        error = null
        scope.launch {
            var confirmed = false
            try {
                withContext(NzikDispatchers.DATA) {
                    check(current())
                    write?.invoke()
                }
                if (!current()) return@launch
                if (write != null) {
                    confirmed = true
                    if (destinationId == null) onEdited()
                }
                val fresh = withContext(NzikDispatchers.DATA) {
                    YtMusic.openPlaylistEditor(account, destinationId ?: id)
                }
                if (!current()) return@launch
                if (destinationId == null) source = fresh else {
                    check(fresh.editable)
                    destination = fresh
                }
                if (confirmed || refreshConfirmed) {
                    Toaster.done()
                    dismiss()
                }
            } catch (cancelled: CancellationException) {
                currentCoroutineContext().ensureActive()
                dismiss()
            } catch (failure: Exception) {
                Timber.tag("YouTubePlaylist").w("Playlist request failed (%s)", failure.javaClass.simpleName)
                error = when {
                    confirmed || refreshConfirmed -> R.string.playlist_youtube_changed
                    write != null -> R.string.playlist_youtube_edit_error
                    else -> R.string.playlist_youtube_read_error
                }
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && source != null && !busy && error == null) {
            selectedCover = uri
            edit = Edit.SetCover
        }
    }
    val page = source
    val issue = error
    if (!busy && issue == null && page != null && edit in listOf(Edit.RemoveCover, Edit.ClearDescription)) {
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
        return
    }

    DefaultDialog(
        title = stringResource(R.string.playlist_youtube_edit),
        onDismiss = dismiss,
        footer = {
            val back = edit != Edit.Options && !busy
            EditorButton(if (back) R.string.common_action_back else R.string.common_action_close) {
                if (!back || issue == R.string.playlist_youtube_changed) dismiss() else {
                    edit = Edit.Options
                    destination = null
                    if (issue == R.string.playlist_youtube_read_error) error = null
                }
            }
        },
    ) {
        EditorText(account.channel)
        page?.let { EditorText(it.title) }
        when {
            issue != null -> {
                EditorText(stringResource(issue))
                EditorButton(R.string.playlist_youtube_refresh) {
                    val copyId = if (edit == Edit.Copy) destination?.id else null
                    if (edit == Edit.Move || edit == Edit.RemoveCover || edit == Edit.ClearDescription) {
                        edit = Edit.Options
                    }
                    load(copyId)
                }
            }
            busy || page == null -> EditorText(stringResource(R.string.common_loading_message))
            edit == Edit.Options -> {
                if (page.editable) {
                    EditorButton(R.string.playlist_action_rename) {
                        input = page.title
                        edit = Edit.Rename
                    }
                    EditorButton(R.string.playlist_youtube_description) {
                        input = page.description
                        edit = Edit.Describe
                    }
                    if (page.canMove) EditorButton(R.string.playlist_youtube_move) {
                        input = ""
                        target = ""
                        edit = Edit.Move
                    }
                    EditorButton(R.string.playlist_youtube_cover) {
                        picker.launch(arrayOf("image/jpeg", "image/png"))
                    }
                    EditorButton(R.string.playlist_youtube_cover_remove) { edit = Edit.RemoveCover }
                }
                EditorButton(R.string.playlist_youtube_copy) {
                    input = ""
                    edit = Edit.Copy
                }
            }
            edit == Edit.SetCover -> {
                val uri = selectedCover
                EditorText(stringResource(R.string.playlist_youtube_cover_apply, page.title, account.channel))
                EditorButton(R.string.common_action_save, uri != null) {
                    if (uri != null) load(write = { page.setCover(readSelectedCover(resolver, uri)) })
                }
            }
            edit == Edit.Copy -> {
                val dest = destination
                if (dest == null) {
                    EditorField(input, stringResource(R.string.playlist_youtube_destination)) { input = it }
                    val candidate = destinationPlaylistId(input, id)
                    EditorButton(R.string.playlist_youtube_check, candidate != null) { candidate?.let { load(it) } }
                } else {
                    EditorText(stringResource(
                        R.string.playlist_youtube_copy_confirm, page.title, dest.title, dest.titles.size, account.channel,
                    ))
                    EditorButton(R.string.common_action_confirm) { load(dest.id) { dest.addFrom(page) } }
                }
            }
            edit == Edit.Move -> {
                val size = page.titles.size
                val from = input.toIntOrNull()?.takeIf { it in 1..size }
                val to = target.toIntOrNull()?.takeIf { it in 1..size }
                EditorField(input, stringResource(R.string.playlist_youtube_from, size), number = true) { input = it }
                from?.let { EditorText(page.titles[it - 1]) }
                EditorField(target, stringResource(R.string.playlist_youtube_to, size), number = true) { target = it }
                to?.let { EditorText(page.titles[it - 1]) }
                EditorButton(R.string.common_action_save, from != null && to != null && from != to) {
                    if (from != null && to != null) load(write = { page.move(from - 1, to - 1) })
                }
            }
            else -> {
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
        }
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
