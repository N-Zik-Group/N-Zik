package app.n_zik.android.data.downloads.utils.startup

import android.content.res.Resources
import android.widget.Toast
import app.n_zik.android.R
import app.n_zik.android.design.helpers.toast.ToastRelay

internal fun showStaleDownloadStartupWarning(resources: Resources, count: Int) {
    ToastRelay.warningWithResourceIdentity(
        resources.getQuantityString(R.plurals.downloads_stale_startup_removed_count, count, count),
        R.string.downloads_stale_startup_removed,
        count,
        duration = Toast.LENGTH_LONG,
    )
}
