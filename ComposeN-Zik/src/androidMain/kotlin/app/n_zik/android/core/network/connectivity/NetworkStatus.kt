package app.n_zik.android.core.network.connectivity

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

fun isNetworkConnected(context: Context): Boolean = context.isNetworkConnected

@Composable
fun isNetworkAvailableComposable(): Boolean {
    val context = LocalContext.current
    return context.isNetworkAvailableComposable.value
}
