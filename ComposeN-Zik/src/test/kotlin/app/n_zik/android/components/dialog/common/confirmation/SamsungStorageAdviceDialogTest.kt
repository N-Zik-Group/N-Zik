package app.n_zik.android.components.dialog.common.confirmation

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.android.enums.preferences.ExoPlayerCacheLocation

/** Checks device eligibility and previous dismissal independently of storage. */
class SamsungStorageAdviceDialogTest {

    @Test
    fun `shows on a Samsung device with system storage that was never shown`() {
        assertTrue(
            SamsungStorageAdviceDialog.shouldShow(
                isSamsung = true,
                alreadyShown = false,
                cacheLocation = ExoPlayerCacheLocation.System
            )
        )
    }

    @Test
    fun `does not show when the device is not Samsung`() {
        assertFalse(
            SamsungStorageAdviceDialog.shouldShow(
                isSamsung = false,
                alreadyShown = false,
                cacheLocation = ExoPlayerCacheLocation.System
            )
        )
    }

    @Test
    fun `does not show when the advice was already shown`() {
        assertFalse(
            SamsungStorageAdviceDialog.shouldShow(
                isSamsung = true,
                alreadyShown = true,
                cacheLocation = ExoPlayerCacheLocation.System
            )
        )
    }

    @Test
    fun `does not show when the cache location is already private`() {
        assertFalse(
            SamsungStorageAdviceDialog.shouldShow(
                isSamsung = true,
                alreadyShown = false,
                cacheLocation = ExoPlayerCacheLocation.Private
            )
        )
    }
}
