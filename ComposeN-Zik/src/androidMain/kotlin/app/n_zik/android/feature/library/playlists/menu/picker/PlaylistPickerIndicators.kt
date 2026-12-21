package app.n_zik.android.feature.library.playlists.menu.picker

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.models.Playlist
import app.n_zik.android.design.styling.colorPalette

@Composable
internal fun PlaylistPickerOrigin(playlist: Playlist, onDevice: Boolean) {
    val browseId = playlist.browseId.orEmpty()
    val (icon, tint) = when {
        isYouTubePlaylistPickerEntry(playlist) -> R.drawable.ytmusic to Color.Red.copy(0.75f).compositeOver(Color.White)
        onDevice -> R.drawable.folder to colorPalette().textSecondary
        browseId.startsWith("SPOTIFY_IMPORT") -> R.drawable.spotify to Color.Unspecified
        browseId.startsWith("RIPLAY_IMPORT") -> R.drawable.riplay to Color.Unspecified
        else -> R.drawable.ic_launcher to Color.Unspecified
    }
    Icon(
        painterResource(icon),
        contentDescription = stringResource(if (onDevice) R.string.library_on_device_title else R.string.accessibility_origin_indicator),
        tint = tint,
        modifier = Modifier.size(18.dp),
    )
}

@Composable
internal fun PlaylistPickerLockIcon() {
    Icon(
        painter = painterResource(R.drawable.locked),
        contentDescription = stringResource(R.string.playlist_add_destination_locked),
        tint = colorPalette().textDisabled,
        modifier = Modifier.size(18.dp),
    )
}

@Composable
internal fun SongInPlaylistIcon() {
    Icon(
        painter = painterResource(R.drawable.playlist),
        contentDescription = stringResource(R.string.playlist_contains_song),
        tint = colorPalette().accent,
        modifier = Modifier.size(18.dp)
    )
}
