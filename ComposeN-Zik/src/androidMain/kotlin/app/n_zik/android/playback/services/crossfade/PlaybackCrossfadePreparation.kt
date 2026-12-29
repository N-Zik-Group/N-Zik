package app.n_zik.android.playback.services.crossfade

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.PlaybackStatsListener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.crossfadeDurationKey
import app.n_zik.android.data.settings.crossfadeEnabledKey
import app.n_zik.android.data.settings.crossfadeGaplessKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.streaming.blocksPreparedPlayback
import app.n_zik.android.playback.services.streaming.playbackPolicyKey
import app.n_zik.android.playback.services.streaming.publishWithCommittedPlaybackMarkers

@UnstableApi
internal class PlaybackCrossfadePreparation(
    private val service: PlayerServiceModern,
    private val isCrossfading: () -> Boolean,
    private val hasRetiredPlayer: () -> Boolean,
    private val commit: (Int) -> Unit,
) {
    private val crossfadePositionScheduler = CrossfadePositionScheduler()

    var secondaryPlayer: ExoPlayer? = null
        private set
    private var secondaryPreparedWithParentalControl = false

    val crossfadeDuration: Int
        get() = service.preferences.getInt(crossfadeDurationKey, 3000)

    val crossfadeGapless: Boolean
        get() = service.preferences.getBoolean(crossfadeGaplessKey, false)

    val crossfadeEnabled: Boolean
        get() = service.preferences.getBoolean(crossfadeEnabledKey, false)

    private val secondaryPlayerListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            discardCrossfadePreparation()
        }
    }

    fun discardCrossfadePreparation() {
        crossfadePositionScheduler.cancel()
        val preload = secondaryPlayer ?: return
        secondaryPlayer = null
        preload.removeListener(secondaryPlayerListener)
        service.players.detachPlaybackObservers(preload)
        preload.release()
    }

    fun scheduleCrossfade() = armCrossfade(reusePendingPreparation = false)

    fun armCrossfade(reusePendingPreparation: Boolean) {
        if (isCrossfading() || service.players.currentPlayer == null) return
        val ownsPreviousSchedule = reusePendingPreparation && crossfadePositionScheduler.stillOwnsSchedule()
        val duration = crossfadeDuration
        val owner = service.player
        if (!canPrepare(owner, duration)) return discardCrossfadePreparation()
        val mediaDuration = owner.duration
        if (mediaDuration == C.TIME_UNSET || mediaDuration <= duration || (crossfadeGapless && service.player.isNextItemGapless())) {
            return discardCrossfadePreparation()
        }

        val trigger = mediaDuration - duration
        if (!ownsPreviousSchedule && owner.currentPosition >= trigger) return discardCrossfadePreparation()
        val currentIndex = owner.currentMediaItemIndex
        val repeatMode = owner.repeatMode
        val shuffle = owner.shuffleModeEnabled
        val next = if (repeatMode == Player.REPEAT_MODE_ONE) currentIndex else owner.nextMediaItemIndex
        if (next == C.INDEX_UNSET || currentIndex == C.INDEX_UNSET) return discardCrossfadePreparation()

        if (!ownsPreviousSchedule) discardCrossfadePreparation()
        val target = FadeTarget(owner, currentIndex, repeatMode, shuffle, next)
        val artwork = owner.getMediaItemAt(next).mediaMetadata.artworkUri?.toString()
        val profile = getActiveProfile(service)
        val stillOwnsFade = { ownsFade(owner, profile, target) }

        crossfadePositionScheduler.arm(
            scope = service.coroutineScope,
            triggerPosition = trigger,
            position = { owner.currentPosition },
            speed = { owner.playbackParameters.speed },
            isStillOwner = stillOwnsFade,
            prepareAudio = ::preloadCrossfade,
            prefetchArtwork = { prefetchArtwork(artwork) },
            beginFade = { startCrossfade(duration, stillOwnsFade) },
            onOwnershipLost = ::discardCrossfadePreparation,
        )
    }

    private fun ownsFade(owner: ExoPlayer, profile: String, target: FadeTarget): Boolean =
        service.player === owner && owner.isPlaying && !service.playbackLifecycle.isDestroying &&
            !listenTogetherGuestLock.value && getActiveProfile(service) == profile && target.matchesQueue()

    private fun canPrepare(owner: ExoPlayer, duration: Int): Boolean =
        !service.playbackLifecycle.isDestroying && !service.boundaries.sleepTimer.isArmedForTrackEnd &&
            crossfadeEnabled && duration > 0 && owner.isPlaying && !listenTogetherGuestLock.value

    private class FadeTarget(
        private val owner: ExoPlayer,
        private val currentIndex: Int,
        private val repeatMode: Int,
        private val shuffle: Boolean,
        private val next: Int,
    ) {
        private val timeline = owner.currentTimeline
        private val window = Timeline.Window()
        private fun Timeline.windowUidAt(index: Int): Any? =
            if (index in 0 until windowCount) getWindow(index, window).uid else null
        private val currentWindowUid = timeline.windowUidAt(currentIndex)
        private val nextWindowUid = timeline.windowUidAt(next)
        private fun ownsWindows(): Boolean {
            val updated = owner.currentTimeline
            return updated === timeline || (currentWindowUid != null && nextWindowUid != null &&
                updated.windowUidAt(currentIndex) == currentWindowUid && updated.windowUidAt(next) == nextWindowUid)
        }

        fun matchesQueue(): Boolean =
            owner.currentMediaItemIndex == currentIndex && owner.repeatMode == repeatMode &&
                owner.shuffleModeEnabled == shuffle &&
                (if (repeatMode == Player.REPEAT_MODE_ONE) currentIndex else owner.nextMediaItemIndex) == next &&
                ownsWindows()
    }

    private suspend fun prefetchArtwork(artwork: String?) {
        if (artwork == null) return
        try {
            withContext(NzikDispatchers.DATA) { ImageCacheFactory.preloadImage(artwork) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("PlayerServiceModern").w(error, "Could not preload crossfade artwork")
        }
    }

    private fun preloadCrossfade() {
        if (isCrossfading() || secondaryPlayer != null || hasRetiredPlayer()) return

        val currentIndex = service.player.currentMediaItemIndex
        if (currentIndex == C.INDEX_UNSET) return

        val nextIndex = if (service.player.repeatMode == Player.REPEAT_MODE_ONE) {
            currentIndex
        } else {
            service.player.nextMediaItemIndex
        }
        if (nextIndex == C.INDEX_UNSET) return

        secondaryPreparedWithParentalControl = service.preferences.getBoolean(parentalControlEnabledKey, false)
        secondaryPlayer = service.players.createCrossfadeExoPlayer()
        val secPlayer = secondaryPlayer ?: return
        secPlayer.addListener(secondaryPlayerListener)
        secPlayer.addAnalyticsListener(PlaybackStatsListener(false, service))

        val itemCount = service.player.mediaItemCount
        val items = mutableListOf<MediaItem>()
        for (i in 0 until itemCount) {
            items.add(service.player.getMediaItemAt(i))
        }

        secPlayer.setMediaItems(items, nextIndex, 0L)
        secPlayer.volume = 0f
        secPlayer.repeatMode = service.player.repeatMode
        secPlayer.shuffleModeEnabled = service.player.shuffleModeEnabled
        secPlayer.shuffleOrder = service.player.shuffleOrder
        secPlayer.playbackParameters = service.player.playbackParameters
        secPlayer.skipSilenceEnabled = service.player.skipSilenceEnabled

        secPlayer.playWhenReady = false
        secPlayer.prepare()
        service.players.crossfadeAudioDiagnostics.mark(secPlayer, "PRELOAD_PREPARED")
    }

    private suspend fun startCrossfade(armedDuration: Int, stillOwnsFade: () -> Boolean) {
        val secondary = secondaryPlayer ?: return
        val incoming = secondary.currentMediaItem
        val key = incoming?.playbackPolicyKey()
        if (key == null || !service.preferences.getBoolean(parentalControlEnabledKey, false)) {
            commit(armedDuration)
            return
        }

        try {
            publishWithCommittedPlaybackMarkers(listOf(key)) { markers ->
                if (secondaryPlayer !== secondary || !stillOwnsFade() || secondary.currentMediaItem !== incoming) {
                    return@publishWithCommittedPlaybackMarkers false
                }
                if (service.preferences.getBoolean(parentalControlEnabledKey, false) &&
                    incoming.blocksPreparedPlayback(markers, secondaryPreparedWithParentalControl)
                ) return@publishWithCommittedPlaybackMarkers false

                commit(armedDuration)
                true
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("PlayerServiceModern").w(error, "Could not verify the prepared playback marker")
        } finally {
            // A rearmed schedule can reuse this player while the canceled check unwinds.
            if (currentCoroutineContext().isActive && secondaryPlayer === secondary) discardCrossfadePreparation()
        }
    }

    fun cancelSchedule() = crossfadePositionScheduler.cancel()

    fun clearCommittedPlayer() {
        secondaryPlayer = null
    }

    fun detachPreparationListener(player: ExoPlayer) {
        player.removeListener(secondaryPlayerListener)
    }

    fun releaseUnconsumedPlayer() {
        secondaryPlayer?.let {
            it.removeListener(secondaryPlayerListener)
            it.stop()
            service.players.detachPlaybackObservers(it)
            it.release()
        }
        secondaryPlayer = null
    }
}
