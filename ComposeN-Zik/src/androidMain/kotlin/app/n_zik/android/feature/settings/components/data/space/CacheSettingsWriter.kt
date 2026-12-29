package app.n_zik.android.feature.settings.components.data.space

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.ProfileCacheLocationMigration
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileDownloadSpanBytes
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.data.settings.exoPlayerCacheLocationKey
import app.n_zik.android.data.settings.exoPlayerDiskDownloadCacheMaxSizeKey
import app.n_zik.android.data.settings.options.ExoPlayerCacheLocation
import app.n_zik.android.design.toast.Toaster

@Stable
@UnstableApi
internal class CacheSettingsWriter(
    private val context: Context,
    private val target: ProfileStorageIdentity,
    private val preferences: SharedPreferences,
    savingKeysState: MutableState<Set<String>>,
    downloadLimitBlockedState: MutableState<Boolean>,
) {
    var savingKeys by savingKeysState
        private set
    var downloadLimitBlocked by downloadLimitBlockedState
        private set

    fun isActive() = getActiveProfile(context) == target.id

    fun save(key: String, value: Any, customSize: Pair<String, Int>? = null, updated: () -> Unit) {
        if (key in savingKeys) return
        savingKeys = savingKeys + key
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            val outcome = try {
                withContext(NzikDispatchers.DATA) {
                    DatabaseRestoreJournal.withProfileStorageMutation(context) {
                        if (profileStorageIdentity(context, target.id) != target) return@withProfileStorageMutation CacheSaveResult.Failed
                        preferences.saveCacheChoice(key, value, customSize) {
                            profileDownloadSpanBytes(context, target.id)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("DataCache").w(error, "Could not save the profile cache preference")
                CacheSaveResult.Failed
            } finally {
                savingKeys = savingKeys - key
            }
            if (key == exoPlayerDiskDownloadCacheMaxSizeKey) downloadLimitBlocked = outcome == CacheSaveResult.LimitBlocked
            if (outcome == CacheSaveResult.Saved) updated()
            if (outcome == CacheSaveResult.Failed) Toaster.e(R.string.common_error_title)
        }
    }

    fun requestLocation(scope: CoroutineScope, location: ExoPlayerCacheLocation, onAccepted: () -> Unit) {
        if (exoPlayerCacheLocationKey in savingKeys) return
        savingKeys = savingKeys + exoPlayerCacheLocationKey
        scope.launch {
            val accepted = try {
                withContext(NzikDispatchers.DATA) { ProfileCacheLocationMigration.request(context, target, location) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("DataCache").w(error, "Could not save the profile cache location")
                false
            } finally {
                savingKeys = savingKeys - exoPlayerCacheLocationKey
            }
            if (accepted) onAccepted() else Toaster.e(R.string.common_error_title)
        }
    }
}
