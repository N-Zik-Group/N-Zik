package app.n_zik.android.core.network

import android.content.Context
import app.n_zik.android.core.network.utils.isMetered

fun Context.isConnectionMetered(): Boolean {
    return this.isMetered
}
