package app.n_zik.android.integration.pip

import android.app.Activity
import android.app.Application
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 33], application = Application::class)
class PictureInPictureTest {
    @Test
    fun `a device without PiP never requests a floating window`() {
        val activity = mockk<Activity>()
        every { activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) } returns false

        assertFalse(activity.maybeEnterPip())
        verify(exactly = 0) { activity.enterPictureInPictureMode(any<PictureInPictureParams>()) }
    }

    @Test
    fun `modern PiP entry reports the result returned by Android`() {
        val packageManager = mockk<PackageManager>()
        every { packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) } returns true
        val activity = mockk<Activity>()
        every { activity.packageManager } returns packageManager
        every { activity.enterPictureInPictureMode(any<PictureInPictureParams>()) } returnsMany listOf(false, true)

        assertFalse(activity.maybeEnterPip())
        assertTrue(activity.maybeEnterPip())
    }
}
