package app.n_zik.android.feature.settings.components.data.cleanup

import app.n_zik.android.R
import app.n_zik.android.data.profiles.cleanup.CleanupAction

internal val CleanupAction.searchTargetId: String
    get() = when (this) {
        CleanupAction.IMAGES -> "data.cache.clear-images"
        CleanupAction.STREAMING -> "data.cache.clear-songs"
        CleanupAction.DOWNLOADS -> "data.cache.clear-downloads"
        CleanupAction.WAVEFORMS -> "data.storage.clear-waveforms"
        CleanupAction.NETWORK -> "data.storage.cleanup.network"
        CleanupAction.DIAGNOSTIC_LOGS -> "data.storage.cleanup.diagnostic_logs"
        CleanupAction.TEMPORARY_FILES -> "data.storage.cleanup.temporary_files"
        CleanupAction.THEMES -> "data.storage.cleanup.themes"
        CleanupAction.LYRICS -> "data.storage.cleanup.lyrics"
        CleanupAction.ALL -> "data.storage.clear-all"
    }

internal val CleanupAction.description: Int
    get() = when (this) {
        CleanupAction.IMAGES -> R.string.storage_cleanup_images_action_description
        CleanupAction.STREAMING -> R.string.storage_cleanup_streaming_action_description
        CleanupAction.DOWNLOADS -> R.string.storage_cleanup_downloads_confirmed_description
        CleanupAction.WAVEFORMS -> R.string.storage_cleanup_waveforms_action_description
        CleanupAction.NETWORK -> R.string.storage_cleanup_network_description
        CleanupAction.DIAGNOSTIC_LOGS -> R.string.storage_cleanup_logs_action_description
        CleanupAction.TEMPORARY_FILES -> R.string.storage_cleanup_temporary_action_description
        CleanupAction.THEMES -> R.string.storage_cleanup_theme_cache_description
        CleanupAction.LYRICS -> R.string.storage_cleanup_lyrics_description
        CleanupAction.ALL -> R.string.storage_cleanup_all_confirmed_description
    }
