package app.n_zik.android.feature.settings.components.data.cleanup

import app.n_zik.android.R
import app.n_zik.android.data.profiles.cleanup.CleanupAction
import app.n_zik.android.feature.settings.components.data.space.StorageCategory

internal fun isStorageCleanupSearchTarget(id: String): Boolean = CleanupAction.entries.any { it.searchTargetId == id }

internal fun storageCleanupSearchLabels(id: String): List<Int> = CleanupAction.entries
    .firstOrNull { it.searchTargetId == id }
    ?.let { listOf(it.selectionLabel(), it.description) }
    .orEmpty()

internal fun CleanupAction.selectionLabel(): Int = when (this) {
    CleanupAction.IMAGES -> R.string.storage_cleanup_option_cached_images
    CleanupAction.STREAMING -> R.string.storage_cleanup_option_streamed_audio
    CleanupAction.WAVEFORMS -> R.string.storage_cleanup_option_waveforms
    CleanupAction.NETWORK -> R.string.storage_cleanup_option_network_cache
    CleanupAction.DIAGNOSTIC_LOGS -> R.string.storage_cleanup_option_diagnostic_logs
    CleanupAction.TEMPORARY_FILES -> R.string.storage_cleanup_option_temporary_files
    CleanupAction.THEMES -> R.string.storage_cleanup_option_theme_catalog
    CleanupAction.LYRICS -> R.string.storage_cleanup_option_fetched_lyrics
    CleanupAction.DOWNLOADS -> R.string.storage_cleanup_option_offline_downloads
    CleanupAction.ALL -> R.string.storage_cleanup_picker_title
}

internal fun CleanupAction.category(): StorageCategory = when (this) {
    CleanupAction.IMAGES -> StorageCategory.IMAGES
    CleanupAction.STREAMING -> StorageCategory.STREAMING
    CleanupAction.DOWNLOADS -> StorageCategory.DOWNLOADS
    CleanupAction.WAVEFORMS -> StorageCategory.WAVEFORMS
    CleanupAction.NETWORK -> StorageCategory.NETWORK
    CleanupAction.DIAGNOSTIC_LOGS -> StorageCategory.DIAGNOSTICS
    CleanupAction.TEMPORARY_FILES -> StorageCategory.TEMPORARY
    CleanupAction.THEMES -> StorageCategory.THEMES
    CleanupAction.LYRICS -> StorageCategory.LYRICS
    CleanupAction.ALL -> StorageCategory.OTHER_NZIK
}
