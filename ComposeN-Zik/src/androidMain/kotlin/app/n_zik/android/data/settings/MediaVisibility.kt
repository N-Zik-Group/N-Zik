package app.n_zik.android.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.activeProfileKey
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profilePreferences

internal const val hideMediaKey = "hideMedia"

/** A new instance invalidates pending work even when a user quickly hides and restores artwork. */
internal class MediaVisibilitySnapshot(val profile: String, val hidden: Boolean) {
    fun permitsMedia(): Boolean = !hidden && this === MediaVisibility.current
}

/** Observes the real active profile, including when a theme preview supplies synthetic preferences. */
internal object MediaVisibility : SharedPreferences.OnSharedPreferenceChangeListener {
    private var application: Context? = null
    private var observed: SharedPreferences? = null

    var current by mutableStateOf(MediaVisibilitySnapshot(DEFAULT_PROFILE_ID, false))
        private set

    val hidden: Boolean get() = current.hidden

    @Synchronized
    fun bind(context: Context) {
        val app = context.applicationContext
        if (app !== application) {
            application?.profilePreferences?.unregisterOnSharedPreferenceChangeListener(this)
            application = app
            app.profilePreferences.registerOnSharedPreferenceChangeListener(this)
        }
        val preferences = app.preferences
        if (observed !== preferences) {
            observed?.unregisterOnSharedPreferenceChangeListener(this)
            observed = preferences
            preferences.registerOnSharedPreferenceChangeListener(this)
        }
        val profile = getActiveProfile(app)
        val hidden = preferences.getBoolean(hideMediaKey, false)
        if (profile != current.profile || hidden != current.hidden) {
            current = MediaVisibilitySnapshot(profile, hidden)
        }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        if (key == null || key == hideMediaKey || key == activeProfileKey) application?.let(::bind)
    }
}
