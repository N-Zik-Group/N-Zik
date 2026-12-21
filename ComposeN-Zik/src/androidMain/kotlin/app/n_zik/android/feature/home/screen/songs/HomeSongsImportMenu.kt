package app.n_zik.android.feature.home.screen.songs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.library.media.dialog.YouTubeLinkImportDialog
import app.n_zik.android.feature.library.playlists.dialog.ImportPlaylistFormatDialog
import app.n_zik.android.feature.library.playlists.components.importPlaylistLink
import app.n_zik.android.feature.library.playlists.import.ImportSongsFromCSV
import app.n_zik.android.feature.library.playlists.import.ImportSongsFromServices
import app.n_zik.android.data.database.mappings.HOME_SONGS_CSV_SUFFIX
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.preferences

@Composable
internal fun rememberHomeSongsImportMenu(
    builtInPlaylist: BuiltInPlaylist,
    isOffline: () -> Boolean,
): ImportPlaylistFormatDialog {
    val context = LocalContext.current
    val likeImported = builtInPlaylist == BuiltInPlaylist.Favorites
    val sortKey = if (likeImported) Preference.HOME_SONGS_FAVORITES_SORT_BY.key else Preference.HOME_SONGS_SORT_BY.key
    val onImportComplete = {
        appContext().preferences.edit().putString(sortKey, SongSortBy.Custom.name).apply()
    }
    val csv = ImportSongsFromCSV(
        sourceSuffix = HOME_SONGS_CSV_SUFFIX, likeImported = likeImported, onImportComplete = onImportComplete,
    )
    val spotify = ImportSongsFromServices.init(
        source = "SPOTIFY_IMPORT_HOMESONGS", likeImported = likeImported, onImportComplete = { onImportComplete() },
    )
    val riplay = ImportSongsFromServices.init(
        source = "RIPLAY_IMPORT_HOMESONGS", likeImported = likeImported, onImportComplete = { onImportComplete() },
    )

    var showYouTubeLinkDialog by remember { mutableStateOf(false) }
    DialogPresence(visible = showYouTubeLinkDialog) {
        YouTubeLinkImportDialog(
            onImport = { playlistId ->
                importPlaylistLink(context, playlistId, likeImportedSongs = likeImported)
            },
            onImported = {
                context.preferences.edit().putString(sortKey, SongSortBy.Custom.name).apply()
            },
            onDismiss = { showYouTubeLinkDialog = false }
        )
    }
    return remember(builtInPlaylist) {
        ImportPlaylistFormatDialog(
            onImportNzik = { csv.onShortClick() },
            onImportSpotify = { spotify.onShortClick() },
            onImportRiplay = { riplay.onShortClick() },
            onImportYoutubeLink = { showYouTubeLinkDialog = true },
            // Mixed action (spec-full-offline-mode): the button stays visible,
            // the dialog prunes the network choices (CSV/NZik local import only).
            networkOptionsEnabled = { !isOffline() }
        )
    }
}
