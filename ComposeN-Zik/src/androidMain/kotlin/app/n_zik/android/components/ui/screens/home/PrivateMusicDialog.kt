package app.n_zik.android.components.ui.screens.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.dialog.common.ButtonRow
import app.n_zik.android.components.dialog.common.ConfirmationDialog
import app.n_zik.android.components.dialog.common.DialogButton
import app.n_zik.android.components.dialog.common.DialogFrame
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.dialog.common.InProgressDialog
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.core.youtube.rememberYouTubeAction
import app.n_zik.android.typography
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.loadPrivateTracks
import app.n_zik.android.utils.uploadPrivateTrack
import app.n_zik.innertube.PrivateTrack
import app.n_zik.innertube.YouTubeAction
import app.n_zik.innertube.deletePrivateTrack

@Composable
internal fun privateMusicButton(): MenuIcon? {
    val action = rememberYouTubeAction() ?: return null
    var visible by remember(action) { mutableStateOf(false) }
    key(action) {
        DialogPresence(visible) {
            PrivateMusicDialog(action) { visible = false }
        }
    }
    return remember(action) {
        object : MenuIcon {
            override val iconId = R.drawable.logo_youtube
            @get:Composable
            override val menuIconTitle get() = stringResource(R.string.library_yt_uploads)
            override fun onShortClick() { visible = true }
        }
    }
}

@Composable
private fun PrivateMusicDialog(action: YouTubeAction, dismiss: () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var tracks by remember { mutableStateOf<List<PrivateTrack>?>(null) }
    var selection by remember { mutableStateOf<PrivateTrack?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var error by remember { mutableIntStateOf(0) }
    var progress by remember { mutableIntStateOf(-1) }
    var operation by remember { mutableStateOf<Job?>(null) }
    var picking by remember { mutableStateOf(false) }
    val title = stringResource(R.string.library_yt_uploads) + " · " + action.channel
    fun refresh() {
        tracks = null
        error = 0
        revision++
    }

    LaunchedEffect(revision) {
        try {
            tracks = loadPrivateTracks(action)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Timber.tag("PrivateMusic").w("Unable to load uploads")
            error = R.string.library_yt_read_failed
        }
    }

    fun submit(upload: Boolean, change: suspend () -> Unit) {
        if (operation != null || error != 0 || tracks == null) return
        progress = if (upload) 0 else -1
        operation = scope.launch {
            try {
                withContext(NzikDispatchers.DATA) { change() }
                Toaster.s(R.string.library_yt_updated)
                refresh()
            } catch (cancelled: CancellationException) {
                error = R.string.library_yt_failed
                throw cancelled
            } catch (_: Exception) {
                Timber.tag("PrivateMusic").w("Upload or deletion not confirmed")
                error = R.string.library_yt_failed
            } finally {
                operation = null
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (picking && uri != null) {
            submit(true) { uploadPrivateTrack(action, resolver, uri) { progress = it } }
        }
        picking = false
    }
    val selected = selection
    when {
        operation != null || tracks == null && error == 0 -> InProgressDialog(
            total = if (progress < 0) 0 else 100,
            done = progress.coerceAtLeast(0),
            text = title,
            onDismiss = { if (operation == null) dismiss() else operation?.cancel() },
        )
        selected != null -> ConfirmationDialog(
            title = title,
            text = stringResource(R.string.library_yt_delete, selected.displayLabel, action.channel),
            confirmText = stringResource(R.string.common_action_delete),
            onDismiss = { selection = null },
            onConfirm = { submit(false) { action.deletePrivateTrack(selected) } },
        )
        else -> DialogFrame(
            title = title,
            onDismiss = dismiss,
            footer = {
                ButtonRow(listOf(
                    DialogButton(stringResource(R.string.common_action_close), dismiss),
                    if (error != 0) DialogButton(stringResource(R.string.library_yt_refresh), ::refresh)
                    else DialogButton(stringResource(R.string.library_yt_upload), {
                        if (!picking) {
                            picking = true
                            picker.launch(arrayOf("audio/*"))
                        }
                    }, primary = true, enabled = !picking),
                ))
            },
        ) {
            val rows = tracks.orEmpty()
            if (error != 0 || rows.isEmpty()) {
                BasicText(
                    stringResource(if (error != 0) error else R.string.library_yt_uploads_empty),
                    style = typography().s.copy(color = colorPalette().text),
                )
            } else {
                LazyColumn(Modifier.fillMaxWidth()) {
                    itemsIndexed(rows, key = { index, _ -> index }, contentType = { _, _ -> "private_track" }) { _, track ->
                        BasicText(
                            track.displayLabel,
                            modifier = Modifier.padding(12.dp),
                            style = typography().s.copy(color = colorPalette().text),
                        )
                        if (track.canDelete) ButtonRow(listOf(
                            DialogButton(stringResource(R.string.common_action_delete), { selection = track }, danger = true),
                        ))
                    }
                }
            }
        }
    }
}
