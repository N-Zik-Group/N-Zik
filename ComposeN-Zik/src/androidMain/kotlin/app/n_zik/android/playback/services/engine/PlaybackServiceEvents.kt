package app.n_zik.android.playback.services.engine

import androidx.core.content.edit
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlaybackStats
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.data.settings.queueLoopTypeKey
import app.n_zik.android.data.settings.skipMediaOnErrorKey
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.core.media.options.ImageQualityFormat
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.core.media.options.downloadQualityFormatKey
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.artwork.SessionArtworkPlayer
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG
import app.n_zik.android.playback.services.diagnostics.discontinuityReasonName
import app.n_zik.android.playback.services.history.PlayerLastFmScrobbling
import app.n_zik.android.playback.services.history.recordPlaybackStatsHistory
import app.n_zik.android.playback.services.integrations.PlaybackDiscordPresence
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.metadata.persistCurrentPlaybackMetadata
import app.n_zik.android.playback.services.metadata.persistMissingPlaybackDuration
import app.n_zik.android.playback.services.streaming.playbackWindowUid
import app.n_zik.android.playback.services.transport.currentSleepTimerWindow
import app.n_zik.android.playback.utils.isSmartShuffleRecommendation
import app.n_zik.android.playback.utils.spreadSmartShuffleRecommendations
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.controls.awaitCollectionSelection

@UnstableApi
internal class PlaybackServiceEvents(
    private val service: PlayerServiceModern,
) {
    val discordPresence = PlaybackDiscordPresence(
        context = service,
        coroutineScope = service.coroutineScope,
        currentPlayer = { service.player },
        preferences = { service.preferences },
        encryptedPreferences = { service.encryptedPreferences },
    )
    val lastFmScrobbling = PlayerLastFmScrobbling(service) { service.encryptedPreferences }
    private var lastPlaybackSpeed = 1.0f

    fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (!playWhenReady) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) service.routes.onAudioFocusLost()
            service.recovery.offlinePlaybackRecovery.cancel()
            service.recovery.playbackRetry.cancel()
            if (reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                service.player.playbackState == Player.STATE_BUFFERING && !service.recovery.currentMediaIsLocal &&
                !service.policy.refreshingPlaybackSources &&
                !listenTogetherGuestLock.value
            ) {
                service.recovery.stoppedWhileBuffering = service.player
                service.player.stop()
            }
        } else if (service.recovery.stoppedWhileBuffering === service.player) {
            service.recovery.stoppedWhileBuffering = null
            if (service.player.playbackState == Player.STATE_IDLE && service.player.mediaItemCount > 0) service.player.prepare()
        }
        if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
            if (!service.boundaries.sleepTimer.isArmedForTrackEnd || !service.boundaries.sleepTimer.reachedTrackEnd(service.boundaries.currentSleepTimerWindow())) {
                service.boundaries.scheduleTrackBoundaryResume()
            }
        } else {
            service.boundaries.trackBoundaryPause.cancel()
        }
        service.preferencesOwner.maybeSavePlayerQueue()
    }

    fun onRepeatModeChanged(repeatMode: Int) {
        if (service.policy.refreshingPlaybackSources) return
        service.boundaries.refreshTrackBoundaryPause()
        service.preparation.scheduleCrossfade()
        service.notifications.updateDefaultNotification()
        service.preferences.edit {
            putEnum(queueLoopTypeKey, QueueLoopType.from(repeatMode))
        }
    }

    fun onPlaybackStatsReady(
        eventTime: AnalyticsListener.EventTime,
        playbackStats: PlaybackStats
    ) {
        try {
            recordPlaybackStatsHistory(service, service.coroutineScope, eventTime, playbackStats)
        } catch (e: Exception) {
            Timber.tag("PlayerServiceModern").e(e, "Error in onPlaybackStatsReady")
        }
    }

    fun publishCurrentMediaItem(mediaItem: MediaItem?) {
        service.currentMediaItem.value = mediaItem
        service.updateDownloadedState()
    }

    fun refreshCurrentTrackIdentity(item: MediaItem?, sessionPlayer: SessionArtworkPlayer? = null) {
        val previous = service.currentMediaItem.value
        if (item == null || item === previous || item.mediaId != previous?.mediaId) return
        publishCurrentMediaItem(item)
        sessionPlayer?.refreshTrackIdentity()
        service.updateWidgets()
        discordPresence.refreshTrackIdentity(item)
        lastFmScrobbling.onTrackMetadataChanged(item)
    }

    private fun updateMediaAccess(mediaItem: MediaItem?) {
        val wasLocal = service.recovery.currentMediaIsLocal
        service.recovery.currentMediaIsLocal = mediaItem?.isLocal == true
        val hasMedia = mediaItem != null
        if ((wasLocal != service.recovery.currentMediaIsLocal || hasMedia != (service.currentMediaItem.value != null)) &&
            service.session.hasSession
        ) {
            service.session.refreshAccessCommands()
            service.notifications.updateDefaultNotification()
        }
    }

    fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        service.routes.markRoute("MEDIA_TRANSITION_$reason")
        service.recovery.offlinePlaybackRecovery.resetOnlineRetry()
        if (service.boundaries.sleepTimer.isArmedForTrackEnd && service.boundaries.sleepTimer.trackChanged(service.boundaries.currentSleepTimerWindow(),
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)) {
            service.player.pause()
        }
        service.boundaries.trackBoundaryPause.cancel()
        service.recovery.offlinePlaybackRecovery.cancel()
        service.recovery.playbackRetry.cancel()
        service.boundaries.refreshTrackBoundaryPause()
        updateMediaAccess(mediaItem)
        if (!service.crossfade.isInternalCrossfadeSeek && (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK || reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)) {
            service.crossfade.cancelCrossfadeAndReset()
        }
        service.preparation.scheduleCrossfade()

        val audioQuality = service.audioQualityFormat
        val imageQuality = service.imageQualityFormat
        val downloadQuality = service.preferences.getEnum(downloadQualityFormatKey, DownloadQualityFormat.Auto)
        service.coroutineScope.launch(NzikDispatchers.DATA) {
            val networkQuality = NetworkQualityHelper.getCurrentNetworkQuality(service)
            val effectiveAudio = if (audioQuality == AudioQualityFormat.Auto) "Auto→$networkQuality" else audioQuality.name
            val effectiveImage = if (imageQuality == ImageQualityFormat.Auto) "Auto→$networkQuality" else imageQuality.name
            val effectiveDownload = if (downloadQuality == DownloadQualityFormat.Auto) "Auto→$networkQuality" else downloadQuality.name
            Timber.tag("NZik_Network").i("onMediaItemTransition - Network: $networkQuality | Audio: $effectiveAudio | Image: $effectiveImage | Download: $effectiveDownload")
        }

        service.recovery.playbackRetry.onItemTransition(service.player.playbackWindowUid(), mediaItem, reason)

        // A download can remain indexed after its files have been evicted.
        mediaItem?.let { item ->
            selfHealStaleDownloadEntry(service, item, service.downloadCache)
        }

        // Safety net: detect if ExoPlayer auto-advanced despite skipMediaOnError being OFF.
        // This should not happen with our fixes, but if it does, show a visible warning.
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
            && !service.preferences.getBoolean(skipMediaOnErrorKey, false)
            && service.player.playerError != null
        ) {
            Timber.tag("PlayerServiceModern").e("UNEXPECTED auto-skip detected with skipMediaOnError=OFF! error=${service.player.playerError?.errorCodeName}")
            Toaster.w(R.string.network_stream_unexpected_skip)
        }

        publishCurrentMediaItem(mediaItem)

        // Listen Together metadata must go through the resolver before it can enter the library.
        mediaItem?.takeUnless { ListenTogetherPlayerBridge.isListenTogetherItem(it) }?.let { item ->
            try {
                service.coroutineScope.launch(NzikDispatchers.DATA) {
                    persistCurrentPlaybackMetadata(item)
                }
            } catch (e: Exception) {
                Timber.tag("PlayerServiceModern").e(e, "Error in onMediaItemTransition DB insert")
            }
        }

        service.nzikRadio.showReminderIfNeeded()
        service.recovery.maybeRecoverPlaybackError()
        loadFromRadio(reason)
        service.widgets.refreshArtworkWidgets()

        val duration = service.player.duration
        val now = System.currentTimeMillis()
        discordPresence.onPlaybackEvent(mediaItem, duration, now)
        lastFmScrobbling.onTrackTransition(mediaItem, duration)
    }

    fun onTimelineChanged(reason: Int) {
        if (service.policy.refreshingPlaybackSources) return
        service.boundaries.refreshTrackBoundaryPause()
        service.preparation.armCrossfade(reusePendingPreparation = reason == Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
            service.preferencesOwner.persistentQueue.onPlaylistChanged()
            service.preferencesOwner.maybeSavePlayerQueue(saveEmpty = true)
            service.radioOrNull?.retryWhenQueueHasSpace()
        }
    }

    fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        service.notifications.updateDefaultNotification()
        val currentIndex = service.player.currentMediaItemIndex
        if (shuffleModeEnabled && currentIndex in 0 until service.player.mediaItemCount) {
            val remaining = (0 until service.player.mediaItemCount).filter { it != currentIndex }.shuffled()
            val distributed = spreadSmartShuffleRecommendations(remaining) { index ->
                service.player.getMediaItemAt(index).isSmartShuffleRecommendation
            }
            val order = IntArray(service.player.mediaItemCount) { index ->
                if (index == 0) currentIndex else distributed[index - 1]
            }
            service.player.setShuffleOrder(DefaultShuffleOrder(order, System.currentTimeMillis()))
        }
        service.boundaries.refreshTrackBoundaryPause()
        service.preparation.scheduleCrossfade()
    }

    @UnstableApi
    fun onIsPlayingChanged(isPlaying: Boolean) {
        service.routes.onPlayingChanged(isPlaying)
        if (isPlaying) service.recovery.offlinePlaybackRecovery.resetOnlineRetry()
        if (isPlaying) {
            fillPlayingQueue()
            service.preparation.scheduleCrossfade()
            service.widgets.startUpdates()
        } else {
            if (!service.crossfade.isCrossfading) service.preparation.discardCrossfadePreparation()
            service.widgets.stopUpdates()
        }

        val item = service.player.currentMediaItem
        val duration = service.player.duration
        val now = System.currentTimeMillis()
        discordPresence.onPlaybackEvent(item, duration, now, isPlaying)
        lastFmScrobbling.onPlayingStateChanged(isPlaying, item, duration)
    }

    /** Refreshes crossfade timing and Discord presence after a speed change. */
    fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
        if (playbackParameters.speed != lastPlaybackSpeed) {
            lastPlaybackSpeed = playbackParameters.speed
            service.preparation.armCrossfade(reusePendingPreparation = true)
            discordPresence.onPlaybackSpeedChanged(playbackParameters)
        }
    }

    fun onEvents(player: Player, events: Player.Events) {
        if (service.boundaries.sleepTimer.isArmedForTrackEnd && events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) &&
            player.playbackState == Player.STATE_ENDED) {
            service.boundaries.sleepTimer.reachedTrackEnd(service.boundaries.currentSleepTimerWindow())
        }
        if (events.contains(Player.EVENT_MEDIA_METADATA_CHANGED) && !events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
            refreshCurrentTrackIdentity(player.currentMediaItem)
        }
        if (events.containsAny(Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED)) {
            if (player.playbackState == Player.STATE_READY && player.playWhenReady && events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                Timber.tag("PlayerServiceModern").i("PLAYBACK OK - Streaming successfully [${player.currentMediaItem?.mediaMetadata?.title}]")
            }
            if (!player.playWhenReady) service.recovery.offlinePlaybackRecovery.cancel()
        }
        if (player.playbackState == Player.STATE_READY && events.containsAny(
                Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
            )
        ) {
            persistMissingPlaybackDuration(service, player, service.coroutineScope)
        }
        if (events.containsAny(
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_AVAILABLE_COMMANDS_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_TIMELINE_CHANGED,
            )
        ) {
            service.updateWidgets()
            service.boundaries.refreshMedley()
        }
    }

    private fun loadFromRadio(reason: Int) {
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) return
        val player = service.player
        if (player.mediaItemCount > 1) {
            service.nzikRadio.autoFillQueue()
        } else if (player.mediaItemCount == 1 && player.isPlaying) {
            // A ready-to-ready transition need not emit another isPlaying callback.
            fillPlayingQueue()
        }
    }

    private fun fillPlayingQueue() {
        val player = service.player
        service.coroutineScope.launch(NzikDispatchers.UI.immediate) {
            if (player.awaitCollectionSelection() && service.player === player && player.isPlaying) {
                service.radioOrNull?.onPlaybackStarted()
            }
        }
    }

    fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        Timber.tag("PlayerServiceModern").d("onPositionDiscontinuity oldPosition ${oldPosition.mediaItemIndex} newPosition ${newPosition.mediaItemIndex} reason $reason")
        Timber.tag(PLAYBACK_DIAG_TAG).d(
            "DISCONTINUITY old=%d@%d new=%d@%d reason=%s playerIdentity=%d",
            oldPosition.mediaItemIndex,
            oldPosition.positionMs,
            newPosition.mediaItemIndex,
            newPosition.positionMs,
            discontinuityReasonName(reason),
            System.identityHashCode(service.player),
        )

        if (!service.crossfade.isInternalCrossfadeSeek && (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT || reason == Player.DISCONTINUITY_REASON_SKIP)) {
            service.boundaries.trackBoundaryPause.cancel()
            service.crossfade.cancelCrossfadeAndReset()
        }

        if (reason == Player.DISCONTINUITY_REASON_SEEK) {
            service.preparation.scheduleCrossfade()
        }

        if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SKIP) {
            discordPresence.onSeekOrSkip()
        }
    }
}
