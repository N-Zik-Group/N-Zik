package app.n_zik.android.playback.services.engine

import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.cache.hasCompleteStreamingEntry
import app.n_zik.android.playback.services.streaming.PlaybackRecoveryTarget
import app.n_zik.android.playback.services.streaming.PlaybackTransportLoadFailure
import app.n_zik.android.playback.services.streaming.streamUrlCache
import app.n_zik.android.R
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.exceptions.LoginRequiredException
import app.n_zik.android.playback.exceptions.UnmatchedSongException
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.controls.playNext

/** Owns delayed retries on the playback UI scope and the load policy's exhaustion signal. */
@UnstableApi
internal class PlaybackRetry(
    private val scope: CoroutineScope,
    private val currentPlayer: () -> ExoPlayer,
    private val currentCache: () -> Cache,
) {
    private val recoveryAttempts = mutableMapOf<String, Int>()
    private var lastRecoveryWindow: Any? = null
    private val exhaustedPlaybackLoad = AtomicReference<IOException?>()
    private val recentlyFailedSongs = mutableSetOf<String>()
    private var delayedPlaybackRetryJob: Job? = null

    fun handlePlaybackError(
        player: Player,
        context: Context,
        error: PlaybackException,
        currentMediaId: String?,
        playbackKey: String?,
        transportFailure: PlaybackTransportLoadFailure?,
        skipMediaOnError: () -> Boolean,
    ) {
        if (currentMediaId != null && hasExceededRetryLimit(currentMediaId)) {
            Timber.tag("PlayerServiceModern").w("Song $currentMediaId exceeded retry limit")
            markSongAsFailed(currentMediaId)
            if (player.playWhenReady && skipMediaOnError() && player.hasNextMediaItem()) {
                player.playNext()
            } else {
                player.pause()
            }
            return
        }

        if (error.cause.isFatalCustomException()) {
            val unmatchedCause = generateSequence<Throwable>(error) { it.cause }.firstOrNull { it is UnmatchedSongException }
            if (unmatchedCause != null) {
                Toaster.w(R.string.player_matching_required_message)
            }
            val loginCause = generateSequence<Throwable>(error) { it.cause }.firstOrNull { it is LoginRequiredException }
            if (loginCause != null) {
                val loginReason = loginCause.message?.removePrefix("Login required: ") ?: ""
                val isAgeRestricted = loginReason.contains("age", ignoreCase = true) ||
                    loginReason.contains("confirm your age", ignoreCase = true)
                val displayMessage = when {
                    isAgeRestricted -> context.getString(R.string.player_error_age_restricted_format, loginReason)
                    loginReason.isNotEmpty() -> context.getString(R.string.player_error_login_required_format, loginReason)
                    else -> context.getString(R.string.player_error_youtube_authentication)
                }
                Toaster.w(displayMessage)
                Timber.tag("PlayerServiceModern").w("LoginRequired: reason=$loginReason isAgeRestricted=$isAgeRestricted")
            }
            player.pause()
            return
        }

        val exhaustedLoad = consumeExhaustedLoad(error)
        if (retryTransport(error, transportFailure)) return
        if (retryRecoverable(error, currentMediaId, playbackKey, transportFailure, exhaustedLoad)) {
            Toaster.w(R.string.network_stream_retrying_playback)
            return
        }

        // Non-recoverable, non-network error: only skip if the option is ON
        if (!player.playWhenReady || !skipMediaOnError() || !player.hasNextMediaItem()) {
            if (exhaustedLoad) player.pause()
            Toaster.e(R.string.player_error_unknown)
            return
        }

        // Clean up recovery counter for the track we're about to skip
        currentMediaId?.let(::clearAttempts)

        val prev = player.currentMediaItem ?: return
        player.playNext()

        Toaster.i(
            context.getString(
                R.string.player_song_playback_error_format,
                prev.mediaMetadata.title
            )
        )
    }

    fun onItemTransition(recoveryWindow: Any?, mediaItem: MediaItem?, reason: Int) {
        if (recoveryWindow != lastRecoveryWindow || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
            lastRecoveryWindow = recoveryWindow
            mediaItem?.mediaId?.let { recoveryAttempts.remove(it) }
        }
    }

    fun recordExhaustedLoad(error: IOException) {
        exhaustedPlaybackLoad.set(error)
    }

    fun consumeExhaustedLoad(error: PlaybackException): Boolean =
        exhaustedPlaybackLoad.get()?.let { failure ->
            generateSequence<Throwable>(error) { it.cause }.take(16).any { it === failure } &&
                exhaustedPlaybackLoad.compareAndSet(failure, null)
        } == true

    fun retryTransport(error: PlaybackException, transportFailure: PlaybackTransportLoadFailure?): Boolean {
        if (transportFailure != null) {
            val target = PlaybackRecoveryTarget.capture(currentPlayer(), error)
            if (target != null && transportFailure.shouldRetry()) {
                Timber.tag("PlayerServiceModern").w("Retrying after %s audio transport failed", transportFailure.kind)
                scheduleRetry(target, RETRY_DELAY_MS)
                return true
            }
        }
        return false
    }

    fun retryRecoverable(
        error: PlaybackException,
        currentMediaId: String?,
        playbackKey: String?,
        transportFailure: PlaybackTransportLoadFailure?,
        exhaustedLoad: Boolean,
    ): Boolean {
        // Recoverable errors: specialized handling per error type
        val recoverableErrors = listOf(
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            PlaybackException.ERROR_CODE_REMOTE_ERROR,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
        )

        if (!exhaustedLoad && error.errorCode in recoverableErrors && currentMediaId != null) {
            val attempts = recoveryAttempts.getOrDefault(currentMediaId, 0)

            if (attempts < MAX_RECOVERY_ATTEMPTS) {
                recoveryAttempts[currentMediaId] = attempts + 1
                Timber.tag("PlayerServiceModern").e(
                    "Playback recovery %d/%d for %s", attempts + 1, MAX_RECOVERY_ATTEMPTS, error.errorCodeName,
                )

                when {
                    // A media response only describes the signed stream request.
                    error.isExpiredUrlError() -> {
                        // The source invalidated the exact rejected URL. Reprepare at the saved timestamp.
                        Timber.tag("PlayerServiceModern").d("Preparing after media HTTP %s for %s", getHttpResponseCode(error), playbackKey)
                    }

                    transportFailure == null && isRangeNotSatisfiableError(error) -> {
                        Timber.tag("PlayerServiceModern").d("Handling 416 range error for $currentMediaId - retrying from position 0")
                        performAggressiveCacheClear(currentMediaId)
                    }

                    isAudioRendererError(error) -> {
                        Timber.tag("PlayerServiceModern").d("Handling audio renderer error for $currentMediaId - extra delay")
                        streamUrlCache.invalidate(playbackKey ?: currentMediaId)
                    }

                    transportFailure == null && isFileNotFoundError(error) -> {
                        Timber.tag("PlayerServiceModern").d("Handling file-not-found error for $currentMediaId")
                        performAggressiveCacheClear(currentMediaId)
                    }

                    // Resolver, representation and generic failures can retry without discarding audio.
                    else -> streamUrlCache.invalidate(playbackKey ?: currentMediaId)
                }

                val retryDelay = if (isAudioRendererError(error)) RETRY_DELAY_MS * 3 else RETRY_DELAY_MS

                // 416 and file-not-found: seek to 0 to avoid range issues
                val seekToZero = transportFailure == null && (isRangeNotSatisfiableError(error) || isFileNotFoundError(error))

                PlaybackRecoveryTarget.capture(currentPlayer(), error)?.let { target ->
                    scheduleRetry(target, retryDelay, seekToStart = seekToZero)
                    return true
                }
            } else {
                Timber.tag("PlayerServiceModern").e("onPlayerError recovery exhausted ($MAX_RECOVERY_ATTEMPTS attempts) for $currentMediaId")
                recoveryAttempts.remove(currentMediaId)
            }
        }
        return false
    }

    fun clearAttempts(mediaId: String) {
        recoveryAttempts.remove(mediaId)
    }

    fun cancel() {
        delayedPlaybackRetryJob?.cancel()
        delayedPlaybackRetryJob = null
    }

    private fun scheduleRetry(target: PlaybackRecoveryTarget, delayMs: Long, seekToStart: Boolean = false) {
        delayedPlaybackRetryJob = scope.launch(NzikDispatchers.UI) {
            delay(delayMs)
            delayedPlaybackRetryJob = null
            target.retry(currentPlayer(), seekToStart = seekToStart)
        }
    }

    fun hasExceededRetryLimit(mediaId: String): Boolean {
        val currentRetries = recoveryAttempts.getOrDefault(mediaId, 0)
        return currentRetries >= MAX_RETRY_PER_SONG || mediaId in recentlyFailedSongs
    }

    fun markSongAsFailed(mediaId: String) {
        recentlyFailedSongs.add(mediaId)
        recoveryAttempts.remove(mediaId)
    }

    private fun performAggressiveCacheClear(mediaId: String) {
        Timber.tag("PlayerServiceModern").d("Performing aggressive cache clear for $mediaId")
        streamUrlCache.invalidate(mediaId)
        try {
            val cache = currentCache()
            StreamingCacheReaders.reserveIdle(cache, setOf(mediaId))?.use {
                synchronized(cache) {
                    if (currentCache() === cache && !cache.hasCompleteStreamingEntry(mediaId)) {
                        cache.removeResource(mediaId)
                        Timber.tag("PlayerServiceModern").d("Cleared incomplete player cache for $mediaId")
                    }
                }
            }
        } catch (e: Exception) {
            Timber.tag("PlayerServiceModern").w(e, "Failed to clear player cache for $mediaId")
        }
        try {
            MyDownloadHelper.songUrlCache.invalidate(mediaId)
            Timber.tag("PlayerServiceModern").d("Cleared download URL cache for $mediaId")
        } catch (e: Exception) {
            Timber.tag("PlayerServiceModern").w(e, "Failed to clear download URL cache for $mediaId")
        }
    }

    private companion object {
        const val MAX_RECOVERY_ATTEMPTS = 3
        const val MAX_RETRY_PER_SONG = 3
        const val RETRY_DELAY_MS = 1000L
    }
}
