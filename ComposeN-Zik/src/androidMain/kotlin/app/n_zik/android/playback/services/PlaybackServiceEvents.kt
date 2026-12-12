package app.n_zik.android.playback.services

import androidx.core.content.edit
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlaybackStats
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.enums.AudioQualityFormat
import app.n_zik.android.enums.DownloadQualityFormat
import app.n_zik.android.enums.ImageQualityFormat
import app.n_zik.android.enums.QueueLoopType
import app.n_zik.android.enums.downloadQualityFormatKey
import app.n_zik.android.listentogether.ListenTogetherPlayerBridge
import app.n_zik.android.listentogether.listenTogetherGuestLock
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG
import app.n_zik.android.playback.services.diagnostics.discontinuityReasonName
import app.n_zik.android.playback.utils.isSmartShuffleRecommendation
import app.n_zik.android.playback.utils.spreadSmartShuffleRecommendations
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.encryptedPreferences
import app.n_zik.android.utils.getEnum
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.player.awaitCollectionSelection
import app.n_zik.android.utils.putEnum
import app.n_zik.android.utils.queueLoopTypeKey
import app.n_zik.android.utils.skipMediaOnErrorKey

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

    fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        service.recovery.offlinePlaybackRecovery.resetOnlineRetry()
        if (service.boundaries.sleepTimer.isArmedForTrackEnd && service.boundaries.sleepTimer.trackChanged(service.boundaries.currentSleepTimerWindow(),
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)) {
            service.player.pause()
        }
        service.boundaries.trackBoundaryPause.cancel()
        service.recovery.offlinePlaybackRecovery.cancel()
        service.recovery.playbackRetry.cancel()
        service.boundaries.refreshTrackBoundaryPause()
        // P16 (2026-10-23): refresh the main-thread locality snapshot read by the load gate.
        val wasLocal = service.recovery.currentMediaIsLocal
        service.recovery.currentMediaIsLocal = mediaItem?.isLocal == true
        if ((wasLocal != service.recovery.currentMediaIsLocal || (mediaItem == null) != (service.currentMediaItem.value == null)) &&
            service.session.hasSession
        ) {
            service.session.refreshAccessCommands()
            service.notifications.updateDefaultNotification()
        }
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

        // S2 (Phase 1 download fix, 2026-10-21): a track may be marked downloaded in
        // the index while its files were wiped by the OS/OEM (see DownloadValidator) -
        // [selfHealStaleDownloadEntry] re-checks the files at transition and removes
        // the stale index entry before the playback attempt; the transition still proceeds.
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
        if (isPlaying) service.recovery.offlinePlaybackRecovery.resetOnlineRetry()
        if (isPlaying) {
            val player = service.player
            service.coroutineScope.launch(NzikDispatchers.UI.immediate) {
                if (player.awaitCollectionSelection() && service.player === player && player.isPlaying) {
                    service.radioOrNull?.onPlaybackStarted()
                }
            }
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

    private fun loadFromRadio( reason: Int ) {
        val isRepeatTransition = reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
        if (!isRepeatTransition && service.player.mediaItemCount > 1) {
            service.nzikRadio.autoFillQueue()
        }
    }

    fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        Timber.tag("PlayerServiceModern").d("onPositionDiscontinuity oldPosition ${oldPosition.mediaItemIndex} newPosition ${newPosition.mediaItemIndex} reason $reason")
        // Issue #881 (gh-881): full discontinuity journal (spec S2) - positions in ms + the NAMED
        // reason (media3 1.10.1: SEEK=1, SEEK_ADJUSTMENT=2, … - the legacy line above prints the
        // raw int and the index only, which reads misleadingly).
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
