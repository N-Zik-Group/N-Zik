package app.n_zik.android.feature.bridge.screen

import com.journeyapps.barcodescanner.CameraPreview
import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import app.n_zik.android.design.layout.applyInterfaceLayoutDirection
import app.n_zik.android.core.privacy.JournalPermission
import app.n_zik.android.core.privacy.PermissionEventKind
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.PermissionUsageJournal

class PairingCaptureActivity : CaptureActivity() {
    internal val cameraStateListener = object : CameraPreview.StateListener {
        override fun previewStarted() {
            PermissionUsageJournal.record(
                this@PairingCaptureActivity,
                PermissionFeature.PC_PAIRING,
                JournalPermission.CAMERA,
                PermissionEventKind.USED,
            )
        }

        override fun previewSized() = Unit
        override fun previewStopped() = Unit
        override fun cameraError(error: Exception) = Unit
        override fun cameraClosed() = Unit
    }

    override fun initializeContent(): DecoratedBarcodeView = super.initializeContent().also {
        window.decorView.applyInterfaceLayoutDirection()
        it.barcodeView.addStateListener(cameraStateListener)
    }
}
