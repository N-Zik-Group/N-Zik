package app.n_zik.android.components.ui.screens.home.artist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.components.tab.toolbar.MenuIcon
import app.n_zik.android.core.youtube.YouTubeArtistProvenance
import app.n_zik.android.core.sync.autoSyncToolbutton
import app.n_zik.android.core.settings.autosyncArtistsKey
import app.n_zik.android.core.sync.importYTMSubscribedChannels
import app.n_zik.android.core.settings.rememberPreference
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
