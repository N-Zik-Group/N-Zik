package app.n_zik.android.feature.listentogether.session.playback.host

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import timber.log.Timber
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.feature.listentogether.session.ListenTogetherManager.Companion.PREF_SYNC_HOST_VOLUME

private const val TAG = "ListenTogetherManager"

internal class ListenTogetherHostVolume(private val context: Context) {
    val enabled = MutableStateFlow(readPreference())

    fun refresh() {
        enabled.value = readPreference()
    }

    fun setEnabled(enabled: Boolean) {
        this.enabled.value = enabled
        DataStoreUtils.saveBoolean(context, PREF_SYNC_HOST_VOLUME, enabled)
        Timber.tag(TAG).i("Sync host volume -> $enabled")
    }

    private fun readPreference(): Boolean =
        DataStoreUtils.getBoolean(context, PREF_SYNC_HOST_VOLUME, true)
}
