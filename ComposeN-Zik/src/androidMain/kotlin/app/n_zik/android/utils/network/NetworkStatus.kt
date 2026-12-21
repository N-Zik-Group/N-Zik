package app.n_zik.android.utils.network

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import app.n_zik.android.core.network.utils.isNetworkAvailableComposable
import app.n_zik.android.core.network.utils.isNetworkConnected

fun isNetworkConnected(context: Context): Boolean = context.isNetworkConnected

@Composable
fun isNetworkAvailableComposable(): Boolean {
    val context = LocalContext.current
    return context.isNetworkAvailableComposable.value
}
