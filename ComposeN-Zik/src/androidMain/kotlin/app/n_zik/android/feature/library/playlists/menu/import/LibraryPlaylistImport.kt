package app.n_zik.android.feature.library.playlists.menu.import

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.library.media.dialog.YouTubeLinkImportDialog
import app.n_zik.android.feature.library.playlists.dialog.ImportPlaylistFormatDialog
import app.n_zik.android.feature.library.playlists.components.importPlaylistLink
import app.n_zik.android.feature.library.playlists.import.ImportSongsFromCSV
import app.n_zik.android.feature.library.playlists.import.ImportSongsFromServices

internal val LocalLibraryPlaylistImport = staticCompositionLocalOf<ImportPlaylistFormatDialog?> { null }

@Composable
internal fun rememberLibraryPlaylistImportMenu(offlineMode: Boolean): ImportPlaylistFormatDialog {
    val context = LocalContext.current
    val allowNetwork by rememberUpdatedState(!offlineMode)
    var showYouTubeLink by remember { mutableStateOf(false) }
    val csv = ImportSongsFromCSV()
    val spotify = ImportSongsFromServices.init(source = "SPOTIFY_IMPORT")
    val riplay = ImportSongsFromServices.init(source = "RIPLAY_IMPORT")
    val options = remember {
        ImportPlaylistFormatDialog(
            onImportNzik = csv::onShortClick,
            onImportSpotify = spotify::onShortClick,
            onImportRiplay = riplay::onShortClick,
            onImportYoutubeLink = { showYouTubeLink = true },
            networkOptionsEnabled = { allowNetwork },
        )
    }
    DialogPresence(visible = showYouTubeLink) {
        YouTubeLinkImportDialog(
            onImport = { playlistId -> importPlaylistLink(context, playlistId) },
            onDismiss = { showYouTubeLink = false },
        )
    }
    options.Render()
    return options
}
