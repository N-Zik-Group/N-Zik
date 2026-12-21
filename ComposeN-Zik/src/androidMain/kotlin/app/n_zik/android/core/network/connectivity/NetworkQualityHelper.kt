package app.n_zik.android.core.network.connectivity

import android.content.Context
import android.content.ContextWrapper
import android.net.ConnectivityManager
import android.net.ConnectivityManager.NetworkCallback
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.core.media.options.NetworkQuality
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.followAndroidDataSaverKey
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.isConnectionMeteredEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.data.settings.saveDataWhileRoamingKey

object NetworkQualityHelper {

    private class ApplicationObservation(val context: Context) {
        private val scope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)
        private val lock = Mutex()
        private val state = MutableStateFlow<Boolean?>(null)
        private var subscribers = 0
        private var upstream: Job? = null

        val connection = flow {
            lock.withLock {
                if (subscribers++ == 0) {
                    upstream = scope.launch {
                        observeEffectiveConnection(context)
                            .catch {
                                Timber.tag("NetworkQualityHelper").w(it, "Connection observation failed")
                                emit(false)
                            }
                            .collect { state.value = it }
                    }
                }
            }
            try {
                emitAll(state.filterNotNull())
            } finally {
                withContext(NonCancellable) {
                    lock.withLock {
                        if (--subscribers == 0) {
                            // A new collector must wait for cleanup and a fresh initial value.
                            upstream?.cancelAndJoin()
                            upstream = null
                            state.value = null
                        }
                    }
                }
            }
        }
    }

    private val applicationObservationLock = Any()
    private var applicationObservation: ApplicationObservation? = null

    internal enum class Restriction { NONE, MANUAL, ROAMING, DATA_SAVER }

    internal fun restriction(context: Context): Restriction {
        val prefs = context.preferences
        if (prefs.getBoolean(isConnectionMeteredEnabledKey, false)) return Restriction.MANUAL
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return Restriction.NONE
        return try {
            val network = cm.activeNetwork ?: return Restriction.NONE
            val roaming = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                cm.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING) == false
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isRoaming == true
            }
            automaticRestriction(
                roaming = roaming,
                dataSaver = cm.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED,
                saveWhileRoaming = prefs.getBoolean(saveDataWhileRoamingKey, true),
                followDataSaver = prefs.getBoolean(followAndroidDataSaverKey, true),
            )
        } catch (failure: SecurityException) {
            Timber.tag("NetworkQualityHelper").w("Network restrictions unavailable")
            Restriction.NONE
        }
    }

    internal fun automaticRestriction(
        roaming: Boolean,
        dataSaver: Boolean,
        saveWhileRoaming: Boolean,
        followDataSaver: Boolean,
    ): Restriction = when {
        roaming && saveWhileRoaming -> Restriction.ROAMING
        dataSaver && followDataSaver -> Restriction.DATA_SAVER
        else -> Restriction.NONE
    }

    fun isMetered(context: Context): Boolean = restriction(context) != Restriction.NONE

    fun isNetworkConnected(context: Context): Boolean {
        // Full offline mode overrides real connectivity: every existing gate sees "offline"
        if (OfflineMode.enabled(context)) return false
        return physicalNetworkConnected(context)
    }

    private fun physicalNetworkConnected(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val capabilities = cm.getNetworkCapabilities(cm.activeNetwork)
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        } catch (e: Exception) {
            false
        }
    }

    fun isNetworkAvailable(context: Context): Boolean {
        // Full offline mode overrides real connectivity (same predicate as isNetworkConnected)
        if (OfflineMode.enabled(context)) return false
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val capabilities = cm.getNetworkCapabilities(cm.activeNetwork)
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        } catch (e: Exception) {
            false
        }
    }

    fun getCurrentNetworkQuality(context: Context): NetworkQuality {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val capabilities = cm.getNetworkCapabilities(cm.activeNetwork) ?: return NetworkQuality.LOW

            // Use our centralized metered check
            val metered = isMetered(context)
            val bandwidth = capabilities.linkDownstreamBandwidthKbps

            var quality = when {
                bandwidth > 20000 -> NetworkQuality.HIGH
                bandwidth > 5000 -> NetworkQuality.MEDIUM
                else -> NetworkQuality.LOW
            }

            // If ANY of the metered conditions are met, cap quality to MEDIUM to save data
            if (metered && quality == NetworkQuality.HIGH) {
                quality = NetworkQuality.MEDIUM
            }

            quality
        } catch (e: Exception) {
            Timber.tag("NetworkQualityHelper").e(e, "Failed to detect quality")
            NetworkQuality.LOW
        }
    }

    /** Shares the effective connection while the app has observers. */
    fun observeConnection(context: Context): Flow<Boolean> = flow {
        val application = sharedApplicationContext(context)
        emitAll(
            if (application != null) applicationConnection(application)
            else observeEffectiveConnection(context)
        )
    }

    private fun applicationConnection(context: Context): Flow<Boolean> =
        synchronized(applicationObservationLock) {
            val current = applicationObservation
            if (current?.context === context) return@synchronized current.connection
            ApplicationObservation(context).also {
                applicationObservation = it
            }.connection
        }

    private fun sharedApplicationContext(context: Context): Context? {
        val application = context.applicationContext ?: return null
        if (context === application) return application
        if (context.profilePreferences !== application.profilePreferences) return null
        val profile = getActiveProfile(application)
        if (profileDataPrefs(context, profile) !== profileDataPrefs(application, profile)) return null

        // Activity and service ContextImpls can each own a ConnectivityManager. Only compare
        // a wrapper with its base so an overridden service stays local to that wrapper.
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE)
        var base = context
        while (base is ContextWrapper && base !== application) {
            base = base.baseContext ?: return null
            if (base.getSystemService(Context.CONNECTIVITY_SERVICE) !== manager) return null
        }
        val applicationBase = (application as? ContextWrapper)?.baseContext
        return application.takeIf { base === application || base.javaClass == applicationBase?.javaClass }
    }

    private fun observeEffectiveConnection(context: Context): Flow<Boolean> = combine(
        callbackFlow {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: error("Connectivity service unavailable")

            val callback = object : NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    super.onCapabilitiesChanged(network, networkCapabilities)
                    val connected = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                            networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    trySend(connected)
                }

                override fun onUnavailable() {
                    super.onUnavailable()
                    trySend(false)
                }

                override fun onLost(network: Network) {
                    super.onLost(network)
                    trySend(false)
                }

                override fun onAvailable(network: Network) {
                    super.onAvailable(network)
                    // onAvailable can precede validation, such as on a captive portal.
                    trySend(physicalNetworkConnected(context))
                }
            }

            connectivityManager.registerDefaultNetworkCallback(callback)
            trySend(physicalNetworkConnected(context))

            awaitClose {
                try {
                    connectivityManager.unregisterNetworkCallback(callback)
                } catch (failure: RuntimeException) {
                    Timber.tag("NetworkQualityHelper").w(failure, "Connection callback cleanup failed")
                }
            }
        }.retryWhen { failure, attempt ->
            if (failure is CancellationException || failure !is RuntimeException) return@retryWhen false
            Timber.tag("NetworkQualityHelper").w(failure, "Retrying connection observation")
            emit(false)
            delay(500L shl attempt.coerceAtMost(5L).toInt())
            true
        }.distinctUntilChanged(),
        OfflineMode.enabledFlow(context)
    ) { connected, modeOn ->
        // Full offline mode is an explicit "offline" regardless of real connectivity
        connected && !modeOn
    }.distinctUntilChanged()

    @Composable
    fun isNetworkAvailableComposable(context: Context): State<Boolean> {
        val connection = remember(context) { observeConnection(context) }
        return connection.collectAsStateWithLifecycle(
            initialValue = remember(context) { isNetworkConnected(context) },
            context = NzikDispatchers.DATA
        )
    }
}
