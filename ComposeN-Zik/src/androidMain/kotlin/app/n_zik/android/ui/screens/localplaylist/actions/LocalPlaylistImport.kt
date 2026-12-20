package app.n_zik.android.ui.screens.localplaylist.actions

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import app.n_zik.android.components.dialog.common.presence.DialogPresence
import app.n_zik.android.components.dialog.media.YouTubeLinkImportDialog
import app.n_zik.android.components.dialog.playlist.ImportPlaylistFormatDialog
import app.n_zik.android.components.playlist.importPlaylistLink
import app.n_zik.android.components.tab.import.ImportSongsFromCSV
import app.n_zik.android.components.tab.import.ImportSongsFromServices

@Composable
internal fun rememberLocalPlaylistImport(
    context: Context,
    playlistId: Long,
    playlistName: String,
    offlineModeState: State<Boolean>,
    onImportComplete: () -> Unit,
): ImportPlaylistFormatDialog {
    val importNzikDialog = ImportSongsFromCSV(
        targetPlaylistId = playlistId,
        onImportComplete = onImportComplete,
    )
    val importSpotifyDialog = ImportSongsFromServices.init(
        playlistIdForMatch = playlistId,
        playlistName = playlistName,
        source = "SPOTIFY_IMPORT",
        onImportComplete = { onImportComplete() },
    )
    val importRiplayDialog = ImportSongsFromServices.init(
        playlistIdForMatch = playlistId,
        playlistName = playlistName,
        source = "RIPLAY_IMPORT",
        onImportComplete = { onImportComplete() },
    )
    val currentNzikDialog by rememberUpdatedState(importNzikDialog)
    val currentSpotifyDialog by rememberUpdatedState(importSpotifyDialog)
    val currentRiplayDialog by rememberUpdatedState(importRiplayDialog)
    val currentOfflineMode by rememberUpdatedState(offlineModeState)
    var showYouTubeLinkDialog by remember { mutableStateOf(false) }
    DialogPresence(visible = showYouTubeLinkDialog) {
        YouTubeLinkImportDialog(
            onDismiss = { showYouTubeLinkDialog = false },
            onImport = { sourceId -> importPlaylistLink(context, sourceId, playlistId) },
            onImported = onImportComplete,
        )
    }

    return remember {
        ImportPlaylistFormatDialog(
            onImportNzik = { currentNzikDialog.onShortClick() },
            onImportSpotify = { currentSpotifyDialog.onShortClick() },
            onImportRiplay = { currentRiplayDialog.onShortClick() },
            onImportYoutubeLink = { showYouTubeLinkDialog = true },
            networkOptionsEnabled = { !currentOfflineMode.value },
        )
    }
}
