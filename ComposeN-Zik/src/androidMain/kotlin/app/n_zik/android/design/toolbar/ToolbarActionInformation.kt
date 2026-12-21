package app.n_zik.android.design.toolbar

import app.n_zik.android.design.helpers.toast.Toaster

internal fun toolbarInformation(label: String?): (() -> Unit)? {
    if (label.isNullOrBlank()) return null
    return { Toaster.i(label) }
}
