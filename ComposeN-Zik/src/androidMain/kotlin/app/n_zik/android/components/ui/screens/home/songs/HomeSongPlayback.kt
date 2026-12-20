package app.n_zik.android.components.ui.screens.home.songs

import app.n_zik.android.enums.BuiltInPlaylist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.utils.asSmartShuffleRecommendation
import app.n_zik.android.utils.PlaybackSurface
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.fromSurface
import app.n_zik.android.utils.withHistorySource

internal fun Song.homePlaybackItem(source: BuiltInPlaylist, recommendations: Set<String>) =
    homePlaybackItem(source, id in recommendations)

internal fun Song.homePlaybackItem(source: BuiltInPlaylist, recommended: Boolean) =
    asMediaItem.asSmartShuffleRecommendation(recommended).let { item ->
        when (source) {
            BuiltInPlaylist.Favorites -> item.withHistorySource("favorites", null, null)
            BuiltInPlaylist.All -> item.fromSurface(PlaybackSurface.Songs)
            BuiltInPlaylist.Top -> item.fromSurface(PlaybackSurface.Top)
            BuiltInPlaylist.Downloaded -> item.fromSurface(PlaybackSurface.Downloads)
            BuiltInPlaylist.History -> item.fromSurface(PlaybackSurface.History)
            BuiltInPlaylist.Offline -> item.fromSurface(PlaybackSurface.Cached)
            BuiltInPlaylist.OnDevice -> item.fromSurface(PlaybackSurface.Device)
            BuiltInPlaylist.Disliked -> item.fromSurface(PlaybackSurface.Disliked)
        }
    }
