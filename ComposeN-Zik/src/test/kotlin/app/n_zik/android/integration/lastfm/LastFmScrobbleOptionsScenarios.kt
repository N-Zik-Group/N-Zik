package app.n_zik.android.integration.lastfm

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent

import android.content.SharedPreferences
import io.mockk.coVerify
import io.mockk.every

import app.n_zik.lastfm.LastFm

@OptIn(ExperimentalCoroutinesApi::class)
internal class LastFmScrobbleOptionsScenarios(
    private val prefs: SharedPreferences,
    private val withManager: (suspend TestScope.(LastFmScrobbleManager) -> Unit) -> Unit,
    private val advanceClock: (Long) -> Unit,
) {

    fun `now playing off sends no NP but still scrobbles`() {
        every { prefs.getBoolean(isLastfmNowPlayingEnabledKey, true) } returns false
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)

            advanceTimeBy(30_000L)
            runCurrent()

            coVerify(exactly = 0) { LastFm.updateNowPlaying(any(), any(), any(), any()) }
            coVerify(exactly = 1) { LastFm.scrobble("Artist", "Title", 1000L, "Album", 60L) }
        }
    }

    fun `scrobble off sends NP but never scrobbles`() {
        every { prefs.getBoolean(isLastfmScrobbleEnabledKey, true) } returns false
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)

            advanceTimeBy(60_000L)
            runCurrent()

            coVerify(exactly = 1) { LastFm.updateNowPlaying("Artist", "Title", "Album", 60L) }
            coVerify(exactly = 0) { LastFm.scrobble(any(), any(), any(), any(), any()) }
        }
    }

    fun `both options off emit no LastFm requests`() {
        every { prefs.getBoolean(isLastfmNowPlayingEnabledKey, true) } returns false
        every { prefs.getBoolean(isLastfmScrobbleEnabledKey, true) } returns false
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)

            advanceTimeBy(60_000L)
            runCurrent()

            coVerify(exactly = 0) { LastFm.updateNowPlaying(any(), any(), any(), any()) }
            coVerify(exactly = 0) { LastFm.scrobble(any(), any(), any(), any(), any()) }
        }
    }

    fun `custom threshold and cap scrobble a 4 minute track at the cap`() {
        every { prefs.getInt(lastfmScrobbleThresholdPercentKey, 50) } returns 90
        every { prefs.getInt(lastfmMaxScrobbleDelaySecondsKey, 50) } returns 120
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 240_000L)

            advanceTimeBy(119_000L)
            runCurrent()
            coVerify(exactly = 0) { LastFm.scrobble(any(), any(), any(), any(), any()) }

            advanceTimeBy(1_000L)
            runCurrent()
            coVerify(exactly = 1) { LastFm.scrobble("Artist", "Title", 1000L, "Album", 240L) }
        }
    }

    fun `track below the configured minimum is never sent`() {
        every { prefs.getInt(lastfmMinTrackDurationSecondsKey, 30) } returns 60
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 40_000L)
            manager.onPlayingStateChanged(isPlaying = true, LastFmScrobbleMediaFixtures.onlineItem(), 40_000L)

            advanceTimeBy(60_000L)
            runCurrent()

            coVerify(exactly = 0) { LastFm.updateNowPlaying(any(), any(), any(), any()) }
            coVerify(exactly = 0) { LastFm.scrobble(any(), any(), any(), any(), any()) }
        }
    }

    fun `config change recalculates the pending delay from now without duplicating NP`() {
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)

            advanceTimeBy(10_000L)
            advanceClock(10_000L)
            every { prefs.getInt(lastfmScrobbleThresholdPercentKey, 50) } returns 90
            manager.onConfigChanged()

            // New delay: min(90% of 60s, 50s cap) = 50s from the change
            advanceTimeBy(49_000L)
            runCurrent()
            coVerify(exactly = 0) { LastFm.scrobble(any(), any(), any(), any(), any()) }

            advanceTimeBy(1_000L)
            runCurrent()
            coVerify(exactly = 1) { LastFm.scrobble("Artist", "Title", 1000L, "Album", 60L) }
            coVerify(exactly = 1) { LastFm.updateNowPlaying(any(), any(), any(), any()) }
        }
    }

    fun `config change above the track duration cancels the timer`() {
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 40_000L)

            advanceTimeBy(5_000L)
            advanceClock(5_000L)
            every { prefs.getInt(lastfmMinTrackDurationSecondsKey, 30) } returns 60
            manager.onConfigChanged()

            advanceTimeBy(120_000L)
            runCurrent()

            coVerify(exactly = 1) { LastFm.updateNowPlaying(any(), any(), any(), any()) }
            coVerify(exactly = 0) { LastFm.scrobble(any(), any(), any(), any(), any()) }
        }
    }

    fun `disabling scrobble mid-track cancels the pending scrobble`() {
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)

            advanceTimeBy(10_000L)
            advanceClock(10_000L)
            every { prefs.getBoolean(isLastfmScrobbleEnabledKey, true) } returns false
            manager.onConfigChanged()

            advanceTimeBy(120_000L)
            runCurrent()

            coVerify(exactly = 1) { LastFm.updateNowPlaying(any(), any(), any(), any()) }
            coVerify(exactly = 0) { LastFm.scrobble(any(), any(), any(), any(), any()) }
        }
    }

    fun `config change never re-sends now playing`() {
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)

            advanceTimeBy(5_000L)
            advanceClock(5_000L)
            every { prefs.getBoolean(isLastfmNowPlayingEnabledKey, true) } returns false
            manager.onConfigChanged()

            advanceTimeBy(60_000L)
            runCurrent()

            coVerify(exactly = 1) { LastFm.updateNowPlaying(any(), any(), any(), any()) }
            coVerify(exactly = 1) { LastFm.scrobble(any(), any(), any(), any(), any()) }
        }
    }

    fun `config change while paused recomputes the delay and the scrobble fires once`() {
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)
            advanceTimeBy(10_000L)
            advanceClock(10_000L)
            manager.onPlayingStateChanged(isPlaying = false, LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)

            advanceClock(10_000L)
            every { prefs.getInt(lastfmScrobbleThresholdPercentKey, 50) } returns 90
            manager.onConfigChanged()

            advanceClock(10_000L)
            manager.onPlayingStateChanged(isPlaying = true, LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)
            // New delay: min(90% of 60s, 50s cap) = 50s from the resume
            advanceTimeBy(49_000L)
            runCurrent()
            coVerify(exactly = 0) { LastFm.scrobble(any(), any(), any(), any(), any()) }

            advanceTimeBy(1_000L)
            runCurrent()
            coVerify(exactly = 1) { LastFm.scrobble("Artist", "Title", 1000L, "Album", 60L) }
            coVerify(exactly = 1) { LastFm.updateNowPlaying(any(), any(), any(), any()) }
        }
    }

    fun `re-enabling scrobble mid-track does not scrobble the current track`() {
        every { prefs.getBoolean(isLastfmScrobbleEnabledKey, true) } returns false
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 60_000L)

            advanceTimeBy(5_000L)
            advanceClock(5_000L)
            every { prefs.getBoolean(isLastfmScrobbleEnabledKey, true) } returns true
            manager.onConfigChanged()

            advanceTimeBy(120_000L)
            runCurrent()

            coVerify(exactly = 1) { LastFm.updateNowPlaying(any(), any(), any(), any()) }
            coVerify(exactly = 0) { LastFm.scrobble(any(), any(), any(), any(), any()) }
        }
    }

    fun `lowering the min duration makes an idle track eligible when it starts playing`() {
        every { prefs.getInt(lastfmMinTrackDurationSecondsKey, 30) } returns 30
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 20_000L)
            advanceTimeBy(1_000L)
            advanceClock(1_000L)
            runCurrent()
            coVerify(exactly = 0) { LastFm.updateNowPlaying(any(), any(), any(), any()) }

            every { prefs.getInt(lastfmMinTrackDurationSecondsKey, 30) } returns 10
            manager.onConfigChanged()
            manager.onPlayingStateChanged(isPlaying = true, LastFmScrobbleMediaFixtures.onlineItem(), 20_000L)

            coVerify(exactly = 1) { LastFm.updateNowPlaying("Artist", "Title", "Album", 20L) }
            advanceTimeBy(10_000L)
            runCurrent()
            coVerify(exactly = 1) { LastFm.scrobble("Artist", "Title", 1001L, "Album", 20L) }
        }
    }

    fun `lowering the min duration mid-play starts the currently playing track`() {
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 20_000L)
            manager.onPlayingStateChanged(isPlaying = true, LastFmScrobbleMediaFixtures.onlineItem(), 20_000L)
            advanceTimeBy(1_000L)
            advanceClock(1_000L)
            runCurrent()
            coVerify(exactly = 0) { LastFm.updateNowPlaying(any(), any(), any(), any()) }

            every { prefs.getInt(lastfmMinTrackDurationSecondsKey, 30) } returns 10
            manager.onConfigChanged()

            coVerify(exactly = 1) { LastFm.updateNowPlaying("Artist", "Title", "Album", 20L) }
            advanceTimeBy(10_000L)
            runCurrent()
            coVerify(exactly = 1) { LastFm.scrobble("Artist", "Title", 1001L, "Album", 20L) }
        }
    }

    fun `lowering the min duration mid-play with scrobble off sends now playing only`() {
        every { prefs.getBoolean(isLastfmScrobbleEnabledKey, true) } returns false
        withManager { manager ->
            manager.onTrackTransition(LastFmScrobbleMediaFixtures.onlineItem(), 20_000L)
            manager.onPlayingStateChanged(isPlaying = true, LastFmScrobbleMediaFixtures.onlineItem(), 20_000L)
            advanceTimeBy(1_000L)
            advanceClock(1_000L)
            runCurrent()
            coVerify(exactly = 0) { LastFm.updateNowPlaying(any(), any(), any(), any()) }

            every { prefs.getInt(lastfmMinTrackDurationSecondsKey, 30) } returns 10
            manager.onConfigChanged()

            coVerify(exactly = 1) { LastFm.updateNowPlaying("Artist", "Title", "Album", 20L) }
            advanceTimeBy(30_000L)
            runCurrent()
            coVerify(exactly = 0) { LastFm.scrobble(any(), any(), any(), any(), any()) }
        }
    }
}
