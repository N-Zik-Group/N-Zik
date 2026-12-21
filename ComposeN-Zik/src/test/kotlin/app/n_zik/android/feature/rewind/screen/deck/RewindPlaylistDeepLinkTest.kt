package app.n_zik.android.feature.rewind.screen.deck

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.app.intents.entry.consumeRewindPlaylistExtras
import app.n_zik.android.app.intents.entry.rewindPlaylistTargetFromIntent

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RewindPlaylistDeepLinkTest {
    private fun playlistIntentWith(playlistId: Long): Intent =
        Intent().apply { putExtra(RewindPlaylists.EXTRA_REWIND_PLAYLIST_ID, playlistId) }

    @Test
    fun playlistDeepLinkParsesThePlaylistId() {
        assertEquals(42L, rewindPlaylistTargetFromIntent(playlistIntentWith(42L)))
    }

    @Test
    fun nullIntentYieldsNoPlaylistTarget() {
        assertNull(rewindPlaylistTargetFromIntent(null))
    }

    @Test
    fun missingPlaylistExtraYieldsNoPlaylistTarget() {
        // A notification posted before the deep link shipped carries no extra: the tap
        // still opens the app, just without a forced playlist open.
        assertNull(rewindPlaylistTargetFromIntent(Intent()))
    }

    @Test
    fun nonPositivePlaylistIdsYieldNoPlaylistTarget() {
        assertNull(rewindPlaylistTargetFromIntent(playlistIntentWith(0L)))
        assertNull(rewindPlaylistTargetFromIntent(playlistIntentWith(-1L)))
    }

    @Test
    fun alreadyOpenedPlaylistReparsesNull() {
        val intent = playlistIntentWith(42L)
        assertEquals(42L, rewindPlaylistTargetFromIntent(intent))
        assertNull(rewindPlaylistTargetFromIntent(intent, lastConsumedId = 42L))
    }

    @Test
    fun playlistExtrasAreConsumedAndReparsesNull() {
        val intent = playlistIntentWith(42L).apply { putExtra(Intent.EXTRA_TEXT, "artist - song") }
        assertEquals(42L, rewindPlaylistTargetFromIntent(intent))
        consumeRewindPlaylistExtras(intent)
        assertNull(rewindPlaylistTargetFromIntent(intent))
        assertEquals("artist - song", intent.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun consumingANullPlaylistIntentDoesNotThrow() {
        consumeRewindPlaylistExtras(null)
    }
}
