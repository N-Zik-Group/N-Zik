package app.n_zik.android.feature.home.screen.songs.overlays

import android.content.ContentResolver
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.sync.loadPrivateTracks
import app.n_zik.android.data.sync.uploadPrivateTrack
import app.n_zik.android.data.youtube.actions.rememberYouTubeAction
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.progress.InProgressDialog
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.innertube.commands.PrivateTrack
import app.n_zik.innertube.commands.YouTubeAction
import app.n_zik.innertube.commands.deletePrivateTrack
import app.n_zik.innertube.commands.uploadSelection

@Composable
internal fun privateMusicButton(): MenuIcon? {
    val parentalControl by rememberPreference(parentalControlEnabledKey, false)
    if (parentalControl) return null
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

@OptIn(UnstableApi::class)
@Composable
private fun PrivateMusicDialog(action: YouTubeAction, dismiss: () -> Unit) {
    val binder = LocalPlayerServiceBinder.current
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var tracks by remember { mutableStateOf<List<PrivateTrack>?>(null) }
    var selection by remember { mutableStateOf<PrivateTrack?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var error by remember { mutableIntStateOf(0) }
    val uploads = remember { mutableStateListOf<UploadStatus?>() }
    var operation by remember { mutableStateOf<Job?>(null) }
    var picking by remember { mutableStateOf(false) }
    val title = stringResource(R.string.library_yt_uploads) + " · " + action.channel
    var previous by remember { mutableStateOf(emptyList<PrivateTrack>()) }
    var confirmed by remember { mutableIntStateOf(0) }
    fun refresh(imported: Int = 0) {
        previous = if (imported > 0) tracks.orEmpty() else emptyList()
        confirmed = imported
        tracks = null
        error = 0
        revision++
    }

    LaunchedEffect(revision) {
        try {
            tracks = loadPrivateTracks(action, previous, confirmed)
            previous = emptyList()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Timber.tag("PrivateMusic").w("Unable to load uploads")
            error = R.string.library_yt_read_failed
        }
    }

    fun submit(change: suspend () -> Unit) {
        if (operation != null || error != 0 || tracks == null) return
        uploads.clear()
        operation = scope.launch {
            applyPrivateTrackChange(
                change, uploads, onRefresh = { refresh() }, onFailure = { error = R.string.library_yt_failed },
                onFinished = { operation = null },
            )
        }
    }

    val picker = rememberPrivateUploadPicker(
        action, resolver, uploads, { picking }, ::submit, onResult = { picking = false },
    )
    val selected = selection
    when {
        uploads.isNotEmpty() -> PrivateUploadProgress(title, uploads, { operation }, ::refresh)
        operation != null || tracks == null && error == 0 -> InProgressDialog(
            total = 0,
            done = 0,
            text = title,
            onDismiss = { if (operation == null) dismiss() else operation?.cancel() },
        )
        selected != null -> ConfirmationDialog(
            title = title,
            text = stringResource(R.string.library_yt_delete, selected.displayLabel, action.channel),
            confirmText = stringResource(R.string.common_action_delete),
            onDismiss = { selection = null },
            onConfirm = { submit { action.deletePrivateTrack(selected) } },
        )
        else -> DialogFrame(
            title = title,
            onDismiss = dismiss,
            footer = {
                PrivateTrackButtons(dismiss, { refresh() }, { picking }, { error }) {
                    picking = true
                    picker.launch(arrayOf("audio/*"))
                }
            },
        ) {
            PrivateTrackList(tracks.orEmpty(), { error }, binder, dismiss) { selection = it }
        }
    }
}

@Composable
private fun PrivateTrackButtons(
    dismiss: () -> Unit,
    refresh: () -> Unit,
    picking: () -> Boolean,
    error: () -> Int,
    pick: () -> Unit,
) {
    ButtonRow(buildList {
        add(DialogButton(stringResource(R.string.common_action_close), dismiss))
        add(DialogButton(stringResource(R.string.library_yt_refresh), refresh, enabled = !picking()))
        if (error() == 0) add(DialogButton(stringResource(R.string.library_yt_upload), {
            if (!picking()) pick()
        }, primary = true, enabled = !picking()))
    })
}

@Composable
private fun rememberPrivateUploadPicker(
    action: YouTubeAction,
    resolver: ContentResolver,
    uploads: MutableList<UploadStatus?>,
    picking: () -> Boolean,
    submit: (suspend () -> Unit) -> Unit,
    onResult: () -> Unit,
) = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { result ->
    if (picking() && result.isNotEmpty()) {
        val files = result.distinct()
        submit {
            uploads.addAll(List(files.size) { null })
            action.uploadSelection(files.size, upload = { index ->
                uploadPrivateTrack(action, resolver, files[index]) { name, percent ->
                    uploads[index] = UploadStatus(name, percent)
                }
            }, completed = { index, confirmed ->
                uploads[index] = UploadStatus(uploads[index]?.name.orEmpty(), if (confirmed) 100 else -1)
            })
        }
    }
    onResult()
}

private suspend fun applyPrivateTrackChange(
    change: suspend () -> Unit,
    uploads: List<UploadStatus?>,
    onRefresh: () -> Unit,
    onFailure: () -> Unit,
    onFinished: () -> Unit,
) {
    try {
        withContext(NzikDispatchers.DATA) { change() }
        if (uploads.isEmpty()) {
            Toaster.s(R.string.library_yt_updated)
            onRefresh()
        }
    } catch (cancelled: CancellationException) {
        onFailure()
        throw cancelled
    } catch (_: Exception) {
        Timber.tag("PrivateMusic").w("Upload or deletion not confirmed")
        onFailure()
    } finally {
        onFinished()
    }
}

@Composable
private fun PrivateUploadProgress(
    title: String,
    uploads: MutableList<UploadStatus?>,
    operation: () -> Job?,
    refresh: (Int) -> Unit,
) {
    fun finish() {
        if (operation() != null) operation()?.cancel() else {
            refresh(uploads.count { it?.percent == 100 })
            uploads.clear()
        }
    }
    DialogFrame(
        title = title,
        onDismiss = ::finish,
        footer = {
            val label = if (operation() == null) R.string.library_yt_refresh else R.string.common_action_cancel
            ButtonRow(listOf(DialogButton(stringResource(label), ::finish, primary = true)))
        },
    ) {
        LazyColumn(Modifier.fillMaxWidth()) {
            itemsIndexed(uploads, key = { index, _ -> index }, contentType = { _, _ -> "upload" }) { index, status ->
                val label = when {
                    status == null -> stringResource(R.string.library_yt_upload_skipped, index + 1)
                    status.percent < 0 -> stringResource(R.string.library_yt_upload_unconfirmed, index + 1, status.name)
                    else -> stringResource(R.string.library_yt_upload_progress, index + 1, status.name, status.percent)
                }
                BasicText(label, Modifier.padding(12.dp), style = typography().s.copy(color = colorPalette().text))
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PrivateTrackList(
    rows: List<PrivateTrack>,
    error: () -> Int,
    binder: PlayerServiceModern.Binder?,
    dismiss: () -> Unit,
    select: (PrivateTrack) -> Unit,
) {
    if (error() != 0 || rows.isEmpty()) {
        BasicText(
            stringResource(if (error() != 0) error() else R.string.library_yt_uploads_empty),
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
                val playable = track.hasPlaybackId
                if (playable || track.canDelete) ButtonRow(buildList {
                    if (playable) add(DialogButton(stringResource(R.string.player_action_play), {
                        val id = track.playbackId()
                        if (id != null && binder != null) {
                            val song = Song(id, track.title, durationText = null, thumbnailUrl = null, isYoutubeSong = true)
                            binder.stopRadio()
                            binder.player.forcePlay(song.asMediaItem.fromSurface(PlaybackSurface.Uploads))
                            dismiss()
                        }
                    }, enabled = binder != null, primary = true))
                    if (track.canDelete) add(DialogButton(stringResource(R.string.common_action_delete),
                        { select(track) }, danger = true))
                })
            }
        }
    }
}

private data class UploadStatus(val name: String, val percent: Int)
