package app.n_zik.android.data.sync

import app.n_zik.android.BuildConfig
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.enableYouTubeSyncKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.android.integration.youtubelogin.isYouTubeLoggedIn
import app.n_zik.android.integration.youtubelogin.isYouTubeLoginEnabled

internal fun isYouTubeSyncBuild(buildType: String = BuildConfig.BUILD_TYPE): Boolean =
    buildType == "debug" || buildType == "dev64" || buildType == "dev32"

fun isYouTubeSyncEnabled(): Boolean {
    if (!isYouTubeSyncBuild()) return false
    val isYouTubeSyncEnabled = appContext().encryptedPreferences.getBoolean(enableYouTubeSyncKey, false)
    val useLoginForBrowse = appContext().preferences.getBoolean(useLoginForBrowseKey, true)
    return isYouTubeSyncEnabled && isYouTubeLoggedIn() && isYouTubeLoginEnabled() && useLoginForBrowse
}
