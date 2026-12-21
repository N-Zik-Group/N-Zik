package app.n_zik.android.components.settings.data

import app.n_zik.android.core.coil.cache.PROFILE_IMAGE_CACHE_CUSTOM_MB
import app.n_zik.android.core.settings.coilDiskCacheMaxSizeKey
import app.n_zik.android.core.settings.exoPlayerCacheLocationKey
import app.n_zik.android.core.settings.exoPlayerCustomCacheKey
import app.n_zik.android.core.settings.exoPlayerDiskCacheMaxSizeKey
import app.n_zik.android.core.settings.exoPlayerDiskDownloadCacheMaxSizeKey
import app.n_zik.android.core.settings.exoPlayerMinTimeForEventKey
import app.n_zik.android.core.settings.pauseListenHistoryKey
import app.n_zik.android.core.settings.pauseSearchHistoryKey

/** Stable local card, preference and action targets for the Data page. */
internal object DataSettingTargets {
    const val HISTORY_FOCUS = "history"
    val cards = listOf("data.cache", "data.backup", "data.auto-backup", "data.history", "data.reset")
    val preferenceKeys = listOf(coilDiskCacheMaxSizeKey, exoPlayerDiskCacheMaxSizeKey, exoPlayerDiskDownloadCacheMaxSizeKey, exoPlayerCacheLocationKey, exoPlayerCustomCacheKey, PROFILE_IMAGE_CACHE_CUSTOM_MB, pauseSearchHistoryKey, pauseListenHistoryKey, exoPlayerMinTimeForEventKey)
    val actions = listOf("data.cache.clear-images", "data.cache.clear-songs", "data.cache.clear-downloads", "data.backup.export", "data.backup.import", "data.backup.migrate", "data.history.open", "data.history.clear-search", "data.history.clear-listen", "data.reset.apply")
}
