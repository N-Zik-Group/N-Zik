package app.n_zik.android.data.downloads.utils.network

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.retryWhen
import timber.log.Timber

import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.core.network.offline.fullOfflineModeKey
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.data.settings.allowMobileDownloadsKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.data.downloads.utils.MyDownloadHelper

/** Media3 separately requires an Internet connection. Metered Wi-Fi is still Wi-Fi. */
internal fun downloadNetworkBlocked(context: Context, forRead: Boolean = false): Boolean {
    if (forRead) MyDownloadHelper.observedNetworkBlock?.let { return it }
    if (OfflineMode.enabled(context)) return true
    if (context.preferences.getBoolean(allowMobileDownloadsKey, false)) return false
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    return try {
        val network = manager.activeNetwork ?: return true
        val capabilities = manager.getNetworkCapabilities(network) ?: return true
        !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    } catch (failure: SecurityException) {
        Timber.tag("DownloadNetwork").w("Cannot identify the active download transport")
        true
    }
}

/** A Wi-Fi to cellular handoff can keep both connectivity and metering unchanged. */
internal fun downloadPolicyChanges(context: Context, observing: (Boolean) -> Unit): Flow<Unit> = callbackFlow {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    val prefs = context.preferences
    val profiles = context.profilePreferences
    val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == allowMobileDownloadsKey || key == fullOfflineModeKey || key == activeProfileKey) {
            trySend(Unit)
        }
    }
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { trySend(Unit) }
        override fun onLost(network: Network) { trySend(Unit) }
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) { trySend(Unit) }
    }
    manager?.registerDefaultNetworkCallback(callback)
    try {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        profiles.registerOnSharedPreferenceChangeListener(listener)
        observing(manager != null)
        trySend(Unit)
        awaitClose()
    } finally {
        observing(false)
        profiles.unregisterOnSharedPreferenceChangeListener(listener)
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        manager?.unregisterNetworkCallback(callback)
    }
}.conflate().retryWhen { failure, attempt ->
    if (failure !is RuntimeException) return@retryWhen false
    Timber.tag("DownloadNetwork").w(failure, "Cannot observe default network changes")
    emit(Unit)
    delay(1_000L shl attempt.coerceAtMost(5L).toInt())
    true
}
