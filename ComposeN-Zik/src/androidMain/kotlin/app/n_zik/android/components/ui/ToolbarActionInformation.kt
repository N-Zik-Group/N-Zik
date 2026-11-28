package app.n_zik.android.components.ui

import app.n_zik.android.core.utils.Toaster

internal fun toolbarInformation(label: String?): (() -> Unit)? {
    if (label.isNullOrBlank()) return null
    return { Toaster.i(label) }
}
