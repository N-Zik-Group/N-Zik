package app.n_zik.android.integration.downloadable.download

import android.app.Application
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

import app.n_zik.android.integration.downloadable.native.FfmpegModule

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class ModuleDownloadNotificationTest {
    @Test
    fun `cancellation targets a private receiver and requires a matching known module`() {
        val context = RuntimeEnvironment.getApplication()
        val module = FfmpegModule.definition
        val pending = shadowOf(AndroidModuleDownloadListener.cancelPendingIntent(context, module))
        val intent = pending.savedIntent
        val component = checkNotNull(intent.component)
        assertTrue(pending.isImmutable)
        assertEquals(ModuleDownloadCancelReceiver::class.java.name, component.className)
        assertFalse(context.packageManager.getReceiverInfo(component, 0).exported)
        assertEquals(module.id, ModuleDownloadCancelReceiver.moduleToCancel(intent))
        assertNull(ModuleDownloadCancelReceiver.moduleToCancel(Intent(intent).setAction("other")))
        assertNull(ModuleDownloadCancelReceiver.moduleToCancel(Intent(intent).setData(null)))
        val unknown = Intent(intent).putExtra(ModuleDownloadCancelReceiver.EXTRA_MODULE_ID, "not-installed")
        unknown.data = Uri.fromParts("nzik-module", "not-installed", null)
        assertNull(ModuleDownloadCancelReceiver.moduleToCancel(unknown))
        unknown.removeExtra(ModuleDownloadCancelReceiver.EXTRA_MODULE_ID)
        assertNull(ModuleDownloadCancelReceiver.moduleToCancel(unknown))
    }
}
