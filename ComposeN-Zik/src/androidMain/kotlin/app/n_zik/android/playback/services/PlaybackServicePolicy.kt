package app.n_zik.android.playback.services

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi

@UnstableApi
internal class PlaybackServicePolicy(
    private val service: PlayerServiceModern,
) {
    var refreshingPlaybackSources = false
        private set
    var committedPlaybackMarkers = emptyMap<String, CommittedExplicitMarker>()

    fun refreshParentalPlaybackPolicy(enabled: Boolean, changedMarkers: Set<String>? = null) {
        if (service.playbackLifecycle.isDestroying || service.players.currentPlayer == null) return
        fun affected(item: MediaItem) = item.isAffectedByPlaybackPolicy(changedMarkers, committedPlaybackMarkers)
        fun newlyBlocked(item: MediaItem?): Boolean =
            item != null && affected(item) && item.playbackExplicitMarker(committedPlaybackMarkers) == true

        if (enabled && service.crossfade.isCrossfading && (newlyBlocked(service.player.currentMediaItem) || newlyBlocked(service.crossfade.fadingPlayer?.currentMediaItem))) {
            service.crossfade.cancelCrossfadeAndReset()
        }
        val secondary = service.preparation.secondaryPlayer
        val discardedPreparation = secondary?.currentMediaItem?.let(::affected) == true
        if (discardedPreparation) service.preparation.discardCrossfadePreparation()

        refreshingPlaybackSources = true
        val recreated = try {
            if (!discardedPreparation) secondary?.refreshPendingPlaybackSources(::affected)
            service.player.refreshPlaybackPolicy(enabled, changedMarkers, committedPlaybackMarkers)
        } finally {
            refreshingPlaybackSources = false
        }
        if (recreated) service.boundaries.refreshTrackBoundaryPause()
        if (discardedPreparation || recreated) service.preparation.armCrossfade(reusePendingPreparation = true)
    }
}
