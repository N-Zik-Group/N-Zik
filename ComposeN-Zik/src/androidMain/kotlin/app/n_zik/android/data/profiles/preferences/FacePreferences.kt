package app.n_zik.android.data.profiles.preferences

import android.content.SharedPreferences
import androidx.core.content.edit

internal fun SharedPreferences.readFaceSource(key: String): String =
    getString(key, FACE_SOURCE_PROFILE) ?: FACE_SOURCE_PROFILE

internal fun SharedPreferences.writeFaceSource(key: String, source: String) {
    edit { putString(key, source) }
}
