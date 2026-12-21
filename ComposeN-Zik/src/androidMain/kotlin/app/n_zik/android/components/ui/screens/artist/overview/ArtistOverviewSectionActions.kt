package app.n_zik.android.components.ui.screens.artist.overview

import android.content.Context
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.components.ui.screens.artist.ArtistPlaybackSource
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.settings.getEnum
import app.n_zik.android.core.settings.maxSongsInQueueKey
import app.n_zik.android.core.settings.parentalControlEnabledKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.enums.library.MaxSongs
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.player.forcePlay
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.ArtistSection

internal fun launchArtistSectionPlayback(
    scope: CoroutineScope,
    source: ArtistPlaybackSource,
    section: ArtistSection,
    matchingSongs: List<Song>?,
    playableItems: List<Innertube.Item>,
    binder: PlayerServiceModern.Binder?,
    context: Context,
    mixForShuffle: ((List<MediaItem>) -> List<MediaItem>)? = null,
    onLoadingChange: (Boolean) -> Unit,
) {
    val owner = ProfileWorkOwner.capture(context) ?: return
    val generation = Innertube.browseSessionGeneration.value
    val ownsBrowse = { ProfileWorkOwner.isBound(context, owner) && Innertube.browseSessionGeneration.value == generation }
    scope.launch(NzikDispatchers.DATA) {
        onLoadingChange(true)
        var shufflerWillClear = false
        try {
            val mediaItems = loadArtistSectionPlaybackItems(
                section, matchingSongs, playableItems,
                parentalControlEnabled = { context.preferences.getBoolean(parentalControlEnabledKey, false) },
                ownsBrowse = ownsBrowse,
            ).map(source::tag)
            if (!ownsBrowse()) return@launch
            if (mediaItems.isEmpty()) {
                withContext(NzikDispatchers.UI) { Toaster.e(R.string.player_no_song_found) }
            } else if (mixForShuffle != null) {
                if (binder != null) {
                    shufflerWillClear = true
                    Shuffler.play(binder, mixForShuffle(mediaItems), onComplete = { onLoadingChange(false) })
                }
            } else {
                val limit = context.preferences.getEnum(maxSongsInQueueKey, MaxSongs.Unlimited)
                val queue = if (limit == MaxSongs.Unlimited) mediaItems else mediaItems.take(limit.toInt())
                withContext(NzikDispatchers.UI) {
                    if (!ownsBrowse()) return@withContext
                    binder?.stopRadio()
                    binder?.player?.forcePlay(queue.first())
                    binder?.player?.addMediaItems(queue.drop(1))
                }
            }
        } finally {
            if (!shufflerWillClear) onLoadingChange(false)
        }
    }
}
