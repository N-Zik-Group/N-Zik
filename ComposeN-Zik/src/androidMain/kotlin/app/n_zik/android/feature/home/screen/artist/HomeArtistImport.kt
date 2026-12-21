package app.n_zik.android.feature.home.screen.artist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.youtube.provenance.YouTubeArtistProvenance
import app.n_zik.android.data.sync.autoSyncToolbutton
import app.n_zik.android.data.settings.autosyncArtistsKey
import app.n_zik.android.data.sync.importYTMSubscribedChannels
import app.n_zik.android.data.settings.rememberPreference
import kotlinx.coroutines.launch

@Composable
internal fun rememberHomeArtistImport(preview: ThemePreviewSession?): MenuIcon {
    val coroutineScope = rememberCoroutineScope()
    val sync = autoSyncToolbutton(R.string.sync_channels, autosyncArtistsKey) { coroutineScope.launch { importYTMSubscribedChannels(force = true) } }
    val doAutoSync by rememberPreference(autosyncArtistsKey, false)
    val artistImportEnabled by YouTubeArtistProvenance.canImport.collectAsStateWithLifecycle()
    var justSynced by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(artistImportEnabled, doAutoSync, preview) {
        if (!artistImportEnabled) {
            justSynced = false
        } else if (preview == null && doAutoSync && !justSynced && importYTMSubscribedChannels()) {
            justSynced = true
        }
    }
    return sync
}
