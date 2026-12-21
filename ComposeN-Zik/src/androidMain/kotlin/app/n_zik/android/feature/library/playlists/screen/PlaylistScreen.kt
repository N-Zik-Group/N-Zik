package app.n_zik.android.feature.library.playlists.screen

import android.content.SharedPreferences
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.app.navigation.scaffold.Skeleton
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.youtube.playlist.PlaylistBrowseScope
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.innertube.Innertube
import app.n_zik.android.feature.library.playlists.screen.tracks.PlaylistSongList

@ExperimentalTextApi
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@ExperimentalComposeUiApi
@UnstableApi
@Composable
fun PlaylistScreen(
    navController: NavController,
    browseId: String,
    params: String?,
    maxDepth: Int? = null,
    miniPlayer: @Composable () -> Unit = {},
) {
    val preview = LocalThemePreview.current
    val browseScope = if (preview == null) rememberPlaylistBrowseScope() else null
    val saveableStateHolder = rememberSaveableStateHolder()

    Skeleton(
        navController,
        miniPlayer = miniPlayer,
        topInsetHandledByContent = true,
        navBarContent = { item ->
            item(0, stringResource(R.string.library_songs_title), R.drawable.musical_notes)
        }
    ) { currentTabIndex ->
        saveableStateHolder.SaveableStateProvider(key = currentTabIndex) {
            when (currentTabIndex) {
                0 -> if (preview != null || browseScope != null) {
                    key(browseId, params, browseScope) {
                        PlaylistSongList(navController, browseId, browseScope, params)
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberPlaylistBrowseScope(): PlaylistBrowseScope? {
    val context = LocalContext.current.applicationContext
    var profileId by remember(context) { mutableStateOf(getActiveProfile(context)) }
    DisposableEffect(context) {
        val preferences = context.profilePreferences
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changedKey ->
            if (changedKey == activeProfileKey || changedKey == null) profileId = getActiveProfile(context)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        profileId = getActiveProfile(context)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val owner = remember(context, profileId) {
        ProfileWorkOwner.capture(context)?.takeIf { ProfileWorkOwner.isBound(context, it) }
    }
    val generation by Innertube.browseSessionGeneration.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    return owner?.let { PlaylistBrowseScope(it, generation) }
}
