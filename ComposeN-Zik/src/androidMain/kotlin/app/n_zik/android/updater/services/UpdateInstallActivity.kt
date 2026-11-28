package app.n_zik.android.updater.services

import android.app.Activity
import android.os.Bundle

/** Revalidates the selected profile's channel before opening the package installer. */
class UpdateInstallActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UpdateDownloadManager.installFromNotification(this, intent)
        finish()
    }
}
