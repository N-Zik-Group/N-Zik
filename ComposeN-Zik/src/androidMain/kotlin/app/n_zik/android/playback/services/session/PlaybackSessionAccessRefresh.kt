package app.n_zik.android.playback.services.session

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.n_zik.android.playback.services.artwork.SessionArtworkPlayer
import app.n_zik.android.utils.coroutines.NzikDispatchers

@UnstableApi
internal fun CoroutineScope.refreshDebouncedAutomotiveBrowse(
    invalidatePublication: () -> Unit,
    publishAccess: () -> Unit,
): Job = launch(NzikDispatchers.UI) {
    // The editor and reset write related preferences as one operation.
    delay(100)
    invalidatePublication()
    publishAccess()
}

@UnstableApi
internal fun CoroutineScope.refreshPlaybackSessionAccess(
    invalidatePublication: () -> Unit,
    sessionPlayer: () -> Player,
    publishAccess: () -> Unit,
    updateNotification: () -> Unit,
) {
    invalidatePublication()
    launch(NzikDispatchers.UI) {
        (sessionPlayer() as? SessionArtworkPlayer)?.refreshArtwork()
        publishAccess()
        updateNotification()
    }
}
