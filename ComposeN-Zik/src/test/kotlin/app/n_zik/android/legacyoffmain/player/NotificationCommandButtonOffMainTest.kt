package app.n_zik.android.legacyoffmain.player

import androidx.media3.exoplayer.offline.Download
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.components.ui.icons.discoverButtonIconRes
import app.n_zik.android.components.ui.icons.radioButtonIconRes
import app.n_zik.android.components.ui.icons.shuffleButtonIconRes
import app.n_zik.android.enums.NotificationButtons
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.notifications.discoverCommandButtonIconRes
import app.n_zik.android.playback.services.notifications.radioCommandButtonIconRes
import app.n_zik.android.playback.services.notifications.radioCommandButtonLabelRes
import app.n_zik.android.playback.services.notifications.shuffleOkFlashIconRes

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NotificationCommandButtonOffMainTest {
    @Test
    fun `shuffle command button icon shows confirmation flash then state icon`() {
        // gh-866: while the transient "shuffle registered" flash is active the published icon is
        // shuffle_ok; once it ends the state icon (shuffle / shuffle_filled) is restored.
        assertEquals(R.drawable.shuffle_ok, shuffleOkFlashIconRes(flashActive = true, stateIconRes = R.drawable.shuffle))
        assertEquals(R.drawable.shuffle, shuffleOkFlashIconRes(flashActive = false, stateIconRes = R.drawable.shuffle))
        assertEquals(R.drawable.shuffle_filled, shuffleOkFlashIconRes(flashActive = false, stateIconRes = R.drawable.shuffle_filled))
    }

    @Test
    fun `radio command button label follows radio state`() {
        // gh-866: the radio button's display name flips start_radio → stop_radio.
        assertEquals(R.string.radio_action_start, radioCommandButtonLabelRes(isRadioActive = false))
        assertEquals(R.string.radio_action_stop, radioCommandButtonLabelRes(isRadioActive = true))
    }

    @Test
    fun `radio command button icon follows radio state`() {
        // gh-866: while the radio is active the published icon is radio_stop, otherwise the
        // inactive state icon (R.drawable.radio, resolved by the legacy enum).
        assertEquals(R.drawable.radio, radioCommandButtonIconRes(R.drawable.radio, isRadioActive = false))
        assertEquals(R.drawable.radio_stop, radioCommandButtonIconRes(R.drawable.radio, isRadioActive = true))
    }

    @Test
    fun `discover command button icon follows discover state`() {
        assertEquals(R.drawable.discover, discoverCommandButtonIconRes(R.drawable.discover, isDiscoverEnabled = false))
        assertEquals(R.drawable.discover_stop, discoverCommandButtonIconRes(R.drawable.discover, isDiscoverEnabled = true))
    }

    @Test
    fun `in-app shuffle button icon shows flash then base icon`() {
        // gh-866: every in-app shuffle button shows shuffle_ok while the transient app-wide
        // flash is active, then the base shuffle icon.
        assertEquals(R.drawable.shuffle_ok, shuffleButtonIconRes(flashActive = true))
        assertEquals(R.drawable.shuffle, shuffleButtonIconRes(flashActive = false))
    }

    @Test
    fun `in-app radio button icon follows radio state`() {
        assertEquals(R.drawable.radio, radioButtonIconRes(isRadioActive = false))
        assertEquals(R.drawable.radio_stop, radioButtonIconRes(isRadioActive = true))
    }

    @Test
    fun `in-app discover button icon follows discover state`() {
        // gh-866: every in-app discover button shows discover_stop while discover mode is ON,
        // discover while OFF - the state change is the press feedback (same treatment as radio).
        assertEquals(R.drawable.discover, discoverButtonIconRes(isDiscoverEnabled = false))
        assertEquals(R.drawable.discover_stop, discoverButtonIconRes(isDiscoverEnabled = true))
    }

    @Test
    fun `buttons map to their session commands`() {
        assertEquals(AutoSessionConstants.CommandToggleDownload, NotificationButtons.Download.sessionCommand)
        assertEquals(AutoSessionConstants.CommandToggleLike, NotificationButtons.Favorites.sessionCommand)
        assertEquals(AutoSessionConstants.CommandToggleRepeatMode, NotificationButtons.Repeat.sessionCommand)
        assertEquals(AutoSessionConstants.CommandToggleShuffle, NotificationButtons.Shuffle.sessionCommand)
        assertEquals(AutoSessionConstants.CommandStartRadio, NotificationButtons.Radio.sessionCommand)
        assertEquals(AutoSessionConstants.CommandToggleDiscover, NotificationButtons.Discover.sessionCommand)
        assertEquals(AutoSessionConstants.CommandSearch, NotificationButtons.Search.sessionCommand)
    }

    @Test
    fun `state icons are distinct per state`() {
        // Guards the whole point of the migration: if two states shared one drawable, the AA
        // overflow would look identical regardless of state.
        assertNotEquals(R.drawable.shuffle, R.drawable.shuffle_filled)
        assertNotEquals(R.drawable.repeat, R.drawable.repeatone)
        assertNotEquals(R.drawable.repeat, R.drawable.infinite)
        assertNotEquals(R.drawable.repeatone, R.drawable.infinite)
        assertNotEquals(R.drawable.heart_outline, R.drawable.heart)
        assertNotEquals(R.drawable.heart, R.drawable.heart_dislike)
        assertNotEquals(R.drawable.download, R.drawable.download_progress)
        assertNotEquals(R.drawable.download_progress, R.drawable.downloaded)
        assertNotEquals(R.drawable.radio, R.drawable.radio_stop)
        assertNotEquals(R.drawable.discover, R.drawable.discover_stop)
    }
}
