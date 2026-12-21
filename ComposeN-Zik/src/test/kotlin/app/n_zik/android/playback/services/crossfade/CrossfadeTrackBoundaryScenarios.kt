@file:OptIn(ExperimentalCoroutinesApi::class)

package app.n_zik.android.playback.services.crossfade

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

import app.n_zik.android.playback.services.lifecycle.invokePlaybackMethod
import app.n_zik.android.playback.services.lifecycle.playbackField
import app.n_zik.android.playback.services.transport.PlaybackSleepTimer
import app.n_zik.android.playback.services.transport.PlaybackSleepTimerControls
import app.n_zik.android.playback.services.transport.TrackBoundaryPause
import app.n_zik.android.feature.player.options.PauseBetweenSongs
import app.n_zik.android.data.settings.crossfadeEnabledKey
import app.n_zik.android.data.settings.pauseBetweenSongsKey
import app.n_zik.android.data.settings.preferences

internal fun PlayerServiceModernCrossfadeAudioSessionTest.trackEndTimerSuppressesCrossfade(scope: CoroutineScope) {
    val current = this.Target("A", 41)
    val next = this.Target("B", 42)
    configureScheduledCrossfade(current, next)
    every { playbackPlayers.createCrossfadeExoPlayer() } returns next.player
    val timeline = SinglePeriodTimeline(100_000_000L, true, false, false, null,
        requireNotNull(current.player.currentMediaItem))
    every { current.player.currentTimeline } returns timeline
    every { current.player.currentPosition } returns 96_000L
    val timer = PlaybackSleepTimer(scope)
    playbackField(service.boundaries, "sleepTimer").set(service.boundaries, timer)
    playbackField(service.boundaries, "sleepTimerControls").set(
        service.boundaries,
        PlaybackSleepTimerControls(
            context = service,
            timer = timer,
            currentPlayer = { service.player },
            currentNotificationManager = { null },
            cancelBoundaryPause = { service.boundaries.trackBoundaryPause.cancel() },
            refreshBoundary = { invokePlaybackMethod(service.boundaries, "refreshSleepTimerBoundary") },
            stopPlaybackService = { error("The track-end fixture must not shut down the process") },
        ),
    )
    val binder = service.Binder()
    binder.startSleepTimerAtTrackEnd()
    verify { current.player.pauseAtEndOfMediaItems = true }
    assertEquals(4_000L, binder.sleepTimerMillisLeft.value)
    scheduler.advanceTimeBy(6_000L)
    scheduler.runCurrent()
    verify(exactly = 0) { next.player.prepare() }
    assertTrue(timer.isArmedForTrackEnd)

    // Exercise the service's Media3 callback without invoking the production process shutdown.
    var expired = false
    val window = timeline.getWindow(0, Timeline.Window()).uid
    timer.startAtTrackEnd(window, 4_000L, { 4_000L }, { expired = true }, { error("Canceled shutdown") })
    service.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
    scheduler.runCurrent()
    assertFalse(expired)
    service.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
    scheduler.runCurrent()
    assertTrue(expired)
    binder.cancelSleepTimer()
    verify { current.player.pauseAtEndOfMediaItems = false }
    assertFalse(timer.isArmedForTrackEnd)
}

internal fun PlayerServiceModernCrossfadeAudioSessionTest.repeatOneResumesAfterBoundaryPause(scope: CoroutineScope) {
    val current = this.Target("A", 41).apply { readyToPlay = false }
    configureScheduledCrossfade(current)
    playbackField(service.boundaries, "trackBoundaryPause").set(service.boundaries, TrackBoundaryPause(scope))
    every { current.player.repeatMode } returns Player.REPEAT_MODE_ONE
    every { current.player.nextMediaItemIndex } returns C.INDEX_UNSET
    every { current.player.currentTimeline } returns SinglePeriodTimeline(
        100_000_000L, true, false, false, null, requireNotNull(current.player.currentMediaItem)
    )
    val preferences = service.preferences
    preferences.edit().putBoolean(crossfadeEnabledKey, false)
        .putString(pauseBetweenSongsKey, PauseBetweenSongs.`5`.name).commit()
    service.onSharedPreferenceChanged(preferences, pauseBetweenSongsKey)
    verify { current.player.pauseAtEndOfMediaItems = true }

    service.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
    scheduler.advanceTimeBy(4_999L)
    scheduler.runCurrent()
    verify(exactly = 0) { current.player.play() }

    scheduler.advanceTimeBy(1L)
    scheduler.runCurrent()
    verify(exactly = 1) { current.player.play() }
}
