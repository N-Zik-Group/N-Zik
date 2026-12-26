package app.n_zik.android.feature.settings.dialog.home

import android.content.SharedPreferences
import timber.log.Timber

import app.n_zik.android.data.settings.options.DislikeMode

internal fun homeChipToggles(
    prefs: SharedPreferences,
    ids: List<String>,
    toggleKeys: Map<String, String>,
    dislikeKey: String,
): MutableMap<String, Boolean> = ids.associateWithTo(mutableMapOf()) { id ->
    if (id == "disliked") {
        val saved = prefs.getString(dislikeKey, DislikeMode.Enabled.name)
        DislikeMode.entries.firstOrNull { it.name == saved }?.isEnabled ?: run {
            Timber.tag("HomeChipToggles").w("Invalid saved dislike mode")
            true
        }
    } else {
        toggleKeys[id]?.let { prefs.getBoolean(it, true) } ?: true
    }
}
