package app.n_zik.android.integration.youtubelogin

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.enableYouTubeLoginKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.ytCookieExpiredKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.innertube.session.hasYouTubeAuthCookie

fun isYouTubeLoginEnabled(): Boolean {
    val isYouTubeLoginEnabled = appContext().encryptedPreferences.getBoolean(enableYouTubeLoginKey, false)
    return isYouTubeLoginEnabled
}

fun isYouTubeLoggedIn(): Boolean {
    val context = appContext()
    return isUsableYouTubeSession(
        cookie = context.encryptedPreferences.getString(ytCookieKey, null),
        expired = context.preferences.getBoolean(ytCookieExpiredKey, false),
    )
}

internal fun isUsableYouTubeSession(cookie: String?, expired: Boolean): Boolean =
    !expired && hasYouTubeAuthCookie(cookie)
