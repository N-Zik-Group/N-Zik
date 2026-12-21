package app.n_zik.android.design.icons

import androidx.media3.common.Player
import androidx.media3.exoplayer.offline.Download
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.feature.player.options.NotificationButtons

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NotificationButtonsStateIconOffMainTest {
    private fun icon(
        button: NotificationButtons,
        likedState: Long? = null,
        // "No download in progress" state - PlayerServiceModern.currentSongStateDownload
        // defaults to / falls back to STATE_STOPPED.
        downloadState: Int = Download.STATE_STOPPED,
        repeatMode: Int = Player.REPEAT_MODE_OFF,
        shuffleMode: Boolean = false
    ): Int = button.getStateIcon(button, likedState, downloadState, repeatMode, shuffleMode)

    @Test
    fun `shuffle icon follows shuffle state`() {
        assertEquals(R.drawable.shuffle, icon(NotificationButtons.Shuffle, shuffleMode = false))
        assertEquals(R.drawable.shuffle_filled, icon(NotificationButtons.Shuffle, shuffleMode = true))
    }

    @Test
    fun `repeat icon follows repeat mode`() {
        assertEquals(R.drawable.repeat, icon(NotificationButtons.Repeat, repeatMode = Player.REPEAT_MODE_OFF))
        assertEquals(R.drawable.repeatone, icon(NotificationButtons.Repeat, repeatMode = Player.REPEAT_MODE_ONE))
        assertEquals(R.drawable.infinite, icon(NotificationButtons.Repeat, repeatMode = Player.REPEAT_MODE_ALL))
    }

    @Test
    fun `like icon follows liked state`() {
        assertEquals(R.drawable.heart_outline, icon(NotificationButtons.Favorites, likedState = null))
        assertEquals(R.drawable.heart_dislike, icon(NotificationButtons.Favorites, likedState = -1L))
        assertEquals(R.drawable.heart, icon(NotificationButtons.Favorites, likedState = 1_735_689_600_000L))
    }

    @Test
    fun `download icon follows download state`() {
        assertEquals(R.drawable.download, icon(NotificationButtons.Download, downloadState = Download.STATE_STOPPED))
        assertEquals(R.drawable.download_progress, icon(NotificationButtons.Download, downloadState = Download.STATE_QUEUED))
        assertEquals(R.drawable.download_progress, icon(NotificationButtons.Download, downloadState = Download.STATE_DOWNLOADING))
        assertEquals(R.drawable.downloaded, icon(NotificationButtons.Download, downloadState = Download.STATE_COMPLETED))
    }

    @Test
    fun `radio and search icons are static`() {
        // The radio state icon is static by design in the legacy enum - the active-state
        // override (radio_stop) is applied by PlaybackNotificationButtons.
        assertEquals(R.drawable.radio, icon(NotificationButtons.Radio))
        assertEquals(R.drawable.search, icon(NotificationButtons.Search))
    }

}
