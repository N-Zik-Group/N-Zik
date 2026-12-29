package app.n_zik.android.feature.player.screen.components.video

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.feature.player.screen.components.clips.ClipSession
import app.n_zik.android.feature.player.screen.components.clips.prepareClip
import app.n_zik.android.playback.services.engine.isExpiredUrlError
import app.n_zik.android.playback.services.sabr.SabrBootstrapExpiredException
import app.n_zik.android.playback.services.video.PlayerVideoStream

@OptIn(UnstableApi::class)
internal class PlayerClipPlayback(
    private val session: PlayerMusicVideo,
    private val audio: Player,
    private val clip: ClipSession,
    private val scope: CoroutineScope,
    private val visible: () -> Boolean,
) : Player.Listener {
    private lateinit var video: ExoPlayer
    private val driftPolicy = VideoDriftPolicy()
    private var heldPosition: Long? = null

    private fun currentClip() = visible() && session.selected && session.clip === clip &&
        session.player === video && audio.currentMediaItem?.mediaId == clip.mediaId

    override fun onRenderedFirstFrame() {
        if (!currentClip() || clip.renewing) return
        val rendered = clip.stream
        scope.launch {
            val valid = rendered.ownsSession()
            if (!currentClip() || clip.renewing || clip.stream !== rendered) return@launch
            if (!valid) {
                session.unavailable()
                return@launch
            }
            clip.confirmFrame()
            session.ready = true
            Timber.tag("PlayerMusicVideo").d("Rendered first frame (%s)", rendered.source.javaClass.simpleName)
        }
    }

    override fun onVideoSizeChanged(videoSize: VideoSize) {
        session.videoSize = videoSize
    }

    override fun onPlayerError(error: PlaybackException) {
        Timber.tag("PlayerMusicVideo").w("Video playback failed (%d)", error.errorCode)
        if (!currentClip() || clip.renewing) return
        val expired = generateSequence<Throwable>(error) { it.cause }.take(16)
            .filterIsInstance<SabrBootstrapExpiredException>().firstOrNull()
        session.ready = false
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            clip.recoverVideo(expired, ::currentClip, session::unavailable, error.isExpiredUrlError(), ::replaceStream)
        }
    }

    private fun replaceStream(replacement: PlayerVideoStream) {
        session.videoSize = VideoSize.UNKNOWN
        video.prepareClip(clip.mediaSource(), replacement, audio)
    }

    private fun synchronize(forceSeek: Boolean) {
        val audioPosition = audio.currentPosition.coerceAtLeast(0)
        val position = clip.stream.positionForAudio(audioPosition)
        val hold = clip.stream.holdsFrameAt(audioPosition)
        val alignBoundary = if (hold) heldPosition != position else heldPosition != null
        heldPosition = position.takeIf { hold }
        val nowMs = SystemClock.elapsedRealtime()
        val driftMs = position - video.currentPosition
        val audioPlaying = audio.isPlaying && !hold
        val canCatchUp = audioPlaying && video.playbackState == Player.STATE_READY
        val seek = driftPolicy.seekFor(nowMs, driftMs, canCatchUp, forceSeek, alignBoundary)
        val audioParameters = audio.playbackParameters
        if (seek != VideoSeek.None) {
            clip.onSeek(nowMs)
            video.seekTo(position)
            driftPolicy.didSeek(nowMs, seek)
            video.playbackParameters = audioParameters
        } else {
            val correction = videoSpeedCorrection(driftMs, canCatchUp)
            video.playbackParameters = audioParameters.withSpeed(audioParameters.speed * (1f + correction))
        }
        video.playWhenReady = audioPlaying
    }

    private val audioListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (player.currentMediaItem?.mediaId != clip.mediaId) {
                video.pause()
                return
            }
            val paused = events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) && !player.playWhenReady
            synchronize(paused || events.contains(Player.EVENT_POSITION_DISCONTINUITY))
        }
    }

    suspend fun play(context: Context) {
        video = ExoPlayer.Builder(context.applicationContext).build()
        try {
            video.volume = 0f
            video.trackSelectionParameters = video.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
            video.addListener(this)
            audio.addListener(audioListener)
            video.playbackParameters = audio.playbackParameters
            session.player = video
            session.resumeClip(clip)
            video.prepareClip(clip.mediaSource(), clip.stream, audio)
            maintainPlayback()
        } finally {
            audio.removeListener(audioListener)
            video.removeListener(this)
            if (session.player === video) {
                session.ready = false
                session.player = null
                if (session.clip === clip) session.suspendClip()
                session.videoSize = VideoSize.UNKNOWN
                session.sourceRect = null
            }
            video.release()
        }
    }

    private suspend fun maintainPlayback() {
        var lastCheck = SystemClock.elapsedRealtime()
        while (true) {
            delay(if (clip.stream.hasMappedSegments && audio.isPlaying) 100L else 750L)
            if (!currentClip()) break
            val now = SystemClock.elapsedRealtime()
            if (clip.firstFrameTimedOut(now, session.ready)) {
                clip.recoverVideo(null, ::currentClip, session::unavailable, prepare = ::replaceStream)
                if (!currentClip()) break
            }
            if (now - lastCheck >= 750L) {
                lastCheck = now
                if (!ownsStream()) break
            }
            synchronize(forceSeek = false)
        }
    }

    private suspend fun ownsStream(): Boolean {
        val valid = clip.stream.ownsSession()
        if (!currentClip()) return false
        if (!valid) session.unavailable()
        return valid
    }
}
