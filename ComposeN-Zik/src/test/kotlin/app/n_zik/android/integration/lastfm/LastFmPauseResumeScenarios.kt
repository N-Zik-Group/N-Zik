package app.n_zik.android.integration.lastfm

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent

import io.mockk.coVerify

import app.n_zik.lastfm.LastFm

@OptIn(ExperimentalCoroutinesApi::class)
internal class LastFmPauseResumeScenarios(
    private val withManager: (suspend TestScope.(LastFmScrobbleManager) -> Unit) -> Unit,
    private val advanceClock: (Long) -> Unit,
) {

    fun `pause freezes the remaining delay and resume completes the scrobble`() {
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)
            advanceTimeBy(10_000L)
            advanceClock(10_000L)
            manager.onPlayingStateChanged(isPlaying = false, LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)

            advanceTimeBy(30_000L)
            runCurrent()
            coVerify(exactly = 0) { LastFm.scrobble(any(), any(), any(), any(), any()) }

            advanceClock(10_000L)
            manager.onPlayingStateChanged(isPlaying = true, LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)
            advanceTimeBy(20_000L)
            runCurrent()

            coVerify(exactly = 1) { LastFm.scrobble("Artist", "Title", 1000L, "Album", 60L) }
            coVerify(exactly = 1) { LastFm.updateNowPlaying(any(), any(), any(), any()) }
        }
    }

    fun `resume after full delay does not scrobble again`() {
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)
            advanceTimeBy(30_000L)
            runCurrent()
            coVerify(exactly = 1) { LastFm.scrobble(any(), any(), any(), any(), any()) }

            manager.onPlayingStateChanged(isPlaying = false, LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)
            manager.onPlayingStateChanged(isPlaying = true, LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)
            advanceTimeBy(60_000L)
            runCurrent()

            coVerify(exactly = 1) { LastFm.scrobble(any(), any(), any(), any(), any()) }
        }
    }

    fun `resuming with no remaining time does not scrobble`() {
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)
            advanceClock(30_000L)
            manager.onPlayingStateChanged(isPlaying = false, LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)
            manager.onPlayingStateChanged(isPlaying = true, LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)

            advanceTimeBy(60_000L)
            runCurrent()

            coVerify(exactly = 0) { LastFm.scrobble(any(), any(), any(), any(), any()) }
        }
    }

    fun `resume with unknown duration keeps the known one so the scrobble still fires`() {
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)
            advanceTimeBy(10_000L)
            advanceClock(10_000L)
            manager.onPlayingStateChanged(isPlaying = false, LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)

            // Stream still loading after a recovery seek: the resume callback
            // carries C.TIME_UNSET (-1); the tracked duration must be kept.
            advanceClock(10_000L)
            manager.onPlayingStateChanged(isPlaying = true, LastFmScrobbleMediaFixtures.onlineItem(), -1L)
            advanceTimeBy(20_000L)
            runCurrent()

            coVerify(exactly = 1) { LastFm.scrobble("Artist", "Title", 1000L, "Album", 60L) }
        }
    }
}
