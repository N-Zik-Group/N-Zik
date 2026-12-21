package app.n_zik.android.feature.rewind.screen.audio

import java.util.Random
import kotlin.math.sqrt

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.n_zik.innertube.YtMusic
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.database.Database
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.streaming.createBackgroundMusicDataSourceFactory
import app.n_zik.android.core.uri.ExternalUris
import app.n_zik.android.core.coroutines.NzikDispatchers

/** Crossfade duration when the standby is ready at settle. */
const val REWIND_BGM_FADE_MS = 400L

/** Longer fade when the outgoing track has continued playing while the standby loads. */
const val REWIND_BGM_DELAYED_FADE_MS = 700L

/** Yield/mute state fades: the main player starts/stops, or the mute button flips. */
private const val REWIND_BGM_STATE_FADE_MS = 300L

/** The deck-exit fade-out before the players are released (no hard cut on back). */
private const val REWIND_BGM_RELEASE_FADE_MS = 400L

private const val REWIND_BGM_TAG = "RewindBackgroundMusic"
private const val REWIND_BGM_STATE_FADE_STEPS = 10
private const val REWIND_BGM_RELEASE_FADE_STEPS = 8

/** Looks up the album's first track locally before fetching metadata through [YtMusic]; a missing track falls back to the session pool. */
suspend fun albumTrackForBgm(albumId: String): String? = withContext(NzikDispatchers.DATA) {
    Database.songAlbumMapTable.allSongsOfDirect(albumId, limit = 1).firstOrNull()?.id
        ?: YtMusic.getAlbum(albumId.removePrefix(MODIFIED_PREFIX)).getOrNull()
            ?.songs?.firstOrNull()?.info?.endpoint?.videoId?.removePrefix(MODIFIED_PREFIX)
}

/** Uses the playback caches and parental controls while skipping metadata maintenance for Rewind. */
fun backgroundMusicDataSourceFactory(binder: PlayerServiceModern.Binder): DataSource.Factory =
    binder.service.createBackgroundMusicDataSourceFactory()

/** Crossfades the active and standby [ExoPlayer] instances; call [release] when the deck leaves composition. */
class RewindBackgroundMusicController(
    private val context: Context,
    private val dataSourceFactory: DataSource.Factory,
    private val isDownloaded: (String) -> Boolean,
    private val random: Random = Random()
) {
    private val scope = NzikDispatchers.fireAndForget(NzikDispatchers.UI + CoroutineName("RewindBgm"))

    private var playerA: ExoPlayer? = null
    private var playerB: ExoPlayer? = null
    private var activeIsA = true

    private var pool: List<Song> = emptyList()
    /** Card → content track id (null → pool roll); null before [start]. */
    private var contentTrack: (suspend (Int) -> String?)? = null
    /** Cards whose content track failed once: they roll from the pool for the deck (no retry loop). */
    private val failedContentPages = mutableSetOf<Int>()
    private var startedPeriod: Any? = null
    private var started = false

    /** Last settled card; -1 until [start]. */
    private var currentPage = -1
    /** Last settle time (valid or skipped; the debounce measures against every settle). */
    private var lastSettleAtMs = 0L
    /** The card whose track the standby is preparing/holding, or null while re-preparing. */
    private var standbyPreparedPage: Int? = null
    /** The card + track the standby actually holds (set right before the player's prepare). */
    private var standbyHold: StandbyHold? = null
    /** The in-flight track resolution (cancelled when the deck moves on). */
    private var standbyPrepareJob: Job? = null
    /** The card whose track the active player is playing (guard against same-card re-seeks). */
    private var activeTrackPage: Int? = null
    private var fadeJob: Job? = null
    /** The in-flight yield/mute state fade (v4: no hard cut on pause/resume/mute). */
    private var yieldJob: Job? = null
    /** Defers standby preparation to the end of the fade so replacing its media item cannot cut off the outgoing track. */
    private var deferredPreparePage: Int? = null

    private var muted = false
    private var targetVolume = 0.7f
    private var mainPlayerPlaying = false

    private val active: ExoPlayer? get() = if (activeIsA) playerA else playerB
    private val standby: ExoPlayer? get() = if (activeIsA) playerB else playerA

    /** Resumes an existing period with a refreshed resolver; a new period builds a pool and fades in its first track. */
    fun start(
        topSongs: List<Song>,
        contentTrack: suspend (Int) -> String?,
        period: Any
    ) {
        if (topSongs.isEmpty()) {
            Timber.tag(REWIND_BGM_TAG).i("Empty top-song pool: background music stays silent")
            return
        }
        this.contentTrack = contentTrack
        if (started && startedPeriod == period) {
            syncPlayback()
            return
        }
        pool = buildBackgroundPool(topSongs, isDownloaded, random = random)
        startedPeriod = period
        if (playerA == null) createPlayers() else resetPlayers()
        failedContentPages.clear()
        currentPage = 0
        lastSettleAtMs = SystemClock.elapsedRealtime()
        started = true
        prepareStandby(0)
    }

    /** Preloads [targetPage] before settling so a streamed track has time to become ready. */
    fun onScrollStarted(targetPage: Int) {
        if (!started) return
        prepareStandby(targetPage)
    }

    /** Swaps to an already prepared track even during debounce, which only blocks new loads. */
    fun onPageSettled(page: Int) {
        if (!started) return
        if (activeTrackPage == page) return // this card's track is already the active one
        val now = SystemClock.elapsedRealtime()
        val elapsed = if (lastSettleAtMs == 0L) Long.MAX_VALUE else now - lastSettleAtMs
        lastSettleAtMs = now
        currentPage = page
        val standby = standby ?: return
        // The standby must be READY *and* actually holding this page's track -
        // standbyPreparedPage alone would also match an in-flight (async) resolution
        if (standby.playbackState == Player.STATE_READY && standbyHold?.page == page) {
            doSwap(page)
            return
        }
        if (shouldSwitchTrack(elapsed)) {
            Timber.tag(REWIND_BGM_TAG).d("Standby miss on card $page — preparing its track, current keeps playing")
            prepareStandby(page)
        } else {
            Timber.tag(REWIND_BGM_TAG).d("Settle on card $page skipped (debounce) — no new load, current track continues")
        }
    }

    /** Fades background audio when the main player starts or stops. */
    fun onMainPlayerPlayingChanged(isPlaying: Boolean) {
        val decision = bgmYieldDecision(mainPlayerPlaying, isPlaying)
        mainPlayerPlaying = isPlaying
        val player = active
        when (decision) {
            BgmYieldDecision.PauseAll -> {
                Timber.tag(REWIND_BGM_TAG).i("Yield: main player started — background fades out and pauses")
                if (player != null && player.playWhenReady) {
                    fadeVolume(player, 0f, REWIND_BGM_STATE_FADE_MS) { player.playWhenReady = false }
                }
            }
            BgmYieldDecision.ResumeActive -> {
                Timber.tag(REWIND_BGM_TAG).i("Yield released: main player stopped — background fades back in")
                if (player != null && !muted) {
                    player.playWhenReady = true
                    fadeVolume(player, currentVolume(), REWIND_BGM_STATE_FADE_MS)
                }
            }
            BgmYieldDecision.None -> Unit
        }
    }

    /** Fades when the shared deck mute setting changes. */
    fun setMuted(muted: Boolean) {
        if (this.muted == muted) return
        this.muted = muted
        val player = active
        if (player != null) {
            if (muted) {
                if (player.playWhenReady) {
                    fadeVolume(player, 0f, REWIND_BGM_STATE_FADE_MS) { player.playWhenReady = false }
                }
            } else if (!mainPlayerPlaying) {
                player.playWhenReady = true
                fadeVolume(player, currentVolume(), REWIND_BGM_STATE_FADE_MS)
            }
        }
    }

    /** The deck volume slider (0..1 = 0-100 persisted). Immediate effect on the players. */
    fun setVolume(volume0to1: Float) {
        targetVolume = volume0to1.coerceIn(0f, 1f)
        syncPlayback()
    }

    /** Releases the players and scope after fading out any audible track. */
    fun release() {
        fadeJob?.cancel()
        fadeJob = null
        yieldJob?.cancel()
        yieldJob = null
        deferredPreparePage = null
        standbyPrepareJob?.cancel()
        standbyPrepareJob = null
        standbyPreparedPage = null
        standbyHold = null
        activeTrackPage = null
        pool = emptyList()
        contentTrack = null
        failedContentPages.clear()
        started = false
        startedPeriod = null
        scope.cancel()
        val outgoing = playerA
        val standbyPlayer = playerB
        playerA = null
        playerB = null
        val audible = outgoing?.takeIf { it.playWhenReady }
        if (audible == null) {
            outgoing?.release()
            standbyPlayer?.release()
        } else {
            val player = audible
            // Its own scope: the controller's scope is cancelled above, the fade must
            // outlive it
            NzikDispatchers.fireAndForget(NzikDispatchers.UI + CoroutineName("RewindBgmRelease")).launch {
                val stepMs = REWIND_BGM_RELEASE_FADE_MS / REWIND_BGM_RELEASE_FADE_STEPS
                for (i in 1..REWIND_BGM_RELEASE_FADE_STEPS) {
                    delay(stepMs)
                    player.volume = targetVolume * (1f - i / REWIND_BGM_RELEASE_FADE_STEPS.toFloat())
                }
                player.volume = 0f
                player.release()
                standbyPlayer?.release()
            }
        }
        Timber.tag(REWIND_BGM_TAG).d("Background music released (deck left)")
    }

    // ── Internals ─────────────────────────────────────────────────────────────────────

    private fun createPlayers() {
        // Only the ACTIVE player handles audio focus (v6): a standby that requests focus
        // the moment it starts playing mid-swap would steal it from the outgoing player,
//
        // and ExoPlayer would pause the outgoing on AUDIOFOCUS_LOSS; the crossfade
        // becomes a hard cut. The hand-over happens at the fade tail of [doSwap].
        playerA = createPlayer(handleFocus = true) // the initial active
        playerB = createPlayer(handleFocus = false) // the initial standby
        activeIsA = true
    }

    private fun createPlayer(handleFocus: Boolean): ExoPlayer {
        val player = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                // Spec 3 (renegotiation v1): only the ACTIVE background player handles
                // system audio focus; a phone call pauses it, focus gain resumes. The
//
                // standby is built without focus handling (v6; see [createPlayers]);
                // [doSwap] hands it over at the fade tail. No ping-pong with the main
//
                // player: the background only plays while it is idle, and the app-level
                // gate below is idempotent with the system pause.
                handleFocus
            )
            .setUsePlatformDiagnostics(false)
            .build()
        // A card may stay on screen longer than its track: loop it instead of going
        // silent (the per-card swap still takes over on the next settled card)
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.addListener(playerListener(player))
        return player
    }

    private fun resetPlayers() {
        fadeJob?.cancel()
        fadeJob = null
        deferredPreparePage = null
        standbyPreparedPage = null
        standbyHold = null
        standbyPrepareJob?.cancel()
        standbyPrepareJob = null
        activeTrackPage = null
        playerA?.stop()
        playerB?.stop()
    }

    private fun playerListener(player: ExoPlayer) = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) standbyBecameReady(player)
        }

        override fun onPlayerError(error: PlaybackException) {
            if (player === standby) standbyFailed(error) else activeFailed(error)
        }
    }

    /** Uses the session pool after a card's content track fails once, so it cannot retry the same broken track. */
    private suspend fun resolveTrackForPage(page: Int): StandbyHold? {
        if (page !in failedContentPages) {
            val contentId = runCatching { contentTrack?.invoke(page) }.getOrNull()
            if (contentId != null && contentId.isNotBlank()) {
                return StandbyHold(page, contentId, fromContent = true)
            }
        }
        val fallback = trackForPage(pool, page) ?: return null
        return StandbyHold(page, fallback.id, fromContent = false)
    }

    /** Cancels stale resolutions on page changes and defers media replacement until the outgoing player has faded out. */
    private fun prepareStandby(page: Int, fromFadeTail: Boolean = false) {
        val player = standby ?: return
        if (standbyPreparedPage == page) return // already preparing or holding this page's track
        if (!fromFadeTail && fadeJob?.isActive == true) {
            deferredPreparePage = page
            Timber.tag(REWIND_BGM_TAG).d("Standby prepare of card $page deferred — swap fade still running")
            return
        }
        standbyPreparedPage = page
        standbyPrepareJob?.cancel()
        standbyPrepareJob = scope.launch {
            val hold = resolveTrackForPage(page) ?: run {
                standbyPreparedPage = null
                return@launch
            }
            if (standbyPreparedPage != page) return@launch // the deck moved on — stale resolution
            player.setMediaItem(MediaItem.fromUri(ExternalUris.youtubeMusic(hold.trackId)))
            standbyHold = hold
            player.volume = 0f
            player.playWhenReady = false
            player.prepare()
        }
    }

    private fun standbyBecameReady(player: ExoPlayer) {
        if (player !== standby) return
        // The deck's last settled card is the ONLY track the standby may hand over:
        // fast navigation may have moved on while the load was in flight, so a stale
//
        // READY is ignored (the next settle / scroll-start re-targets the standby).
        // The hold must match the current card, whose track must not already be
//
        // active (v7: the preloaded track of a fast swipe lands immediately).
//
        val page = currentPage
        if (standbySwapPage(page, standbyHold?.page, activeTrackPage) != page) return
        // The track only became ready AFTER the settle (the current track kept playing
        // while it loaded): use the longer fade so the hand-over is a soft crossfade
//
        // between two tracks the user heard apart, not a switch (v5)
        doSwap(page, fadeMs = REWIND_BGM_DELAYED_FADE_MS)
    }

    /** Crossfades the players and hands over audio focus at the tail, then prepares the latest deferred page. */
    private fun doSwap(page: Int, fadeMs: Long = REWIND_BGM_FADE_MS) {
        val incoming = standby ?: return
        val outgoing = active ?: return
        // The track is the one the standby actually prepared (content or pool); not a
        // fresh pool roll, which could pick a different track than the prepared item
        val hold = standbyHold?.takeIf { it.page == page } ?: return
        activeTrackPage = page
        // The duration is known: the standby prepared the item before becoming ready
        val offset = startOffset(incoming.duration, isDownloaded(hold.trackId), random)
        incoming.seekTo(offset)
        incoming.volume = 0f
        activeIsA = !activeIsA
        incoming.playWhenReady = shouldPlay()
        fadeJob?.cancel()
        fadeJob = scope.launch {
            val steps = (fadeMs / 25L).coerceAtLeast(8L).toInt()
            val stepMs = fadeMs / steps
            for (i in 1..steps) {
                delay(stepMs)
                if (!isActive) break
                val progress = i / steps.toFloat()
                incoming.volume = currentVolume() * sqrt(progress)
                outgoing.volume = currentVolume() * sqrt(1f - progress)
            }
            incoming.volume = currentVolume()
            // The swap is over: hand the audio-focus handling to the new active player.
            // It deliberately started with focus handling OFF; requesting focus on
//
            // start would give the outgoing player AUDIOFOCUS_LOSS, hard-pausing it
//
            // and turning the crossfade into a cut (v6: "le fade marche pas au swap").
            // The old active gives up its handling first (it keeps playing until the
//
            // explicit pause below), then the new active takes over and requests it.
//
            outgoing.setAudioAttributes(outgoing.audioAttributes, false)
            incoming.setAudioAttributes(incoming.audioAttributes, true)
            outgoing.pause()
            outgoing.volume = 0f
            Timber.tag(REWIND_BGM_TAG).d("Swap done on card $page — focus handed to the new active player")
            standbyPreparedPage = null
            prepareStandby(fadeTailPreparePage(deferredPreparePage, page + 1), fromFadeTail = true)
            deferredPreparePage = null
        }
    }

    /** Drops a failed pool track or routes a failed content card to the pool for the rest of the session. */
    private fun standbyFailed(error: PlaybackException) {
        val page = standbyPreparedPage ?: return
        val hold = standbyHold?.takeIf { it.page == page }
        Timber.tag(REWIND_BGM_TAG).w(error, "Standby track failed (card $page, ${hold?.trackId}) — current track continues, next taken from the pool")
        standbyPreparedPage = null
        standbyHold = null
        if (hold != null) {
            if (hold.fromContent) failedContentPages.add(page)
            else pool = pool.filter { it.id != hold.trackId }
        }
        if (pool.isEmpty()) {
            Timber.tag(REWIND_BGM_TAG).i("Pool exhausted after standby failure: background music silent")
            return
        }
        // The failed load was for the card on screen: re-arm it (a different track after
        // the pool shrink / content-fail mark).
        //
        // A stale load (the deck moved on) is left alone; the next settle / scroll-start re-targets the standby (v7)
        if (page == currentPage) prepareStandby(currentPage)
    }

    /** Uses the standby to replace a failed track only when it holds the settled card. */
    private fun activeFailed(error: PlaybackException) {
        Timber.tag(REWIND_BGM_TAG).w(error, "Active track failed — replacing from the standby for card $currentPage")
        val standby = standby ?: return
        // Same guard as onPageSettled: the standby must actually hold this card's track
        if (standby.playbackState == Player.STATE_READY && standbyHold?.page == currentPage) {
            doSwap(currentPage)
        } else {
            prepareStandby(currentPage)
        }
    }

    private fun shouldPlay(): Boolean = started && !muted && !mainPlayerPlaying

    private fun currentVolume(): Float = if (muted) 0f else targetVolume

    private fun syncPlayback() {
        active?.playWhenReady = shouldPlay()
        active?.volume = currentVolume()
        standby?.playWhenReady = false
    }

    /** Applies the target volume immediately for a zero-length fade. */
    private fun fadeVolume(player: ExoPlayer, to: Float, ms: Long, onEnd: (() -> Unit)? = null) {
        yieldJob?.cancel()
        yieldJob = null
        if (ms <= 0L) {
            player.volume = to
            onEnd?.invoke()
            return
        }
        val from = player.volume
        yieldJob = scope.launch {
            val stepMs = ms / REWIND_BGM_STATE_FADE_STEPS
            for (i in 1..REWIND_BGM_STATE_FADE_STEPS) {
                delay(stepMs)
                if (!isActive) break
                player.volume = from + (to - from) * (i / REWIND_BGM_STATE_FADE_STEPS.toFloat())
            }
            player.volume = to
            onEnd?.invoke()
        }
    }

    /** The track the standby player holds for [page] ([fromContent]: content mapping vs pool roll). */
    private class StandbyHold(val page: Int, val trackId: String, val fromContent: Boolean)
}
