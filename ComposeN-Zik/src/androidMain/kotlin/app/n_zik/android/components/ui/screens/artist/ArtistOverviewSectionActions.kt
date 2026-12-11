package app.n_zik.android.components.ui.screens.artist

import androidx.media3.common.MediaItem
import app.n_zik.android.R
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.forcePlay
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.ArtistSection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun launchArtistSectionPlayback(
    scope: CoroutineScope,
    section: ArtistSection,
    matchingSongs: List<Song>?,
    playableItems: List<Innertube.Item>,
    binder: PlayerServiceModern.Binder?,
    mixForShuffle: ((List<MediaItem>) -> List<MediaItem>)? = null,
    onLoadingChange: (Boolean) -> Unit,
) {
    scope.launch(NzikDispatchers.DATA) {
        onLoadingChange(true)
        var shufflerWillClear = false
        try {
            val mediaItems = loadArtistSectionPlaybackItems(section, matchingSongs, playableItems)
            if (mediaItems.isEmpty()) {
                withContext(NzikDispatchers.UI) { Toaster.e(R.string.player_no_song_found) }
            } else if (mixForShuffle != null) {
                if (binder != null) {
                    shufflerWillClear = true
                    Shuffler.play(binder, mixForShuffle(mediaItems), onComplete = { onLoadingChange(false) })
                }
            } else {
                withContext(NzikDispatchers.UI) {
                    binder?.stopRadio()
                    binder?.player?.forcePlay(mediaItems.first())
                    binder?.player?.addMediaItems(mediaItems.drop(1))
                }
            }
        } finally {
            if (!shufflerWillClear) onLoadingChange(false)
        }
    }
}
