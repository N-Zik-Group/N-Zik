package app.n_zik.android.playback.services.streaming

import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.core.metadata.LOCAL_KEY_PREFIX

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OfflineResolutionGateTest {
    @Test
    fun `an 11-char network video id fast-fails while offline`() {
        assertTrue(shouldFastFailOffline("3_g2un5M350", networkConnected = false))
    }

    @Test
    fun `an 11-char network video id does not fast-fail while online`() {
        assertFalse(shouldFastFailOffline("3_g2un5M350", networkConnected = true))
    }

    @Test
    fun `a local file id never fast-fails, even offline`() {
        assertFalse(shouldFastFailOffline("${LOCAL_KEY_PREFIX}path/to/file.mp3", networkConnected = false))
    }
}
