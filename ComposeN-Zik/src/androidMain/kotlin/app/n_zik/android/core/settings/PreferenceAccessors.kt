package app.n_zik.android.core.settings

import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.core.settings.encryptedPreferences
import app.n_zik.android.core.settings.handleAudioFocusEnabledKey
import app.n_zik.android.core.settings.isConnectionMeteredEnabledKey
import app.n_zik.android.core.settings.pauseOnHeadphoneDisconnectKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.ytAccountNameKey
import app.n_zik.android.core.settings.ytAccountThumbnailKey

// Explicit non-null return: the platform getString() is a nullable type, and the
// display-name consumers (Rewind deck, onboarding, Accounts card) expect a String
fun ytAccountName(): String = appContext().encryptedPreferences.getString(ytAccountNameKey, "").orEmpty()
fun ytAccountThumbnail() = appContext().encryptedPreferences.getString(ytAccountThumbnailKey, "")

fun isConnectionMeteredEnabled() = appContext().preferences.getBoolean(isConnectionMeteredEnabledKey, false)
fun isHandleAudioFocusEnabled() = appContext().preferences.getBoolean(handleAudioFocusEnabledKey, true)
fun isPauseOnHeadphoneDisconnectEnabled() = appContext().preferences.getBoolean(pauseOnHeadphoneDisconnectKey, true)
