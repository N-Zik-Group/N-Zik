package app.n_zik.android.updater.services

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import app.n_zik.android.components.dialog.updater.CheckForUpdateDialog
import app.n_zik.android.components.dialog.updater.NewUpdateAvailableDialog
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sends notification installs through the updater's normal backup and confirmation flow. */
class UpdateInstallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            try {
                if (withContext(NzikDispatchers.DATA) { UpdateDownloadManager.prepareNotificationDownload(this@UpdateInstallActivity, intent) }) {
                    CheckForUpdateDialog.onDismiss()
                    NewUpdateAvailableDialog.isActive = false
                    startActivity(UpdateDownloadManager.updateScreenIntent(this@UpdateInstallActivity))
                }
            } finally {
                finish()
            }
        }
    }
}
