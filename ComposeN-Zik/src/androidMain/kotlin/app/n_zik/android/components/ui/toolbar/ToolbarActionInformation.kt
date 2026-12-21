package app.n_zik.android.components.ui.toolbar

import app.n_zik.android.utils.toast.Toaster

internal fun toolbarInformation(label: String?): (() -> Unit)? {
    if (label.isNullOrBlank()) return null
    return { Toaster.i(label) }
}
