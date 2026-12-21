package app.n_zik.android.core.network.metering

import android.content.Context
import app.n_zik.android.core.network.connectivity.isMetered

fun Context.isConnectionMetered(): Boolean {
    return this.isMetered
}
