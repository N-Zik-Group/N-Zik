package app.n_zik.android.data.ondevice

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.database.ContentObserver
import android.net.Uri
import android.provider.MediaStore
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.n_zik.android.feature.home.screen.ondevice.localSongRefreshRequests
import app.n_zik.android.feature.home.screen.ondevice.withLocalFolderProfile
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.core.device.readDeviceLibrary
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.defaultFolderKey
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.core.configuration.isAtLeastAndroid13
import app.n_zik.android.data.settings.showFoldersOnDeviceKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import timber.log.Timber

internal const val DEVICE_LIBRARY_ENABLED_KEY = "deviceLibraryEnabled"

internal fun Context.isDeviceLibraryEnabled(profile: String = getActiveProfile(this)): Boolean =
    profileDataPrefs(this, profile).getBoolean(DEVICE_LIBRARY_ENABLED_KEY, false)

internal fun Context.observeDeviceLibraryEnabled(profile: String) = callbackFlow {
    val prefs = profileDataPrefs(this@observeDeviceLibraryEnabled, profile)
    val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == DEVICE_LIBRARY_ENABLED_KEY) trySend(prefs.getBoolean(DEVICE_LIBRARY_ENABLED_KEY, false))
    }
    prefs.registerOnSharedPreferenceChangeListener(listener)
    trySend(prefs.getBoolean(DEVICE_LIBRARY_ENABLED_KEY, false))
    awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
}.distinctUntilChanged()

@Composable
internal fun deviceLibraryEnabled(): Boolean {
    val context = LocalContext.current
    val profile = getActiveProfile(context)
    return remember(context, profile) { context.observeDeviceLibraryEnabled(profile) }
        .collectAsStateWithLifecycle(context.isDeviceLibraryEnabled(profile)).value
}

internal val deviceAudioPermission: String
    get() = if (isAtLeastAndroid13) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

internal fun Context.hasDeviceAudioPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, deviceAudioPermission) == PackageManager.PERMISSION_GRANTED

internal const val SCAN_DEVICE_LIBRARY_ON_STARTUP_KEY = "scanDeviceLibraryOnStartup"

internal fun SharedPreferences.Editor.applyDeviceLibraryDefaults() {
    putBoolean(DEVICE_LIBRARY_ENABLED_KEY, false)
    putBoolean(SCAN_DEVICE_LIBRARY_ON_STARTUP_KEY, true)
    putBoolean(showFoldersOnDeviceKey, true)
    putString(defaultFolderKey, "/")
}

internal const val DEVICE_ALBUM_PREFIX = "LOCAL_ALBUM_DEVICE_"
internal const val DEVICE_ARTIST_PREFIX = "LOCAL_ARTIST_DEVICE_"

internal fun isDeviceAlbumId(id: String): Boolean = id.startsWith(DEVICE_ALBUM_PREFIX)
internal fun isDeviceArtistId(id: String): Boolean =
    id.startsWith(DEVICE_ARTIST_PREFIX) || id.startsWith(LOCAL_KEY_PREFIX)

internal data class DeviceLibrarySnapshot(
    val songIds: Set<String> = emptySet(),
    val albumSongIds: Map<String, Set<String>> = emptyMap(),
    val artistSongIds: Map<String, Set<String>> = emptyMap(),
    val folders: Set<String> = emptySet(),
) {
    val albumIds: Set<String> get() = albumSongIds.keys
    val artistIds: Set<String> get() = artistSongIds.keys
}

internal object DeviceLibraryResults {
    private val snapshots = MutableStateFlow<Map<String, DeviceLibrarySnapshot>>(emptyMap())

    fun current(profile: String): DeviceLibrarySnapshot? = snapshots.value[profile]

    fun forProfile(profile: String) = snapshots.map { it[profile] }.distinctUntilChanged()

    fun publish(profile: String, snapshot: DeviceLibrarySnapshot) {
        snapshots.update { it + (profile to snapshot) }
    }
}

/** Keeps the scan revision current for the profile bound to this process. */
internal object DeviceLibraryMediaObserver {
    private var registered = false

    @Synchronized
    fun ensureRegistered(context: Context, owner: ProfileStorageIdentity) {
        if (registered) return
        val app = context.applicationContext
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) = invalidate()

            override fun onChange(selfChange: Boolean, uris: Collection<Uri>, flags: Int) = invalidate()

            private fun invalidate() {
                if (app.hasDeviceAudioPermission() && app.isDeviceLibraryEnabled(owner.id) &&
                    ProfileWorkOwner.isBound(app, owner)
                ) {
                    localSongRefreshRequests.request(owner.id)
                }
            }
        }
        try {
            app.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
            registered = true
        } catch (error: SecurityException) {
            Timber.tag("DeviceLibrary").w(error, "Could not observe MediaStore audio changes")
        }
    }
}

internal suspend fun Context.scanDeviceLibrary(refresh: Boolean = false): DeviceLibrarySnapshot =
    scanDeviceLibraryResult(refresh).getOrElse { DeviceLibrarySnapshot() }

internal suspend fun Context.scanDeviceLibraryResult(refresh: Boolean = false): Result<DeviceLibrarySnapshot> =
    withContext(NzikDispatchers.DATA) {
        if (!isDeviceLibraryEnabled() || !hasDeviceAudioPermission()) {
            return@withContext Result.failure(IllegalStateException("Local music is disabled or audio access was revoked"))
        }
        val profile = getActiveProfile(this@scanDeviceLibraryResult)
        try {
            if (refresh) localSongRefreshRequests.request(profile)
            Result.success(withLocalFolderProfile(profile).readDeviceLibrary().snapshot)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("DeviceLibrary").w(error, "Could not read on-device groups")
            Result.failure(error)
        }
    }

internal fun Context.observeDeviceLibrary() = flow {
    val profile = getActiveProfile(this@observeDeviceLibrary)
    localSongRefreshRequests.forProfile(profile).collect {
        emit(scanDeviceLibrary())
    }
}.distinctUntilChanged()
