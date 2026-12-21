@file:JvmName("PreferencesKt")
@file:JvmMultifileClass

package app.n_zik.android.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import timber.log.Timber
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewContext
import app.n_zik.android.data.migration.RemovedSettingsMigration
import app.n_zik.android.data.profiles.preferences.getActiveProfile

inline fun <reified T : Enum<T>> SharedPreferences.getEnum(
    key: String,
    defaultValue: T
): T =
    getString(key, null)?.let {
        try {
            enumValueOf<T>(it)
        } catch (e: IllegalArgumentException) {
            null
        }
    } ?: defaultValue

inline fun <reified T : Enum<T>> SharedPreferences.Editor.putEnum(
    key: String,
    value: T
): SharedPreferences.Editor =
    putString(key, value.name)

val Context.preferences: SharedPreferences
    get() = (this as? ThemePreviewContext)?.previewPreferences ?: getSharedPreferences(getActiveProfile(applicationContext).let { profile ->
        "preferences${if (profile != "default") "_$profile" else ""}"
    }, Context.MODE_PRIVATE).also { RemovedSettingsMigration.run(it) }

fun clearPreference(context: Context, key: String): Unit {
    try {
        context.preferences.edit { remove(key) }
    } catch (e: Exception) {
        Timber.tag("Preferences").e("ClearPreference Error: ${e.stackTraceToString()}")
    }
}
